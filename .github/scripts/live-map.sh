#!/usr/bin/env bash
set -x
mkdir -p maps-out
at(){ adb shell cmd alarm set-time $(( $(TZ=UTC date -d "$1" +%s) * 1000 )); }
boot(){ until [ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = 1 ]; do sleep 2; done; }
go(){
  adb root; adb wait-for-device; sleep 2
  adb shell settings put global auto_time 0
  adb shell setprop persist.sys.locale "$2"; adb shell setprop persist.sys.timezone Europe/Kyiv
  adb shell stop; sleep 2; adb shell setprop sys.boot_completed 0; adb shell start; sleep 10; boot; sleep 15
  adb uninstall com.stickly.app; adb install -g androidApp/build/outputs/apk/debug/androidApp-debug.apk
  adb install -r androidApp/build/outputs/apk/androidTest/debug/androidApp-debug-androidTest.apk
  at "2026-12-24 09:00:20"; sleep 2
  adb shell "am instrument -w -e class com.stickly.app.ShadeSeed -e words '$3' com.stickly.app.test/androidx.test.runner.AndroidJUnitRunner"
  at "2026-12-26 20:17:05"; sleep 3
  adb shell am start -W -n com.stickly.app/.MainActivity; sleep 6; adb exec-out screencap -p > maps-out/app_$1.png
  adb shell input keyevent 3; sleep 2
  adb shell wm dismiss-keyguard; sleep 6; adb shell cmd statusbar expand-notifications; sleep 6
  adb exec-out screencap -p > maps-out/shade_$1.png; adb shell cmd statusbar collapse
}
set +x
n(){ adb shell dumpsys notification --noredact | grep -c "NotificationRecord.*pkg=com.stickly.app"; }
crashes(){ adb logcat -d -b crash | grep -c "Process: com.stickly.app"; }
go en en-GB "Take_vitamins|Order|note|Plants" >/dev/null 2>&1
adb logcat -b all -c
for t in "20:25:00" "20:30:00" "20:35:00"; do adb shell am kill com.stickly.app; sleep 2; echo "COLD before pid=[$(adb shell pidof com.stickly.app)]"; at "2026-12-26 $t"; sleep 8; echo "COLD time $t pid=[$(adb shell pidof com.stickly.app)] pinned=$(n) crashes=$(crashes)"; done
for l in uk ru en; do adb shell am kill com.stickly.app; sleep 2; adb shell cmd locale set-app-locales com.stickly.app --user 0 --locales $l; sleep 5; echo "COLD locale $l pinned=$(n) crashes=$(crashes)"; done
adb shell am kill com.stickly.app; sleep 2
adb install -r -g androidApp/build/outputs/apk/debug/androidApp-debug.apk; sleep 10; echo "COLD update pinned=$(n) crashes=$(crashes)"
adb uninstall com.stickly.app.test; adb shell am kill com.stickly.app; sleep 1
adb install -r androidApp/build/outputs/apk/androidTest/debug/androidApp-debug-androidTest.apk; at "2026-12-26 20:40:00"; sleep 8; echo "COLD time right after installing test apk pinned=$(n) crashes=$(crashes)"
adb logcat -d -b crash | grep -a -B2 -A3 "Process: com.stickly" | sed "s/^/CRASH /" | head -30
exit 0
