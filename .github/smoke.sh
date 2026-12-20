#!/usr/bin/env bash
# Runs inside the emulator job. Opens each screen at phone and tablet size and screenshots it.
set -u
PKG=com.thequartzite.geraet
mkdir -p shots
adb install -r android/app/build/outputs/apk/debug/app-debug.apk
adb logcat -c
# a rigged test model in the 3D library (debug build, so run-as can write the app's files)
adb push .github/testdata/arm.glb /data/local/tmp/arm.glb >/dev/null; adb push .github/testdata/info.json /data/local/tmp/info.json >/dev/null
adb shell am start -W -n $PKG/.MainActivity --ez noboot true >/dev/null; sleep 3; adb shell am force-stop $PKG
adb shell run-as $PKG mkdir -p files/3D/20251212-120000_Test_arm
adb shell run-as $PKG cp /data/local/tmp/arm.glb files/3D/20251212-120000_Test_arm/model.glb
adb shell run-as $PKG cp /data/local/tmp/info.json files/3D/20251212-120000_Test_arm/info.json
shot() { adb exec-out screencap -p > "shots/$1.png"; }
run() {  # size label
  adb shell wm size "$1"; adb shell wm density "$3"; sleep 2
  for s in IMAGES STORY CHAT STITCH THREE_D OUTBREAK TRANSFORM SETTINGS; do
    adb shell am force-stop $PKG
    adb shell am start -W -n $PKG/.MainActivity --es screen $s --ez noboot true >/dev/null
    sleep 5; shot "$2-$s"
  done
  adb shell am force-stop $PKG
  adb shell am start -W -n $PKG/.MainActivity --es screen OUTBREAK --ez noboot true --ez obdemo true >/dev/null
  sleep 5; shot "$2-OUTBREAK-game"
  adb shell am force-stop $PKG
  adb shell am start -W -n $PKG/.MainActivity --es screen OUTBREAK --ez noboot true --ez obdemo true --es obsteps lock,lock,wait,unlock,lock,move,lock,wait,wait,wait >/dev/null
  sleep 6; shot "$2-OUTBREAK-locks"
  # boot animation once, unskipped
  adb shell am force-stop $PKG; adb shell am start -n $PKG/.MainActivity >/dev/null; sleep 3.5; shot "$2-boot"
}
run 1080x2400 phone 420
for t in aero aero_dark metro soviet vapor; do
  for s in IMAGES THREE_D OUTBREAK TRANSFORM SETTINGS; do
    adb shell am force-stop $PKG
    adb shell am start -W -n $PKG/.MainActivity --es screen $s --ez noboot true --es theme $t >/dev/null
    sleep 4; shot "theme-$t-$s"
  done
done
adb shell am force-stop $PKG; adb shell am start -W -n $PKG/.MainActivity --es screen IMAGES --ez noboot true --es theme green >/dev/null; sleep 2
run 2560x1600 tablet 320
adb shell wm size reset; adb shell wm density reset
adb logcat -d > shots/logcat.txt
grep -A40 "FATAL EXCEPTION" shots/logcat.txt > shots/crash.txt || true
ls -la shots
exit 0
