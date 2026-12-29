# Ezan ve alarm testi: sayfalar, tam vaktinde çalma, kilit ekranı, durdurma, erteleme, kapalı uygulama, yeniden başlatma.
. .github/ortak.sh
adb root >/dev/null 2>&1; sleep 3; adb shell settings put global hide_error_dialogs 1; adb shell settings put secure immersive_mode_confirmations confirmed; adb shell settings put system screen_off_timeout 600000
adb shell cmd alarm set-timezone Europe/Istanbul 2>/dev/null || adb shell setprop persist.sys.timezone Europe/Istanbul; adb shell settings put global auto_time 0
adb shell pm grant $P android.permission.POST_NOTIFICATIONS 2>/dev/null; adb shell cmd deviceidle whitelist +$P >/dev/null; adb logcat -c
B=${BEKLE:-6}
calan(){ adb shell dumpsys activity services $P | grep -c "ServiceRecord.*Calar"; }
oynat(){ adb shell dumpsys audio | tr -d '\r' | grep -E "AudioPlaybackConfiguration.*USAGE_ALARM" | grep -c "state:started"; }
bil(){ adb shell dumpsys notification --noredact | tr -d '\r' | grep -A60 "pkg=$P" | grep -oE "android.(title|text)=(String )?\([^)]*\)[^)]*\)?" | tr '\n' ' '; }
kon2(){ if [ "$2" = "$3" ]; then echo "TAMAM $1 ($2)"; else echo "HATA $1: beklenen $3, olan $2"; fi; }
hal(){ echo "$1 | $(adb shell date +%T | tr -d '\r') | servis=$(calan) ses=$(oynat) | $(bil)"; }
sayfa(){ ac --ei sayfa "$@"; sleep $B; }
sayfa 14 --ei uiTema 5; cek a01_alarmlar; for i in 2 3 4 5; do kay 700; kay 700; cek a0${i}_alarmlar; done
sayfa 15 --es alarmDuzen e0; cek a10_sabah; sayfa 15 --es alarmDuzen c3; cek a11_ikindi; dok "5 dakika artır" 3; cek a12_ikindi65; sayfa 16 --es alarmDuzen e2; cek a13_ses; kay 700; cek a14_ses2
# Tam vaktinde: öğle ezanı, ekran kapalı, uygulama kapalı
sayfa 14 --es alarmAc e2,c3; saatAl 2 25; adb shell am force-stop com.android.launcher3 2>/dev/null; adb shell input keyevent 3; sleep 2; adb shell am kill $P; kapa; adb shell dumpsys alarm | grep -m2 -A3 "ALARM_CAL" | cut -c1-160
sleep 32; hal "öğle"; kon2 "öğle ezanı çalıyor" "$(oynat)" 1; cek a20_kilitte_ezan
adb shell dumpsys activity activities | grep -m1 -E "ResumedActivity|mResumed" ; dok "5 dk ertele" 4; hal "ertelendi"; kon2 "ertelenince susar" "$(calan)" 0
adb shell dumpsys alarm | grep -A4 "Next alarm clock" | head -5
# Durdur: ekran açıkken ekrana düşen bildirim
yak; adb shell wm dismiss-keyguard; ac --ei sayfa 0 --es alarmDene c3 --ei sn 14; adb shell input keyevent 3; sleep 10; cek a21_ust_bildirim; hal "ikindi hatırlatması"; sleep 12; hal "bip bitti"; kon2 "bip sonrası servis kapanır" "$(calan)" 0
ac --ei sayfa 0 --es alarmDene e2 --ei sn 14; adb shell input keyevent 3; sleep 12; kon2 "ezan yeniden çalıyor" "$(oynat)" 1; cek a22_ezan_ekran_acik; adb shell cmd statusbar expand-notifications; sleep 3; cek a23_bildirim; dok "Durdur" 4; hal "durduruldu"; kon2 "Durdur susturur" "$(calan)" 0; adb shell cmd statusbar collapse
# Telefon yeniden başlayınca ve saat değişince alarm yeniden kurulur
adb shell am broadcast -a android.intent.action.BOOT_COMPLETED -p $P >/dev/null; sleep 4; kon2 "açılışta kurulu" "$(adb shell dumpsys alarm | grep -c ALARM_CAL | awk '{print ($1>0)}')" 1
saatAl 4 4000; sleep 3; adb shell cat $PR/alarm.xml | tr -d '\r' | grep -E '"(an|calan)"'
cokme alarm; adb logcat -d | grep -E "AndroidRuntime|ForegroundService.*(Exception|NotAllowed)" | head -20
