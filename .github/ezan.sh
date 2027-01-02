#!/bin/bash
# Vakit ve ezan sayfası şifreli kilit ekranının üstünde: kendiliğinden açılma, önceki namaz sorusu, kaza kaydı, hareketli kilit ekranıyla birlikte. Kullanım: ezan.sh <apk> <ek>
. .github/ortak.sh
E=$2; SORUK=""; S=$PR/soru.xml; K=$PR/kaza.xml
bek(){ [ "$2" = "$3" ] && echo "TAMAM $1 ($2)" || echo "HATA $1: beklenen $3, olan $2"; }
gun(){ local t; t=$(adb shell date +%Y%m%d | tr -d '\r'); adb shell cat $K 2>/dev/null | tr -d '\r' | grep -oE "g$t\">[0-9,]+" | cut -d'>' -f2; }
ust(){ adb shell dumpsys activity activities | grep -m1 -E "topResumedActivity|ResumedActivity" | grep -oE "(SoruEkrani|EzanEkrani|KilitEkrani|MainActivity)" | head -1; }
kilit(){ adb shell dumpsys trust | grep -m1 -oE "deviceLocked=[0-9]" | cut -d= -f2; }
bekle(){ for _ in $(seq "$2"); do [ "$(ust)" = "$1" ] && break; sleep 1; done; }
kilitle(){ adb shell input keyevent 3; sleep 1; kapa; sleep 6; }
adb shell settings put global auto_time 1; sleep 3; adb uninstall $P >/dev/null 2>&1; adb install $1 | tail -1
adb shell wm size 1220x2712; adb shell wm density 480; adb shell settings put system screen_off_timeout 1800000
adb shell pm grant $P android.permission.POST_NOTIFICATIONS; adb shell cmd deviceidle whitelist +$P >/dev/null; adb shell appops set $P SYSTEM_ALERT_WINDOW allow; adb logcat -c
ac --ei sayfa 4; sleep 14; adb shell settings put global auto_time 0; adb shell locksettings set-pin 1234 >/dev/null
# 1. Ekran kapalı ve şifreli: ikindi girince öğle sorulur, Kılmadım borç yazar
kilitle; saatAl 3 12; bekle SoruEkrani 25; sleep 3; bek "ekran kapalıyken sayfa kilidin üstünde" "$(ust)/$(kilit)" SoruEkrani/1; cek ${E}1_ikindi
var "Öğle namazını kıldınız mı\?" && echo "TAMAM öğle soruluyor" || echo "HATA öğle sorulmuyor"
dok "Kılmadım" 0; sleep 1; cek ${E}1b_cevap; sleep 3; bek "Kılmadım kazaya yazdı" "$(gun)" "0,2,0,0,0,0"; bek "cevaptan sonra sayfa kapandı" "$(ust | grep -c SoruEkrani)" 0
# 2. Ekran yanık ama kilitli: akşam girince ikindi sorulur, Kıldım
kilitle; yak; sleep 2; saatAl 4 12; bekle SoruEkrani 25; sleep 3; bek "yanık kilit ekranında sayfa" "$(ust)/$(kilit)" SoruEkrani/1; cek ${E}2_aksam
dok "Kıldım" 4; bek "Kıldım işaretlendi" "$(gun)" "0,2,1,0,0,0"
# 3. Sesli yatsı ezanı: Durdur sesi keser, soru kalır. Saat ileri alınınca akşamın vakit içi sorusu da açılır ve cevapsız kalır; ezan sayfası onun önüne geçmeli
adb shell input keyevent 82; sleep 1; adb shell input text 1234; adb shell input keyevent 66; sleep 2; ac --ei sayfa 14 --es alarmAc e5; kilitle; saatAl 5 12; bekle EzanEkrani 25; sleep 4; bek "ezan sayfası kilidin üstünde" "$(ust)/$(kilit)" EzanEkrani/1; cek ${E}3_yatsi
adb logcat -d | grep -E "START u0.*(SoruEkrani|EzanEkrani)" | tail -4 | cut -c1-170
dok "Durdur" 3; bek "Durdur sonrası soru duruyor" "$(ust)" EzanEkrani; cek ${E}3b_durdur; dok "Kıldım" 4; bek "akşam kılındı" "$(gun)" "0,2,1,1,0,0"; bek "ezan sayfası kapandı" "$(ust | grep -c EzanEkrani)" 0
# 4. Hareketli kilit ekranı açıkken sayfanın üstü örtülmemeli
adb shell input keyevent 82; sleep 1; adb shell input text 1234; adb shell input keyevent 66; sleep 2; adb shell am start -S -f 0x10008000 -n $A --ez kilitResmi true --ez xiaomiDuzen true --ez saatServisi true --ez kilitOrtu true --ei soruDene 0 --ei sn 25 >/dev/null; sleep 10; kilitle; sleep 22
bek "hareketli kilit açıkken sayfa üstte" "$(ust)/$(kilit)" SoruEkrani/1; cek ${E}4_hareketli; adb logcat -d | grep -E "START u0.*(SoruEkrani|KilitEkrani)" | tail -6 | cut -c1-170
# 5. Tam ekran izni yokken uygulama açılışında uyarır
adb shell input keyevent 82; sleep 1; adb shell input text 1234; adb shell input keyevent 66; sleep 2; adb shell appops set $P USE_FULL_SCREEN_INTENT deny; adb shell am force-stop $P; adb shell am start -a android.intent.action.MAIN -n $A >/dev/null; sleep 7; cek ${E}5_izin
adb shell locksettings clear --old 1234 >/dev/null; cokme ezan; adb logcat -d | grep -A14 "FATAL EXCEPTION" | head -40
