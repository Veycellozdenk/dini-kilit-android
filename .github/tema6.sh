#!/bin/bash
# Zümrüt Huzur teması: bütün sayfalar, dokunuşlar, küçük ekran; ardından öteki temalarda değişiklik var mı?
. .github/ortak.sh
adb shell pm grant $P android.permission.POST_NOTIFICATIONS; adb shell wm size 1220x2712; adb shell wm density 480; sleep 4
ac --ei uiTema 10 --ei sayfa 0; sleep 3; cek z1_ana; kay 900; cek z2_ana_alt; kay 900; cek z3_ana_alt2
ac --ei sayfa 0; ara "Oku" 4; cek z4_oku; adb shell input keyevent 4; sleep 2
for s in 4 7 1 2 3 8 9 10; do ac --ei sayfa $s; sleep 2; cek z_s$s; done
ac --ei sayfa 4; kay 900; cek z5_vakit_alt; ara "Pusulayı aç" 4; cek z6_pusula; kay 900; cek z7_pusula_alt
ac --ei sayfa 0; ara "Zikirmatik" 3; cek z8_zikir
adb shell wm size 720x1600; adb shell wm density 320; sleep 4; for s in 0 4 7; do ac --ei sayfa $s; sleep 2; cek zk_s$s; done
adb shell wm size 1220x2712; adb shell wm density 480; sleep 4
for u in 5 6 7 8 9 1; do for s in 0 4 7; do ac --ei uiTema $u --ei sayfa $s; sleep 1; cek y${u}_$s; done; done
ac --ei uiTema 5 --ei sayfa 3; for _ in 1 2 3; do adb shell input swipe 1000 620 300 620 300; sleep 1; done; cek z9_ayar; b=$(merkez "Zümrüt Huzur"); echo "tema secimi: $b"; adb shell input tap ${b% *} $(( ${b#* } - 120 )); sleep 4; cek z9b_secildi
cokme tema6
