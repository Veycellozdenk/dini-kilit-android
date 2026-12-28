#!/bin/bash
# Kavisli widget tasarımları: bütün boyutlar, günün saatleri, seçim sayfası ve ana ekrana ekleme
ADB=$(command -v adb); adb(){ timeout 40 "$ADB" "$@" </dev/null; }
. .github/ortak.sh
L=com.google.android.apps.nexuslauncher
adb shell wm size 1220x2712; adb shell wm density 480; sleep 10; kapat
for t in 1 2 3 4 5; do for s in 6 0 3 5; do ac --ei widgetSayfa $s --ez widgetTest true --ei widgetTasarim $t --ei widgetDk 700; cek k_t${t}_$s; done; done
for d in 120 430 850 1000 1100; do ac --ei widgetSayfa 6 --ez widgetTest true --ei widgetTasarim 4 --ei widgetDk $d; cek k_gok_$d; done
ac --ei widgetSayfa 6 --ez widgetTest true --ei widgetTasarim 1 --ei widgetOlcek 80; cek k_olcek80
n=0; for t in "Zümrüt Kavis:5x2" "Güneş Yayı:5x3" "Saydam Cam:5x2" "Günün Göğü:5x2" "Yüzen Kapsüller:5x2" "Zümrüt Kavis:5x1"; do n=$((n+1)); b=${t#*:}; a=${t%:*}
  ac --ei sayfa 9 --ei uiTema 5; kapat; echo "$(date +%T) $a $b"; ara "$b" 3; ara "$a" 3; cek k_sec$n; adb shell input swipe 600 700 600 2400 200; adb shell input swipe 600 700 600 2400 200; sleep 2; cek k_ust$n; ara "Ana ekrana ekle" 6; cek k_ekle$n; dok "Add to home screen" 5
  adb shell input keyevent 3; sleep 4; cek k_ev$n; adb shell input swipe 1100 1500 100 1500 200; sleep 3; cek k_evb$n
  adb shell cat $PR/widget.xml | tr -d '\r' | grep -E "tasarim|palet|opaklik"; adb shell pm clear $L; adb shell input keyevent 3; sleep 10
done
cokme widget
