#!/usr/bin/env bash
# Runs inside the emulator job. Usage: emulator-checks.sh <release.apk> <smoke|full>
set -euo pipefail
apk=$1; mode=$2; pkg=com.focuswall.app

fail() {
  echo "::error::$1"
  log=$(adb logcat -d -b crash | tail -40 | tr -d '\r' | sed 's/%/%25/g' | awk '{printf "%s%%0A", $0}')
  echo "::error title=crash log::$log"
  exit 1
}

adb shell settings put global window_animation_scale 0
adb shell settings put global transition_animation_scale 0
adb shell settings put global animator_duration_scale 0

echo "== Launch test with the release APK"
adb install -r "$apk"
adb logcat -b crash -c || true
adb shell am start -W -n "$pkg/.IconWall"
sleep 10
adb shell pidof "$pkg" || fail "The release APK is not running after launch"
adb shell uiautomator dump /sdcard/ui.xml
adb pull /sdcard/ui.xml ui.xml
grep -q "Get started" ui.xml || fail "The first screen did not appear"

echo "== Random taps through the release APK"
adb shell monkey -p "$pkg" -s 7 --throttle 120 --pct-syskeys 0 --pct-appswitch 5 400 || fail "The app crashed during random taps"
adb logcat -d -b crash > crash.txt
if grep -q "$pkg" crash.txt; then fail "The app crashed"; fi

if [ "$mode" = full ]; then
  echo "== Blocking tests with the real accessibility service"
  adb shell "echo 'chrome --disable-fre --no-default-browser-check --no-first-run' > /data/local/tmp/chrome-command-line"
  adb shell am set-debug-app --persistent com.android.chrome
  # Otherwise Chrome covers its first page with a question about notifications.
  adb shell pm grant com.android.chrome android.permission.POST_NOTIFICATIONS
  adb uninstall "$pkg"
  adb logcat -G 16M; adb logcat -c
  ./gradlew :app:connectedDebugAndroidTest || {
    echo "== Screens at the end of each test"
    adb logcat -d -s ScreenDump:I TestRunner:I BlockingTest:I | cut -c1-400
    echo "== Page starts and crashes"
    adb logcat -d | grep -E "ActivityTaskManager: START|FATAL EXCEPTION|Background activity" | cut -c1-400 | tail -80
    exit 1
  }
fi
