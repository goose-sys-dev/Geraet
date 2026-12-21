#!/usr/bin/env bash
# Turncoat: runs inside the emulator job. Opens each screen at phone and tablet size and screenshots it.
set -u
PKG=com.thequartzite.turncoat
mkdir -p shots
adb install -r turncoat/app/build/outputs/apk/debug/app-debug.apk
adb logcat -c
shot() { adb exec-out screencap -p > "shots/$1.png"; }
start() { adb shell am force-stop $PKG; adb shell am start -W -n $PKG/.MainActivity --ez noboot true "$@" >/dev/null; }
run() {  # size label density
  adb shell wm size "$1"; adb shell wm density "$3"; sleep 2
  for s in OUTBREAK TRANSFORM STITCH SETTINGS; do start --es screen $s; sleep 5; shot "$2-$s"; done
  start --es screen OUTBREAK --ez obdemo true; sleep 5; shot "$2-OUTBREAK-game"
  start --es screen OUTBREAK --ez obdemo true --es obsteps lock,lock,wait,unlock,lock,move,lock,wait,wait,wait; sleep 6; shot "$2-OUTBREAK-locks"
  adb shell am force-stop $PKG; adb shell am start -n $PKG/.MainActivity >/dev/null; sleep 3.5; shot "$2-boot"
}
run 1080x2400 phone 420
for t in aero aero_dark metro soviet vapor; do
  for s in OUTBREAK TRANSFORM; do start --es screen $s --es theme $t; sleep 4; shot "theme-$t-$s"; done
done
start --es screen OUTBREAK --es theme green; sleep 2
run 2560x1600 tablet 320
adb shell wm size reset; adb shell wm density reset
adb logcat -d > shots/logcat.txt
grep -A40 "FATAL EXCEPTION" shots/logcat.txt > shots/crash.txt || true
ls -la shots
exit 0
