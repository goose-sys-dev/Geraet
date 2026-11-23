#!/usr/bin/env bash
# Boots an iPad simulator, installs the app, opens each screen (and the new themes) and screenshots them.
set -u
APP="$1"; BID=com.thequartzite.geraet
mkdir -p shots; : > shots/crash.txt
DEV=$(xcrun simctl list devices available | grep -E "iPad (Pro|Air)" | head -1 | sed -E 's/.*\(([0-9A-F-]{36})\).*/\1/')
echo "Device: $DEV"
xcrun simctl boot "$DEV"; xcrun simctl bootstatus "$DEV" -b
xcrun simctl install "$DEV" "$APP"
xcrun simctl status_bar "$DEV" override --time 9:41 2>/dev/null || true
run() {  # name, args...
  local name=$1; shift
  xcrun simctl terminate "$DEV" $BID 2>/dev/null
  out=$(xcrun simctl launch "$DEV" $BID "$@" 2>&1); pid=${out##*: }
  sleep 8
  if ! ps -p "$pid" >/dev/null 2>&1; then
    echo "CRASH on $name ($*)" >> shots/crash.txt
    ls -t ~/Library/Logs/DiagnosticReports/ 2>/dev/null | grep -i geraet | head -1 | while read f; do head -80 ~/Library/Logs/DiagnosticReports/"$f" >> shots/crash.txt; done
  fi
  xcrun simctl io "$DEV" screenshot "shots/$name.png" >/dev/null 2>&1
}
for s in IMAGES STORY CHAT STITCH SETTINGS; do run "ipad-$s" -screen $s -noboot true -theme green; done
for t in aero metro soviet vapor modern; do run "ipad-theme-$t" -screen IMAGES -noboot true -theme $t; done
run "ipad-boot" -theme green
xcrun simctl spawn "$DEV" log show --last 5m --predicate 'process == "Geraet"' --style compact 2>/dev/null | tail -200 > shots/log.txt
ls -la shots; cat shots/crash.txt
exit 0
