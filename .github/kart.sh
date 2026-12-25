#!/bin/bash
# Vakit kartının on şablonu: kilit ekranında, seçim sayfasında, renk paletleriyle, günün altı vaktinde ve küçük ekranda
. .github/ortak.sh
adb shell pm grant $P android.permission.POST_NOTIFICATIONS; adb shell wm size 1220x2712; adb shell wm density 480; sleep 4
ac --ei uiTema 5 --ei sayfa 4; sleep 4
ac --ez kilitResmi true --ez xiaomiDuzen true --ez saatServisi true --ei telSaat 0 --ei secGorsel 5 --ei sayfa 1; ara "Şimdi uygula" 12; adb shell input keyevent 4; sleep 4
for i in 11 12 13 14 15 16 17 18 19 20; do ac --ei vkStil $i --ei secGorsel $((i * 3 - 28)) --ei sayfa 1; ara "Şimdi uygula" 12; adb shell input keyevent 4; sleep 3; kapa; yak; sleep 4; cek k$i; adb shell wm dismiss-keyguard; sleep 2; done
# Seçim sayfası: küçük resimler, dokunarak seçme, renk değişince küçük resimler
ac --ei sayfa 10; sleep 3; cek s0; ara ".*Çini" 3; ayar vkStil; ara ".*Seccade" 3; ayar vkStil; cek s1; kay 700; cek s2; ara "Sedef Bahçesi" 4; ayar vkPalet; adb shell input swipe 600 900 600 2300 300; sleep 1; cek s3; kay 500; kay 500; kay 500; cek s4; kay 500; cek s5; ara ".*Klasik" 3; ayar vkStil
# Paletler ve yarım saydam zemin (seçim sayfasında on şablon birlikte)
for pl in 0 2 4 6; do ac --ei vkStil 11 --ei vkPalet $pl --ei sayfa 10; sleep 2; kay 900; sleep 1; cek r$pl; kay 900; sleep 1; cek r${pl}_b; done
ac --ei vkStil 14 --ei vkPalet -1 --ei vkOpak 50 --ei sayfa 10; sleep 3; cek r_op; kay 900; cek r_op_b
# Yazı tipleri
for y in 1 2 3; do ac --ei vkStil 19 --ei yaziTipi $y --ei sayfa 10; sleep 2; kay 900; sleep 1; cek y$y; done; ac --ei yaziTipi 0 --ei sayfa 0
# Günün altı vakti: manzaranın göğü ve yanan kandil değişmeli
for z in "0 1500" "1 1500" "2 1500" "3 300" "4 900" "5 1200" "5 -1800"; do set -- $z; saatAl $1 $2 >/dev/null; ac --ei vkStil 13 --ei sayfa 10; sleep 3; cek v$1$2; done
# Tema değişince temanın kartı gelir, geri dönünce şablon kalır (dokunarak)
ac --ei vkStil 17 --ei sayfa 0; ac --ei sayfa 3; dok "Açık Cam" 5; ayar vkStil; ac --ei sayfa 3; adb shell input swipe 1000 620 300 620 400; sleep 2; dok "Sedef Bahçesi" 5; ayar vkStil
# Küçük ekran
adb shell wm size 720x1600; adb shell wm density 320; sleep 4; ac --ei vkStil 17 --ei sayfa 10; sleep 3; cek x1; ac --ei sayfa 1; cek x2
adb shell wm size 1220x2712; adb shell wm density 480; sleep 3
cokme kart; adb logcat -d | grep -A20 "FATAL EXCEPTION" | head -60
