#!/bin/bash
# Kilit ekranındaki vakit, kalan süre ve konum kendiliğinden yenileniyor mu?
. .github/ortak.sh
adb shell settings put global auto_time 0; adb shell cmd location set-location-enabled true
adb shell pm grant $P android.permission.POST_NOTIFICATIONS
ac --ei sayfa 4; sleep 6
ac --ei tamEkranTema 0 --ez onizleme true --ez xiaomiDuzen true --ez kilitResmi true --ez saatServisi true --ei telSaat 0 --ei secGorsel 5
saatAl 2 100; ac --ez uygula true; sleep 12; durum "A0 uygulandi"
kapa; yak; sleep 5; cek t01_ogleden_once; durum "A1 ogleden once"; kapa
sleep 110; durum "A2 ekran kapali, ogle gecti"; yak; sleep 1; cek t02_ogle_gecti_1sn; sleep 5; cek t03_ogle_gecti_6sn; durum "A3 ekran acildi"
# Servis kapatılmış: yalnız alarm
kapa; saatAl 3 100; sleep 6; adb shell am stopservice -n $P/com.bizozdenkiz.kilit.SaatServisi; sleep 1; durum "B0 servis durdu"
adb shell dumpsys alarm | grep -A6 "$P" | grep -iE "DEGIS|policyWhenElapsed|exactAllow" | head -4
sleep 120; durum "B1 ekran kapali, ikindi gecti (alarm)"; yak; sleep 6; cek t04_servissiz_ikindi_gecti; durum "B2"
# Resim iki ekrandayken ana ekranı başkası alırsa Android eski resmi kilide taşır; kilit güncellenmeye devam etmeli
adb shell wm dismiss-keyguard; sleep 61; kapa; sleep 3; adb shell wm dismiss-keyguard; durum "D0 resim iki ekranda"; ac --ez statikDuvar true; durum "D1 ana ekran baska"; adb shell input keyevent 3; sleep 61; kapa; yak; sleep 6; durum "D2 kilit surer"; cek t06_ana_ekran_baska
# Konum: İnegöl → İzmir, uygulama açılmadan
adb shell pm grant $P android.permission.ACCESS_COARSE_LOCATION; adb shell pm grant $P android.permission.ACCESS_BACKGROUND_LOCATION
adb shell wm dismiss-keyguard; sleep 1
(for _ in $(seq 25); do adb emu geo fix 29.51 40.08 >/dev/null; sleep 2; done) & ac --ez otoKonum true --ei sayfa 4; sleep 44; cek t07_konum_inegol; durum "E0 inegol"; wait
adb shell input keyevent 3; kapa; sleep 70; adb shell cmd alarm set-time $(( ($(adb shell date +%s | tr -d '\r') + 900) * 1000 )); sleep 3
(for _ in $(seq 25); do adb emu geo fix 27.14 38.42 >/dev/null; sleep 2; done) & sleep 1; yak; sleep 46; cek t08_konum_izmir_kilit; durum "E1 izmir (uygulama acilmadan)"; wait
kapa; adb shell cmd alarm set-time $(( ($(adb shell date +%s | tr -d '\r') + 900) * 1000 )); (for _ in $(seq 25); do adb emu geo fix 27.14 38.42 >/dev/null; sleep 2; done) & sleep 3; yak; sleep 46; cek t08b_konum_izmir_kilit; durum "E2 izmir (ikinci ekran acilisi)"; wait
# Canlı duvar kâğıdı + kilit resmi: resim boş yere tekrar tekrar basılmamalı
adb shell wm dismiss-keyguard; sleep 1; ac --ei sayfa 0; ara "Şimdi uygula" 9; cek t09_secici; ara "Devam" 6; cek t09a_kurulum; adb shell input tap 540 2248; sleep 3; cek t09b_secici2; adb shell input tap 540 1353; sleep 12; durum "F0 canli duvar kagidi"
adb shell input keyevent 3; sleep 15; a=$(kimlik); sleep 30; b=$(kimlik); echo "F1 30 sn arayla kimlik: $a / $b"
kapa; sleep 61; yak; sleep 6; durum "F2"; cek t10_canli_kilit
# Başka uygulama kilide resim koyarsa en son eklenen kalır
adb shell wm dismiss-keyguard; sleep 1; ac --ez yabanciKilit true --ei sayfa 0; sleep 4; kapa; sleep 61; yak; sleep 6; durum "G yabanci kilit resmi kalmali"; cek t11_yabanci_kilit
adb shell wm dismiss-keyguard; sleep 1; ac --ez uygula true; sleep 10; durum "G2 Simdi uygula sonrasi"
adb logcat -d | grep ' Konum' | tail -20
cokme tazele
