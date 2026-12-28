#!/usr/bin/env bash
# Ставит уже собранные APK и запускает проверку сам: Gradle после теста удалил бы приложение вместе со снимками.
set -uo pipefail
mkdir -p maps-out
adb install -r -g androidApp/build/outputs/apk/debug/androidApp-debug.apk || exit 1
adb install -r androidApp/build/outputs/apk/androidTest/debug/androidApp-debug-androidTest.apk || exit 1
adb logcat -c
adb shell am instrument -w -e class com.stickly.app.LiveMapTest,com.stickly.app.MapGestureTest \
  com.stickly.app.test/androidx.test.runner.AndroidJUnitRunner | tee maps-out/result.txt
adb logcat -d > maps-out/logcat.txt
grep -a 'STRESS' maps-out/logcat.txt
adb pull /sdcard/Android/data/com.stickly.app/files/maps maps-out/shots || true
# am instrument возвращает 0 и при падениях: судим по итоговой строке.
grep -qE '^OK \([0-9]+ tests?\)' maps-out/result.txt
