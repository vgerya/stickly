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
go en en-GB "x|y|z|w"; go en en-GB "Take_vitamins|Pick_up_the_order_at_the_pharmacy|Until_21:00,_code_4417|Water_the_plants"
go uk uk-UA "Випити_вітаміни|Забрати_замовлення_з_аптеки|До_21:00,_код_4417|Полити_квіти"
go ru ru-RU "Выпить_витамины|Забрать_заказ_из_аптеки|До_21:00,_код_4417|Полить_цветы"
adb logcat -d | grep -aE "FATAL|E Stickly" > maps-out/errors.txt
set +x
python3 -c "import PIL" 2>/dev/null || pip install -q pillow --break-system-packages
python3 - <<'Q'
import base64,io
from PIL import Image
for n in ['shade_en','shade_uk','shade_ru']:
    b=io.BytesIO(); Image.open(f'maps-out/{n}.png').convert('RGB').save(b,'JPEG',quality=93,subsampling=0); t=base64.b64encode(b.getvalue()).decode()
    for i in range(0,len(t),900): print('IMG',n,t[i:i+900])
Q
adb logcat -d -b crash | grep -a -A9 "FATAL EXCEPTION" | sed "s/^/CRASH /" | head -60
exit 0
