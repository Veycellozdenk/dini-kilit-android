#!/bin/bash
# Sahiplik uyarısı, Görseller'deki önizleme, widget boyutları ve yazı tipleri
. .github/ortak.sh
adb shell pm grant $P android.permission.POST_NOTIFICATIONS; adb shell wm size 1220x2712; adb shell wm density 480; sleep 4
for u in 9 10 0; do ac --ei uiTema $u --ei sayfa 0; sleep 3; cek k${u}_ana; ac --ei sayfa 1; sleep 4; cek k${u}_gorsel; done
ac --ei uiTema 9 --ei sayfa 1; kay 900; cek k_gorsel_alt; ac --ei sayfa 0; kay 900; cek k_ana_alt
# Uyarı: aynı resim yeni kimlikle → uyarı yok; yabancı resim → kart; düğme → düzelir
ac --ez kilitResmi true --ez xiaomiDuzen true --ez saatServisi true --ei telSaat 0 --ei secGorsel 5 --ei sayfa 1; ara "Şimdi uygula" 9; cek u0a; adb shell input keyevent 4; sleep 3; cek u0_uygulandi; durum "U0 uygulandi"
sleep 50; ac --ez ayniKilit true --ei sayfa 1; sleep 12; adb shell input keyevent 3; sleep 2; adb shell am start -n $A >/dev/null; sleep 5; durum "U1 ayni resim, yeni kimlik (uyari olmamali)"; cek u1_ayni
ac --ez yabanciKilit true --ei sayfa 1; sleep 8; adb shell input keyevent 3; sleep 2; adb shell am start -n $A >/dev/null; sleep 5; durum "U2 yabanci resim (uyari olmali)"; cek u2_yabanci; ac --ei sayfa 0; sleep 3; cek u2b_yabanci_ana
ara "Huzur Vakti'ni yeniden koy" 14; adb shell input keyevent 4; sleep 7; durum "U3 yeniden kondu"; cek u3_duzeldi
adb logcat -d | grep Sahiplik | tail -5
# Widget
ac --ei sayfa 9; cek w0; for wb in 1x1 1x2 2x1 4x1 3x3 4x4 5x5; do ara "$wb" 2; adb shell input swipe 600 900 600 2300 300; sleep 1; cek w_$wb; done
ara "Ayet / hadis" 2; ara "4x2" 2; adb shell input swipe 600 900 600 2300 300; sleep 1; cek w_soz; ara "Namaz vakitleri" 2; ara "Ana ekrana ekle" 5; cek w_ekle; dok "Add to home screen" 4; adb shell input keyevent 3; sleep 3; cek w_ana_ekran; ac --ei sayfa 9; kay 700; kay 700; kay 700; cek w_ekliler
# Yazı tipleri
ac --ei sayfa 3; cek f_ayar; for f in 1 2 3 0; do ac --ei yaziTipi $f --ei uiTema 5 --ei sayfa 0; sleep 2; cek f${f}_ana; done
for u in 6 7 8 1 4; do ac --ei uiTema $u --ei sayfa 0; sleep 2; cek f_tema$u; done
ac --ei uiTema 10; for s in 2 4 6 7 8 10; do ac --ei sayfa $s; sleep 2; cek f_s$s; done
kapa; yak; sleep 5; cek f_kilit; adb shell wm dismiss-keyguard
adb shell wm size 720x1600; adb shell wm density 320; sleep 4; for u in 5 10; do for s in 0 1 9 3; do ac --ei uiTema $u --ei sayfa $s; sleep 3; cek kk${u}_$s; done; done
adb shell wm size 1220x2712; adb shell wm density 480; sleep 3
cokme yeni; adb logcat -d | grep -A20 "FATAL EXCEPTION" | head -60
