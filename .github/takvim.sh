#!/bin/bash
# Dinî günler, açıklamalar, aylık takvim, imsakiye, bayram namazı ve kerahat vakitleri
. .github/ortak.sh
adb shell pm grant $P android.permission.POST_NOTIFICATIONS; adb shell wm size 1220x2712; adb shell wm density 480; sleep 4
oku(){ adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; echo "[$1]"; adb shell cat /sdcard/u.xml | tr -d '\r' | grep -oE 'text="[^"]+"' | sed 's/text=//' | tr '\n' ' ' | cut -c1-2600; echo; }
ac --ei uiTema 5 --ei sayfa 4; sleep 8; yer; cek q_vakit; oku vakitler; kay 900; cek q_vakit2; oku kerahat
ara "🌙 Dinî günler" 3; cek q_liste; [ "$1" = kisa ] && { ac --ei sayfa 12 --es dgun M; cek d_M; ac --ei sayfa 13; cek q_ay; ac --ei sayfa 13 --ez imsakiye true; cek q_imsakiye; cokme takvim; exit 0; }
 oku liste; kay 700; cek q_liste2; oku liste2; for _ in 1 2 3 4 5 6 7 8 9 10; do kay 600; done; cek q_liste_son; oku liste_son
ac --ei sayfa 11; ara "Miraç Kandili" 3; cek q_mirac; adb shell input keyevent 4; sleep 2; var "Dinî Günler ve Geceler" && echo "geri tamam" || echo "HATA geri"
for g in U G M B O K A R C Q Y S V; do ac --ei sayfa 12 --es dgun $g; cek d_$g; oku "gun $g"; kay 700; kay 700; cek d_${g}_2; oku "gun $g son"; done
ac --ei sayfa 13; sleep 2; cek q_ay; oku ay; kay 900; cek q_ay_alt; ac --ei sayfa 13; ara "Sonraki ay" 3; cek q_ay1; oku ay1; ara "Sonraki ay" 3; ara "Sonraki ay" 3; cek q_mart; oku mart; kay 1100; oku mart2; cek q_mart2; ac --ei sayfa 13; ara "Önceki ay" 3; cek q_onceki; oku onceki
ac --ei sayfa 13; ara "Ramazan" 3; cek q_imsakiye; oku imsakiye; kay 900; cek q_imsakiye2
# Öteki temalar
for u in 0 1 2 3 7 10; do for s in 11 13 4; do ac --ei uiTema $u --ei sayfa $s; sleep 1; cek t${u}_$s; done; ac --ei sayfa 12 --es dgun M; cek t${u}_12; ac --ei sayfa 0; kay 900; cek t${u}_0; done
# Kandil akşamı, arefe, bayram ve Ramazan günü; kerahat içinde bir an
gun(){ adb shell cmd alarm set-time $(( $(TZ=Europe/Istanbul date -d "$1" +%s) * 1000 )); sleep 4; }
i=0; for z in "2027-01-04 20:00" "2027-02-10 04:30" "2027-03-08 15:00" "2027-03-09 07:30" "2027-05-17 12:58"; do i=$((i+1)); gun "$z"; ac --ei uiTema 5 --ei sayfa 0; kay 1000; cek z${i}_ana; oku "ana $z"; ac --ei sayfa 11; cek z${i}_liste; ac --ei sayfa 13; cek z${i}_ay; ac --ei sayfa 4; kay 900; cek z${i}_vakit; done
adb shell wm size 720x1600; adb shell wm density 320; sleep 4; for s in 11 13 4; do ac --ei uiTema 5 --ei sayfa $s; cek x_$s; done; ac --ei sayfa 12 --es dgun Q; cek x_12
adb shell wm size 1220x2712; adb shell wm density 480; sleep 3
cokme takvim; adb logcat -d | grep -A20 "FATAL EXCEPTION" | head -60
