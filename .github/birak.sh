#!/bin/bash
# "Kilit ekranını bırak": uygulamanın resmi kilitten kalkar, geri basılmaz, kullanıcının resimlerine dokunulmaz; silince resim kalmaz.
. .github/ortak.sh
adb root >/dev/null 2>&1; sleep 3; adb shell wm size 1220x2712; adb shell wm density 480; adb shell settings put global hide_error_dialogs 1; adb shell settings put system screen_off_timeout 600000
adb shell pm grant $P android.permission.POST_NOTIFICATIONS 2>/dev/null; adb shell cmd deviceidle whitelist +$P >/dev/null; adb logcat -c
W=/data/system/users/0
kr(){ adb shell "[ -f $W/wallpaper_lock_orig ] && md5sum $W/wallpaper_lock_orig || echo yok" | cut -c1-32 | tr -d '\r'; }
an(){ adb shell "[ -f $W/wallpaper_orig ] && md5sum $W/wallpaper_orig || echo yok" | cut -c1-32 | tr -d '\r'; }
bek(){ [ "$2" = "$3" ] && echo "TAMAM $1 ($2)" || echo "HATA $1: beklenen $3, olan $2"; }
far(){ [ "$2" != "$3" ] && echo "TAMAM $1 ($2)" || echo "HATA $1: degismedi $2"; }
kilitle(){ kapa; sleep 3; yak; sleep 4; }
koy(){ ac --ez kilitResmi true --ez xiaomiDuzen true --ez saatServisi true --ez degistir true; sleep 12; }
birak(){ ac --ei sayfa 3; for _ in 1 2 3 4 5 6 7 8; do [ -n "$(merkez "Kilit ekranını bırak")" ] && break; kay 1200; done; ara "Kilit ekranını bırak" 2; cek $1_sor; dok "Bırak" 6; cek $1_oldu; }
# 1. Kullanıcının ana ekran resmi + uygulamanın kilit resmi
ac --ez statikDuvar true --ez kilitResmi true; sleep 5; A0=$(an); koy; K1=$(kr); far "kilide resim kondu" "$K1" yok; bek "ana resim kullanıcının" "$(an)" "$A0"; kilitle; cek br_once; adb shell wm dismiss-keyguard; sleep 1
echo "servis once $(servis)"; birak br; bek "kilit resmi kalktı" "$(kr)" yok; bek "ana resme dokunulmadı" "$(an)" "$A0"; bek "servis durdu" "$(servis)" 0
kilitle; sleep 62; bek "ekran açılıp kapanınca geri gelmedi" "$(kr)" yok; cek br_sonra; adb shell wm dismiss-keyguard; sleep 1
ac --ei sayfa 0; sleep 6; bek "uygulama açılınca geri gelmedi" "$(kr)" yok; cek br_ana
# 2. Yeniden uygulama
koy; far "yeniden uygulanabildi" "$(kr)" yok
# 3. Başkasının koyduğu kilit resmi silinmez
ac --ez yabanciKilit true --ei sayfa 0; sleep 6; Y=$(kr); birak br_yabanci; bek "başkasının resmi duruyor" "$(kr)" "$Y"
# 4. İki ekranda da uygulamanın resmi
adb shell am start -S -n $A --ez uygula true --ez kilitResmi true >/dev/null; sleep 15; A1=$(an); far "ana ekrana kondu" "$A1" "$A0"; birak br_iki; far "ana ekrandan kalktı" "$(an)" "$A1"; echo "kilit: br_iki_kilit.png (Android eski dosyayı kullanmadan bırakabilir)"; kilitle; cek br_iki_kilit; adb shell wm dismiss-keyguard; adb shell input keyevent 3; sleep 3; cek br_iki_ana
# 5. Bıraktıktan sonra silme
adb uninstall $P; sleep 4; kilitle; cek br_silindi
cokme birak; adb logcat -d | grep -A12 "FATAL EXCEPTION" | head -40
