#!/bin/bash
# Beş sütunlu widget'lar: sayfadaki önizleme, ana ekrana ekleme ve ana ekrandaki görünüm
. .github/ortak.sh
bekle(){ for _ in 1 2 3; do adb shell dumpsys window | grep -q "Application Not Responding" || return; dok Wait 8; done; }
ac --ei sayfa 9 --ei uiTema 5; sleep 20; bekle
for d in 480 380; do adb shell wm size 1220x2712; adb shell wm density $d; sleep 15; bekle
  for wb in 5x1 5x2 5x3; do
    ac --ei sayfa 9; bekle; for _ in 1 2 3; do o=$(ara "$wb" 2); echo "$o"; echo "$o" | grep -q HATA || break; ac --ei sayfa 9; bekle; done
    cek g_${d}_$wb; for _ in 1 2 3; do o=$(ara "Ana ekrana ekle" 6); echo "$o"; echo "$o" | grep -q HATA || break; adb shell input swipe 600 1000 600 2000 300; done
    cek g_${d}_ekle_$wb; dok "Add to home screen" 5; done
  adb shell input keyevent 3; sleep 5; cek g_${d}_ev1; for n in 2 3 4; do adb shell input swipe 1100 1300 100 1300 200; sleep 3; cek g_${d}_ev$n; done
done
adb shell dumpsys appwidget | tr -d '\r' | grep -E "Genis" | sort | uniq -c
adb shell wm density 480; cokme genis; adb logcat -d | grep -A20 "FATAL EXCEPTION" | head -40
