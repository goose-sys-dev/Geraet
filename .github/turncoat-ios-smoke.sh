#!/usr/bin/env bash
# Turncoat: boots an iPad simulator, installs the app, opens each screen and screenshots it.
set -u
APP="$1"; BID=com.thequartzite.turncoat
mkdir -p shots; : > shots/crash.txt
DEV=$(xcrun simctl list devices available | grep -E "iPad (Pro|Air)" | head -1 | sed -E 's/.*\(([0-9A-F-]{36})\).*/\1/')
echo "Device: $DEV"
xcrun simctl boot "$DEV"; xcrun simctl bootstatus "$DEV" -b
xcrun simctl install "$DEV" "$APP"
xcrun simctl status_bar "$DEV" override --time 9:41 2>/dev/null || true
run() {  # name, args...
  local name=$1; shift
  xcrun simctl terminate "$DEV" $BID 2>/dev/null
  out=$(xcrun simctl launch "$DEV" $BID "$@" 2>&1); pid=${out##*: }; echo "$name: $out" >> shots/launch.txt
  sleep 8
  if ! ps -p "$pid" >/dev/null 2>&1; then
    echo "CRASH on $name ($*)" >> shots/crash.txt
    ls -t ~/Library/Logs/DiagnosticReports/ 2>/dev/null | grep -i turncoat | head -1 | while read f; do head -80 ~/Library/Logs/DiagnosticReports/"$f" >> shots/crash.txt; done
  fi
  xcrun simctl io "$DEV" screenshot "shots/$name.png" >/dev/null 2>&1
}
( xcrun simctl launch --console-pty "$DEV" $BID -screen OUTBREAK -noboot true -theme green > shots/console.txt 2>&1 & ); sleep 15
xcrun simctl terminate "$DEV" $BID 2>/dev/null; sleep 1
for s in OUTBREAK TRANSFORM STITCH SETTINGS; do run "ipad-$s" -screen $s -noboot true -theme green; done
run "ipad-TRANSFORM-aero" -screen TRANSFORM -noboot true -theme aero_dark
run "ipad-boot" -theme green
ls -la shots; cat shots/crash.txt
exit 0
