#!/bin/bash
# Beş sütunlu widget'lar: sayfadaki önizleme, ana ekrana ekleme ve ana ekrandaki görünüm
ADB=$(command -v adb); adb(){ timeout 40 "$ADB" "$@" </dev/null; }
. .github/ortak.sh
adb shell wm size 1220x2712; adb shell wm density 480; sleep 10; kapat
for wb in 5x1 5x2 5x3; do
  ac --ei sayfa 9 --ei uiTema 5; kapat; echo "$(date +%T) $wb"; ara "$wb" 3; ara "Ana ekrana ekle" 6; cek g_ekle_$wb; dok "Add to home screen" 5
  ac --ei sayfa 9; ara "$wb" 3; adb shell input swipe 600 900 600 2300 300; adb shell input swipe 600 900 600 2300 300; sleep 2; cek g_$wb
done
for n in 1 2 3 4; do [ $n = 1 ] && adb shell input keyevent 3 || adb shell input swipe 1100 1500 100 1500 200; sleep 4; cek g_ev$n; done
adb shell dumpsys appwidget > /tmp/aw.txt; grep Genis /tmp/aw.txt | sort | uniq -c
cokme genis
