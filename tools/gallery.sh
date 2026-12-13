#!/usr/bin/env bash
set -euo pipefail
pkg=$1
failed=0
# Allow the emulator's first-boot setup dialogs to clear before Home.
for screen in library now-playing lyrics replay home; do
  adb shell am force-stop "$pkg"
  adb logcat -c
  adb shell am start -n "$pkg/com.music.bitchord.capture.CaptureActivity" --es screen "$screen"
  ready=false
  for i in {1..28}; do
    sleep 2
    if adb logcat -d -s ReChordCaptures:I | grep -F "READY screen=$screen sample=fictional lyrics=original covers=10/10"; then
      ready=true
      break
    fi
    if adb logcat -b crash -d | grep -F 'FATAL EXCEPTION'; then break; fi
  done
  if [[ $ready != true ]]; then
    adb logcat -b crash -d | tail -60
    failed=1
  fi
  for n in 1 2; do
    sleep 6
    adb exec-out screencap -p > "gallery/$screen-$n.png"
    test -s "gallery/$screen-$n.png"
  done
  adb shell dumpsys activity activities | grep -E 'ResumedActivity|topResumedActivity' | grep -F 'CaptureActivity' || failed=1
done
exit "$failed"
