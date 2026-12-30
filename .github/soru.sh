#!/bin/bash
# Simge kısayolları, vakit bildirimi ve "Namazı kıldınız mı?" sorusu: zamanında gelme, düğmeler, tam ekran, yeniden sorma, son soru.
. .github/ortak.sh
adb root >/dev/null 2>&1; sleep 3; adb shell wm size 1220x2712; adb shell wm density 480; adb shell settings put global hide_error_dialogs 1; adb shell settings put secure immersive_mode_confirmations confirmed; adb shell settings put system screen_off_timeout 600000
adb shell cmd alarm set-timezone Europe/Istanbul 2>/dev/null; adb shell settings put global auto_time 0; adb shell pm grant $P android.permission.POST_NOTIFICATIONS 2>/dev/null; adb shell cmd deviceidle whitelist +$P >/dev/null; adb logcat -c
SORUK=""; S=$PR/soru.xml; K=$PR/kaza.xml
yazx(){ adb shell am force-stop $P; printf '%s' "<?xml version='1.0' encoding='utf-8' standalone='yes' ?><map>$2</map>" > /tmp/x.xml; adb push /tmp/x.xml /data/local/tmp/x.xml >/dev/null; adb shell "cp /data/local/tmp/x.xml $1; chown \$(stat -c %u:%g $PR/kilit.xml) $1; chmod 660 $1; restorecon $1" 2>/dev/null; }
gun(){ local t; t=$(adb shell date +%Y%m%d | tr -d '\r'); adb shell cat $K 2>/dev/null | tr -d '\r' | grep -oE "g$t\">[0-9,]+" | cut -d'>' -f2; }
bek(){ [ "$2" = "$3" ] && echo "TAMAM $1 ($2)" || echo "HATA $1: beklenen $3, olan $2"; }
bil(){ adb shell dumpsys notification --noredact | tr -d '\r' | grep -A60 "pkg=$P" | grep -oE "android.title=(String )?\([^)]*\)" | sort -u | tr '\n' ' '; }
icer(){ case "$(bil)" in *"$2"*) echo "TAMAM $1";; *) echo "HATA $1: '$2' yok; olan: $(bil)";; esac; }
ustte(){ adb shell dumpsys activity activities | grep -m1 -E "ResumedActivity" | grep -c SoruEkrani; }
perde(){ adb shell cmd statusbar expand-notifications; sleep 3; }
ev(){ adb shell cmd statusbar collapse; adb shell input keyevent 3; sleep 2; }
adb shell cmd alarm set-time "$(TZ=Europe/Istanbul date -d 11:00 +%s)000"; sleep 3 # gece koşarsa eski sorular birikmesin
yazx $K ""; yazx $S ""
ac --ei uiTema 5 --ei sayfa 0
# 1. Kısayollar
adb shell dumpsys shortcut | tr -d '\r' | grep -A400 "Package: $P" | grep -oE "id=(kaza|aylik|kible|zikir)[,}]" | sort -u | tr '\n' ' '; echo
for i in "17 Kaza Namazı Takvimi" "13 .*Aylık.*|.*[Tt]akvim.*" "7 .*Kıble.*" "8 .*Zikir.*"; do ac --ei sayfa ${i%% *}; var "${i#* }" && echo "TAMAM kısayol sayfası ${i%% *}" || echo "HATA kısayol sayfası ${i%% *}"; done
ev; adb shell input swipe 610 2200 610 600 300; sleep 3; for _ in 1 2 3; do b=$(merkez "Huzur Vakti"); [ -n "$b" ] && break; adb shell input swipe 610 2000 610 900 400; sleep 2; done
[ -n "$b" ] && { adb shell input swipe $b $b 1500; sleep 2; cek so_kisayol; var "Kıble" && echo "TAMAM simge menüsü" || echo "HATA simge menüsünde Kıble yok"; } || echo "HATA simge bulunamadı"; ev
# 2. Ayarlar
ac --ei sayfa 3; for _ in 1 2 3 4 5 6; do [ -n "$(merkez "Vakit bildirimi ve namaz sorusu")" ] && break; kay 1200; done; cek so_ayar; ara "Vakit bildirimi ve namaz sorusu" 3; cek so_kapali
b=$(merkez "Vakit girince bildirim gönder"); adb shell input tap 1050 ${b#* }; sleep 2; sleep 1; cek so_acik; kay 900; cek so_acik2; kay 900; cek so_acik3
adb shell cat $S | tr -d '\r' | grep -E 'boolean|"an"'
ac --ei sayfa 3; for _ in 1 2 3 4 5 6 7 8; do [ -n "$(merkez "Basılı tutunca açılan kısayollar")" ] && break; kay 1200; done; ara "Basılı tutunca açılan kısayollar" 2; cek so_kisayol_sec
# 3. Vakit bildirimi, ekran açık, uygulama kapalı
ev; adb shell am kill $P; saatAl 2 20; sleep 18; cek so_vakit; sleep 8; icer "öğle vakti bildirimi" "Öğle vakti girdi"
# 4. Soru, ekran açık: üstten bildirim ve Kıldım
saatAl 2 -1782; sleep 17; cek so_soru; sleep 6; icer "öğle sorusu" "Öğle namazını kıldınız mı?"; perde; cek so_soru_perde; dok "Kıldım" 3; bek "Kıldım takvime işlendi" "$(gun)" "0,1,0,0,0,0"; ev
# 5. Ekran kapalı: tam ekran, Henüz kılmadım, 30 dk sonra yeniden
adb shell am kill $P; kapa; saatAl 3 -1782; sleep 26; bek "tam ekran açıldı" "$(ustte)" 1; cek so_tam; dok "Henüz kılmadım" 3; adb shell cat $S | tr -d '\r' | grep ert; bek "Henüz deyince kayıt yok" "$(gun)" "0,1,0,0,0,0"
saatAl 3 -3560; sleep 60; icer "30 dk sonra yeniden sordu" "İkindi namazını kıldınız mı?"; yak; adb shell wm dismiss-keyguard; sleep 2
# 6. Vakit çıkınca son soru: Kılmadım
adb shell am force-stop com.android.launcher3; ev; saatAl 4 15; sleep 26; perde; cek so_son; dok "Kılmadım" 3; bek "Kılmadım borç yazdı" "$(gun)" "0,1,2,0,0,0"; icer "akşam vakti bildirimi" "Akşam vakti girdi"; ev
# 7. Yatsı ve vitir, tam ekran
uy(){ echo "ekran $1: $(adb shell dumpsys power | tr -d "\r" | grep -E "mWakefulness=|mLastWake|mLastSleep|mLastGlobalWake" | tr -s " \n" " ")"; adb logcat -d | grep -E "Waking up|Going to sleep|Powering" | tail -4; }
kapa; uy kapaninca; bek "bildirimden sonra ekran kapalı kaldı" "$(adb shell dumpsys power | grep -c "mWakefulness=Awake")" 0; saatAl 5 -1782; uy "saat degisince"; sleep 26; uy "soru gelince"; bek "yatsı tam ekran" "$(ustte)" 1; cek so_yatsi; [ "$(ustte)" = 1 ] || perde; dok "Vitirle kıldım" 3; bek "yatsı ve vitir" "$(gun)" "0,1,2,0,1,1"; bek "sayfa kapandı" "$(ustte)" 0; yak; adb shell wm dismiss-keyguard; sleep 2
# 8. Bölüm kilitliyse tam ekran açılmaz
yazx $K '<boolean name="kilit" value="true" />'; ac --ei sayfa 0 --ei soruDene 1 --ei sn 12; ev; kapa; sleep 14; bek "kilitliyken tam ekran yok" "$(ustte)" 0; yak; sleep 2; cek so_gizli; icer "kilitliyken bildirim var" "Yatsı namazını kıldınız mı?"
# 9. Kapatınca alarm kalmaz
yazx $S '<boolean name="sor" value="false" />'; yazx $K ""; ac --ei sayfa 0; bek "kapalıyken alarm yok" "$(adb shell dumpsys alarm | grep -E "^ +(RTC|ELAPSED).*" -A3 | grep -c SORU_CAL)" 0
cokme soru; adb logcat -d | grep -A12 "FATAL EXCEPTION" | head -40
