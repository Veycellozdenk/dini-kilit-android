#!/bin/bash
# Kaza namazı: ana sayfa düğmesi (bütün temalar), işaretleme, kaza etme, toplu borç, ekran kilidiyle açma.
. .github/ortak.sh
K=$PR/kaza.xml
adb shell wm size 1220x2712; adb shell wm density 480; sleep 3
kz(){ adb shell cat $K 2>/dev/null | tr -d '\r' | grep -oE "name=\"$1\"[^/]*" | tail -1; }
bek(){ local v; v=$(kz "$1"); case "$v" in *"$2"*) echo "TAMAM $3";; *) echo "HATA $3: beklenen $2, bulunan $v";; esac; }
yaz(){ adb shell am force-stop $P; printf '%s' "$1" > /tmp/kaza.xml; adb push /tmp/kaza.xml /data/local/tmp/kaza.xml >/dev/null; adb shell "cp /data/local/tmp/kaza.xml $K; chown \$(stat -c %u:%g $PR/kilit.xml) $K; chmod 660 $K; restorecon $K"; }
# Bölüm kilidi: PIN yazılır (yalnız emülatörün deneme PIN'i)
pin(){ var "Use PIN" && dok "Use PIN" 2; adb shell input text 1357; sleep 1; adb shell input keyevent 66; sleep "${1:-3}"; }
B=$(adb shell date +%Y%m%d | tr -d '\r'); D=$(date -d "$B -1 day" +%Y%m%d); O=$(date -d "$B -3 day" +%Y%m%d)
adb logcat -c; adb shell locksettings clear --old 1357 >/dev/null 2>&1
yaz "<?xml version='1.0' encoding='utf-8' standalone='yes' ?><map><string name=\"g$D\">2,1,2,1,1,1</string><string name=\"g$O\">1,1,1,1,1,1</string><int name=\"eski0\" value=\"3\" /></map>"
for u in ${TEMALAR:-5 6 7 8 9 10 0 1 2 3}; do ac --ei uiTema $u --ei sayfa 0; cek kz_ana$u; done
ac --ei uiTema 5 --ei sayfa 0; adb shell input tap 1055 1390; sleep 4; cek kz_takvim; var "Kaza Namazı Takvimi" && echo "TAMAM düğme takvimi açtı" || echo "HATA düğme takvimi açmadı"
dok "$(date -d "$D" +%-d) .*, 2 kaza borcu" 3; ara "Kaza ettim" 3; cek kz_kaza; bek "g$D" ">$B,1,2" "sabah kaza edildi"
ara "Hepsini kıldım" 1 >/dev/null; adb shell input keyevent 4; sleep 2; cek kz_geri
ac --ei uiTema 5 --ei sayfa 18; cek kz_eski; dok "Süreye göre hesapla" 3; adb shell input text 2; sleep 1; cek kz_hesap; dok "Tamam" 3; bek eski0 '"733"' "iki yıl eklendi"; cek kz_eski2
adb shell input keyevent 4; sleep 3; cek kz_eskiden_takvim
# Kilit: ekran kilidi yokken açılamaz, varken PIN ister
ac --ei uiTema 5 --ei sayfa 3; ara "Kaza namazı takvimi" 0 >/dev/null; ac --ei uiTema 5 --ei sayfa 3; for _ in 1 2 3; do merkez "Kaza bölümüne kilit.*" | grep -q . && break; kay 1200; done; cek kz_ayar
b=$(merkez "Kaza bölümüne kilit.*"); adb shell input tap 1050 ${b#* }; sleep 3; var "Telefonda ekran kilidi yok" && echo "TAMAM ekran kilidi uyarısı" || echo "HATA uyarı yok"; dok "Sonra" 2
adb shell locksettings set-pin 1357; sleep 2; b=$(merkez "Kaza bölümüne kilit.*"); adb shell input tap 1050 ${b#* }; sleep 3; bek kilit '"true"' "kilit açıldı"; cek kz_ayar_kilitli
ac --ei uiTema 5 --ei sayfa 0; cek kz_ana_kilitli; adb shell input tap 1055 1390; sleep 5; cek kz_pin; var "kaza namazı borcu" && echo "HATA kayıtlar kilitsiz göründü" || echo "TAMAM kayıtlar gizli"
adb shell input keyevent 4; sleep 3; var "Bu bölüm kilitli" || { adb shell input keyevent 4; sleep 3; } # ilk geri yalnız klavyeyi kapatabilir
var "Bu bölüm kilitli" && echo "TAMAM vazgeçince kilitli" || echo "HATA kilitli sayfa yok"; cek kz_kilitli
dok "Kilidi aç" 4; pin 5; var "kaza namazı borcu" && echo "TAMAM PIN ile açıldı" || echo "HATA PIN ile açılmadı"; cek kz_acildi
adb shell input keyevent 3; sleep 3; adb shell am start -n $A >/dev/null; sleep 5; var "kaza namazı borcu" && echo "HATA dönüşte kilitlenmedi" || echo "TAMAM dönüşte yeniden kilitli"; cek kz_donus
pin 5; var "kaza namazı borcu" && echo "TAMAM dönüşte PIN" || echo "HATA dönüşte PIN"
yaz "<?xml version='1.0' encoding='utf-8' standalone='yes' ?><map><boolean name=\"sayiGoster\" value=\"true\" /><int name=\"eski0\" value=\"42\" /></map>"; ac --ei uiTema 5 --ei sayfa 0; cek kz_ana_sayili; ac --ei uiTema 10 --ei sayfa 0; kay 900; cek kz_ana10_alt
adb shell am force-stop $P; adb shell locksettings clear --old 1357; yaz "<?xml version='1.0' encoding='utf-8' standalone='yes' ?><map />"
cokme kaza; adb logcat -d | grep -A12 "FATAL EXCEPTION" | head -40
