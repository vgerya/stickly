#!/usr/bin/env bash
# Google Play: 64-битные библиотеки обязаны работать на устройствах со страницами памяти 16 КБ.
# Проверяет APK или AAB: набор процессоров и выравнивание сегментов.
set -euo pipefail
file=$1; expected=$2 # например "arm64-v8a armeabi-v7a"
dir=$(mktemp -d); trap 'rm -rf "$dir"' EXIT
unzip -q "$file" '*.so' -d "$dir"
actual=$(find "$dir" -name '*.so' -printf '%h\n' | xargs -n1 basename | sort -u | xargs)
if [ "$actual" != "$expected" ]; then echo "::error::Процессоры в $file: '$actual', ожидались '$expected'"; exit 1; fi
bad=0
while IFS= read -r so; do
  while read -r align; do
    if (( align < 0x4000 )); then echo "::error::${so#"$dir"/}: выравнивание $align, нужно не меньше 0x4000"; bad=1; fi
  done < <(readelf -lW "$so" | awk '$1 == "LOAD" { print $NF }')
done < <(find "$dir" -path '*/lib/*64*/*.so') # только имя процессора: «64» бывает и в имени временной папки
if [ "$bad" = 0 ]; then echo "$file: $actual, 16 КБ — в порядке"; fi
exit "$bad"
