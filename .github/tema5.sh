#!/bin/bash
# İlk beş temanın kendi ana sayfaları, menüleri, kilit kartları; saatler, dokunuşlar, küçük ekran
. .github/ortak.sh
adb shell pm grant $P android.permission.POST_NOTIFICATIONS; adb shell wm size 1220x2712; adb shell wm density 480; sleep 4
ac --ei yaziTipi 4 --ei sayfa 4; sleep 4
for u in 0 1 2 3 4; do ac --ei uiTema $u --ei sayfa 0; sleep 2; cek g${u}_ana; kay 700; cek g${u}_ana_alt; for s in 3 4 10; do ac --ei sayfa $s; sleep 1; cek g${u}_s$s; done; done
# Öteki sayfalar yeni yazı tipleri ve menülerle
for us in "0 7" "1 9" "1 8" "2 1" "2 6" "4 2" "4 9"; do set -- $us; ac --ei uiTema $1 --ei sayfa $2; sleep 2; cek gs$1_$2; done
# Kilit ekranı: her temanın kendi kartı
ac --ez kilitResmi true --ez xiaomiDuzen true --ez saatServisi true --ei telSaat 0 --ei secGorsel 5 --ei sayfa 1; ara "Şimdi uygula" 12; adb shell input keyevent 4; sleep 4
for u in 0 1 2 3 4; do ac --ei uiTema $u --ei secGorsel $((5 + u * 3)) --ei sayfa 1; ara "Şimdi uygula" 12; adb shell input keyevent 4; sleep 3; kapa; yak; sleep 4; cek gk$u; adb shell wm dismiss-keyguard; sleep 2; done
# Dokunuşlar
ac --ei uiTema 0 --ei sayfa 0; ara "Kıble.*" 3; cek d0_kible; ac --ei sayfa 0; ara "Kur'an" 4; cek d0_kuran
ac --ei uiTema 4 --ei sayfa 0; adb shell input swipe 900 900 300 920 250; sleep 2; cek d4_yarin; ara "‹  Önceki" 2; ara "‹  Önceki" 2; cek d4_dun; ara "Bugün" 2; cek d4_bugun
ac --ei uiTema 3 --ei sayfa 0; ara "Düzenle" 2; cek d3_duzenle; ara "Kıble: boyunu değiştir" 2; ara "Kıble: sona al" 2; ara "Vakitler: kaldır" 2; cek d3_duzenle2; kay 900; ara "\+ Widget" 2; cek d3_duzenle3; adb shell input swipe 600 700 600 2400 300; sleep 1; ara "Bitti" 2; cek d3_bitti; ac --ei sayfa 0; cek d3_kalici; ara "Düzenle" 2; ara "İlk düzene dön" 2; adb shell input swipe 600 700 600 2400 300; sleep 1; ara "Bitti" 2; cek d3_ilk
# Tema dokunarak seçilir (uiTema açılış bilgisinde olmamalı: ekran yeniden kurulunca eskisine döndürür)
ac --ei uiTema 5 --ei sayfa 0; ac --ei sayfa 3; cek t_ayar; dok "Açık Cam" 5; cek t_secildi; ayar uiTema; ayar vkStil; ac --ei sayfa 3; adb shell input swipe 1000 620 300 620 400; sleep 2; dok "Sedef Bahçesi" 5; cek t_geri; ayar uiTema; ayar vkStil
# Gün içindeki haller: i. vakitten az önce (0 gece, 1 sabah, 2 kuşluk, 5 akşam) ve yatsıdan sonra
for z in "0 1500" "1 1500" "3 300" "4 900" "5 1200" "5 -1800"; do set -- $z; saatAl $1 $2 >/dev/null; for u in 0 1 2; do ac --ei uiTema $u --ei sayfa 0; sleep 1; cek v$1$2_$u; done; done
saatAl 3 65; ac --ei uiTema 2 --ei sayfa 0; cek v_once; sleep 65; cek v_gecti; saatAl 5 -1800 >/dev/null; for u in 3 4; do ac --ei uiTema $u --ei sayfa 0; cek vy_$u; done; for u in 0 1 2 4; do ac --ei uiTema $u --ei sayfa 10; cek vk_$u; done
# Küçük ekran
adb shell wm size 720x1600; adb shell wm density 320; sleep 4; for u in 0 1 2 3 4; do ac --ei uiTema $u --ei sayfa 0; sleep 2; cek gx$u; done; ac --ei uiTema 4 --ei sayfa 10; cek gx4_10
adb shell wm size 1220x2712; adb shell wm density 480; sleep 3; ac --ei uiTema 5 --ei sayfa 0; cek t5; ayar vkStil
cokme tema5; adb logcat -d | grep -A20 "FATAL EXCEPTION" | head -60
