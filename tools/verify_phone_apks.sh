#!/usr/bin/env bash
# Shared by GitHub Actions health and production jobs. No signing keys required.
set -euo pipefail
# prod is ReChord itself; dev is ReChord Dev, which installs next to it.
flavor=${1:-prod}
case $flavor in
  prod) label=ReChord package=io.github.sanketh2o11.rechord ;;
  dev) label='ReChord Dev' package=io.github.sanketh2o11.rechord.dev ;;
  *) echo "Unknown app: $flavor"; exit 1 ;;
esac
tools=$(ls -d "$ANDROID_HOME"/build-tools/* | sort -V | tail -1)
analyzer="$ANDROID_HOME/cmdline-tools/latest/bin/apkanalyzer"
if [[ ! -x "$analyzer" ]]; then
  analyzer=$(find "$ANDROID_HOME/cmdline-tools" -type f -name apkanalyzer -executable | sort -V | tail -1)
fi
test -x "$analyzer"
test -s app/build/outputs/mapping/"$flavor"Release/mapping.txt
src=app/build/outputs/apk/$flavor/release
out=$(mktemp -d)
shopt -s nullglob
all=("$src"/*.apk)
[[ ${#all[@]} == 4 ]] || { echo "Expected exactly four phone APKs"; exit 1; }

for abi in universal arm64-v8a armeabi-v7a x86_64; do
  matches=("$src"/*-"$abi"-*.apk)
  [[ ${#matches[@]} == 1 ]] || { echo "Expected one $abi APK"; exit 1; }
  apk=${matches[0]}
  "$tools/zipalign" -c 4 "$apk"
  "$tools/aapt" dump badging "$apk" > "$out/badging.txt"
  grep -Fqx "application-label:'$label'" "$out/badging.txt"
  grep -F "versionCode='51' versionName='1.13.1'" "$out/badging.txt"
  "$analyzer" manifest print "$apk" > "$out/manifest.xml"
  unzip -p "$apk" 'assets/composeResources/*/drawable/ic_logo.xml' | cmp - sharedUi/src/commonMain/composeResources/drawable/ic_logo.xml
  for f in Logo.svg LogoTransparent.svg; do
    unzip -p "$apk" "assets/$f" | cmp - "app/src/main/assets/$f"
  done
  cp "$apk" "$out/ReChord-$abi-unsigned.apk"
  python3 -E tools/check_phone_apk.py "$out/ReChord-$abi-unsigned.apk" "$abi" "$out/manifest.xml" "$package"
done

# Expose the set to artifact upload only after every variant passes.
(cd "$out" && sha256sum *.apk | tee SHA256SUMS)
mkdir verified-phone
mv "$out"/*.apk "$out/SHA256SUMS" verified-phone/
