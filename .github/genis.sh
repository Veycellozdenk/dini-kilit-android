#!/bin/bash
# Beş sütunlu widget'lar: her biri boş ana ekrana eklenir. (Ana ekranda widget varken sayfadaki iki geri sayım uiautomator'ı durdurur; bu yüzden her turda ana ekran sıfırlanır.)
ADB=$(command -v adb); adb(){ timeout 40 "$ADB" "$@" </dev/null; }
. .github/ortak.sh
L=com.google.android.apps.nexuslauncher
adb shell wm size 1220x2712; adb shell wm density 480; sleep 10; kapat
for wb in 5x2 5x3 5x1; do
  ac --ei sayfa 9 --ei uiTema 5; kapat; echo "$(date +%T) $wb"; ara "$wb" 3; cek g_$wb; ara "Ana ekrana ekle" 6; cek g_ekle_$wb; dok "Add to home screen" 5
  adb shell input keyevent 3; sleep 4; cek g_ev_${wb}_1; adb shell input swipe 1100 1500 100 1500 200; sleep 4; cek g_ev_${wb}_2
  adb shell dumpsys appwidget > /tmp/aw.txt; grep "    provider=.*Genis" /tmp/aw.txt
  adb shell pm clear $L; adb shell input keyevent 3; sleep 10
done
cokme genis
