#!/usr/bin/env bash
# Boots an iPad simulator, installs the app, opens each screen (and the new themes) and screenshots them.
set -u
APP="$1"; BID=com.thequartzite.geraet
mkdir -p shots; : > shots/crash.txt
{ ls -la "$APP"; echo; plutil -p "$APP/Info.plist"; echo; codesign -dv "$APP" 2>&1; } > shots/app.txt 2>&1
DEV=$(xcrun simctl list devices available | grep -E "iPad (Pro|Air)" | head -1 | sed -E 's/.*\(([0-9A-F-]{36})\).*/\1/')
echo "Device: $DEV"
xcrun simctl boot "$DEV"; xcrun simctl bootstatus "$DEV" -b
xcrun simctl install "$DEV" "$APP"
DATA=$(xcrun simctl get_app_container "$DEV" $BID data)
mkdir -p "$DATA/Documents/NovelAI/3D/20251212-120000_Test_arm"
cp .github/testdata/arm.glb "$DATA/Documents/NovelAI/3D/20251212-120000_Test_arm/model.glb"
cp .github/testdata/info.json "$DATA/Documents/NovelAI/3D/20251212-120000_Test_arm/info.json"
xcrun simctl status_bar "$DEV" override --time 9:41 2>/dev/null || true
run() {  # name, args...
  local name=$1; shift
  xcrun simctl terminate "$DEV" $BID 2>/dev/null
  out=$(xcrun simctl launch "$DEV" $BID "$@" 2>&1); pid=${out##*: }; echo "$name: $out" >> shots/launch.txt
  sleep 8
  if ! ps -p "$pid" >/dev/null 2>&1; then
    echo "CRASH on $name ($*)" >> shots/crash.txt
    ls -t ~/Library/Logs/DiagnosticReports/ 2>/dev/null | grep -i geraet | head -1 | while read f; do head -80 ~/Library/Logs/DiagnosticReports/"$f" >> shots/crash.txt; done
  fi
  xcrun simctl io "$DEV" screenshot "shots/$name.png" >/dev/null 2>&1
}
# First launch with the console attached: an uncaught Kotlin exception is printed here.
( xcrun simctl launch --console-pty "$DEV" $BID -screen IMAGES -noboot true -theme green > shots/console.txt 2>&1 & ); sleep 15
xcrun simctl terminate "$DEV" $BID 2>/dev/null; sleep 1
for s in IMAGES STORY CHAT STITCH THREE_D SETTINGS; do run "ipad-$s" -screen $s -noboot true -theme green; done
for t in aero aero_dark metro soviet vapor modern; do run "ipad-theme-$t" -screen IMAGES -noboot true -theme $t; done
run "ipad-3d-aero" -screen THREE_D -noboot true -theme aero_dark
run "ipad-boot" -theme green
ls -la ~/Library/Logs/DiagnosticReports/ > shots/reports.txt 2>&1
for f in $(ls -t ~/Library/Logs/DiagnosticReports/ 2>/dev/null | head -3); do echo "== $f"; head -120 ~/Library/Logs/DiagnosticReports/$f; done > shots/reports-head.txt 2>&1
xcrun simctl spawn "$DEV" log show --last 5m --predicate 'process CONTAINS "Geraet" OR eventMessage CONTAINS "Geraet"' --style compact 2>/dev/null | tail -200 > shots/log.txt
ls -la shots; cat shots/crash.txt
exit 0
