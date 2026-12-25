"""Check a phone APK and its decoded Android manifest on the Actions runner."""
from pathlib import Path
import sys
import xml.etree.ElementTree as ET
from zipfile import ZipFile

ANDROID = "{http://schemas.android.com/apk/res/android}"
# ELF class and e_machine, little endian.
TARGETS = {"arm64-v8a": (2, 183), "armeabi-v7a": (1, 40), "x86_64": (2, 62)}


def check_manifest(path, package):
    root = ET.parse(path).getroot()
    assert root.get("package") == package
    app = root.find("application")
    assert app.get(ANDROID + "debuggable", "false") == "false"
    # Only ReChord Dev, the separate test app, may use plain HTTP.
    assert app.get(ANDROID + "usesCleartextTraffic") == ("true" if package.endswith(".dev") else "false")
    activities = {x.get(ANDROID + "name") for x in app.findall("activity")
                  if x.get(ANDROID + "enabled") != "false"}
    for x in app.findall("activity") + app.findall("activity-alias"):
        if x.get(ANDROID + "enabled") == "false" or x.get(ANDROID + "exported") != "true":
            continue
        if x.get(ANDROID + "targetActivity", x.get(ANDROID + "name")) not in activities:
            continue
        for intent in x.findall("intent-filter"):
            actions = {i.get(ANDROID + "name") for i in intent.findall("action")}
            categories = {i.get(ANDROID + "name") for i in intent.findall("category")}
            if "android.intent.action.MAIN" in actions and "android.intent.category.LAUNCHER" in categories:
                print("Launcher:", x.get(ANDROID + "name"))
                return
    raise SystemExit("Missing enabled launcher")


def check_archive(path, variant):
    expected = set(TARGETS) if variant == "universal" else {variant}
    with ZipFile(path) as apk:
        assert apk.testzip() is None, "Corrupt APK"
        assert not any(n.upper().startswith("META-INF/") and n.upper().endswith((".RSA", ".DSA", ".EC", ".SF"))
                       for n in apk.namelist()), "Unexpected JAR signature"
        libraries = {}
        for name in apk.namelist():
            if not name.startswith("lib/") or not name.endswith(".so"):
                continue
            _, abi, library = name.split("/")
            assert abi in expected, name
            with apk.open(name) as stream:
                header = stream.read(20)
            assert header[:4] == b"\x7fELF" and header[5] == 1, name
            assert (header[4], int.from_bytes(header[18:20], "little")) == TARGETS[abi], name
            libraries.setdefault(abi, set()).add(library)
        assert set(libraries) == expected, libraries.keys()
        for abi, names in libraries.items():
            assert {"libbitchord_analysis.so", "libffmpegJNI.so", "libonnxruntime.so"} <= names, abi
            if variant != "universal":
                with ZipFile(path.parent / "ReChord-universal-unsigned.apk") as universal:
                    for name in names:
                        entry = f"lib/{abi}/{name}"
                        assert apk.getinfo(entry).CRC == universal.getinfo(entry).CRC, entry
                    assert names == {n.split("/")[-1] for n in universal.namelist()
                                     if n.startswith(f"lib/{abi}/") and n.endswith(".so")}, abi
        with path.open("rb") as raw:
            raw.seek(apk.start_dir - 16)
            assert raw.read(16) != b"APK Sig Block 42", "Unexpected APK signing block"


if __name__ == "__main__":
    check_manifest(sys.argv[3], sys.argv[4])
    check_archive(Path(sys.argv[1]), sys.argv[2])
