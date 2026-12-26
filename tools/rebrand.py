"""Rename the upstream project's name to ReChord across the repository.

    python3 -I tools/rebrand.py          rename in place
    python3 -I tools/rebrand.py --check  list what would change, fail if any

Run it on an upstream branch before merging it, so both sides say ReChord.

Left alone on purpose:
- credits, copyright lines, licences and links to the upstream project;
- the `com.music.bitchord` package: home screen icons and widgets are saved under it;
- names of saved settings and backups, or people would be signed out;
- names other software reads: Connect pairing, the watch link and addon sign-in.
"""
import re
import subprocess
import sys
from pathlib import Path

SKIP = re.compile(
    r'^(docs/upstream/|licenses/|LICENSE$|README\.md$|MAINTAINERS\.md$'
    r'|tools/(rebrand|check_rechord)\.py$|web/app/src/playback/automix/NOTICE\.md$'
    r'|backend/main_test\.go$)'
)
# Matched first and kept as they are.
KEEP = [
    r'com[./_]music[./_]bitchord',
    r'(?:TeamBitChord|kushagrasinghx)/BitChord(?:-PC)?',
    r'Copyright[^\n]*BitChord[^\n]*',
    r'Modified for BitChord',
    r'X-BitChord-(?:Token|Proof)',
    r'WWW-Authenticate: BitChord',
    r'startsWith\("BitChord", ignoreCase = true\)',
    r'"""BitChord realm="bitchord-addons"',
    r'[\w.-]*bitchord(?:-8bw)?\.(?:kushagrasingh\.in|in\b|pages\.dev)',
    r'bitchord-(?:addon-proof|desktop-attest|connect)/v1',
    r'_bitchord\._tcp', r'\bbitchordAuth\b', r'(?i:x-bitchord-\(\?)',
]
EVERYWHERE = [
    (r'github\.com/KabirSinghBhatia/BitChord', 'github.com/Sanketh2o11/ReChord'),
    (r'BitChord', 'ReChord'),
    (r'\bbitchord_red', 'rechord_red'),
    (r'\bwidget_open_bitchord\b', 'widget_open_rechord'),
    (r'\bsaved_to_bitchord_folder\b', 'saved_to_rechord_folder'),
    (r'\bcounted_on_device_with_bitchord\b', 'counted_on_device_with_rechord'),
    (r'\b(lib)?bitchord_(analysis|dsd|dst|exclusive|libusb|usb)\b', r'\1rechord_\2'),
    (r'\bbitchord(VersionCode|VersionName|BetaSuffix)\b', r'rechord\1'),
    (r'(\b|-P)bitchord\.(bundleWear|wearDebuggable)\b', r'\1rechord.\2'),
    (r'\bbitchord::(smart|usb)\b', r'rechord::\1'),
    (r'\bBITCHORD_NATIVE_DIR\b', 'RECHORD_NATIVE_DIR'),
    (r'\bbitchord://party', 'rechord://party'),
    (r'"bitchord-(lyrics|replay|smart-analysis|backup-\$)', r'"rechord-\1'),
]
# Nothing here has shipped from this repository, so no saved data depends on it.
UNSHIPPED = re.compile(r'^(web/|\.github/|backend/|keystore\.properties\.example$|docs/|wearos/README\.md$)')
ANY_CASE = [(r'bitchord', 'rechord'), (r'BITCHORD', 'RECHORD')]


def rebrand(name, text):
    kept = []

    def park(match):
        kept.append(match.group(0))
        return f'\0{len(kept) - 1}\0'

    text = re.sub('|'.join(KEEP), park, text)
    rules = EVERYWHERE + (ANY_CASE if UNSHIPPED.match(name) else [])
    if name.endswith('strings.xml'):
        text = re.sub(r'(?<=>)[^<]*bitchord[^<]*(?=<)', lambda m: re.sub('(?i)bitchord', 'ReChord', m.group(0)), text, flags=re.I)
    for pattern, new in rules:
        text = re.sub(pattern, new, text)
    return re.sub('\0(\\d+)\0', lambda m: kept[int(m.group(1))], text)


def main():
    check = '--check' in sys.argv[1:]
    names = subprocess.run(['git', 'ls-files', '-z'], check=True, capture_output=True, text=True).stdout.split('\0')
    stale = []
    for name in filter(None, names):
        path = Path(name)
        if SKIP.match(name) or not path.is_file() or path.is_symlink():
            continue
        raw = path.read_bytes()
        if b'\0' in raw or b'bitchord' not in raw.lower() and 'BitChord' not in name:
            continue
        try:
            text = raw.decode('utf-8')
        except UnicodeDecodeError:
            continue
        renamed = rebrand(name, text)
        target = name.replace('BitChord', 'ReChord')
        if renamed == text and target == name:
            continue
        stale.append(name)
        if not check:
            path.write_bytes(renamed.encode('utf-8'))
            if target != name:
                subprocess.run(['git', 'mv', name, target], check=True)
    if check and stale:
        print('The upstream name is back in:', *stale, 'Run tools/rebrand.py.', sep='\n  ')
        return 1
    print('PASS upstream name only where it belongs' if check else f'renamed in {len(stale)} files')
    return 0


if __name__ == '__main__':
    sys.exit(main())
