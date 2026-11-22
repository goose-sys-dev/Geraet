#!/usr/bin/env bash
# Runs inside the emulator job. Opens each screen at phone and tablet size and screenshots it.
set -u
PKG=com.thequartzite.geraet
mkdir -p shots
adb install -r android/app/build/outputs/apk/debug/app-debug.apk
adb logcat -c
shot() { adb exec-out screencap -p > "shots/$1.png"; }
run() {  # size label
  adb shell wm size "$1"; adb shell wm density "$3"; sleep 2
  for s in IMAGES STORY CHAT STITCH SETTINGS; do
    adb shell am force-stop $PKG
    adb shell am start -W -n $PKG/.MainActivity --es screen $s --ez noboot true >/dev/null
    sleep 5; shot "$2-$s"
  done
  # boot animation once, unskipped
  adb shell am force-stop $PKG; adb shell am start -n $PKG/.MainActivity >/dev/null; sleep 3.5; shot "$2-boot"
}
run 1080x2400 phone 420
run 2560x1600 tablet 320
adb shell wm size reset; adb shell wm density reset
adb logcat -d > shots/logcat.txt
grep -A40 "FATAL EXCEPTION" shots/logcat.txt > shots/crash.txt || true
ls -la shots
exit 0
