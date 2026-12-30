# Otomatik konum, uygulama açılmadan: yarım saatlik arka plan işi ve ekran açılışı
eval "$(sed -n '2,14p' .github/konum.sh)"
ileri(){ adb shell cmd alarm set-time $(( ($(adb shell date +%s | tr -d '\r') + $1) * 1000 )); sleep 2; adb shell date; }
adb shell cmd location set-location-enabled true; adb shell pm grant $P $K; adb shell pm grant $P $B; adb shell settings put global auto_time 0
adb shell cmd appops set $P SYSTEM_ALERT_WINDOW allow; adb shell cmd deviceidle whitelist +$P >/dev/null
ac --ei sayfa 4; sleep 4; sil; sagla fused network gps
ac --ei sayfa 4; ver fused 40.7900,29.4400 10 & bekle otoYer '40' 60; hal BASLANGIC; wait
echo "== A süreç ölü, 40 dakika sonra arka plan işi (WorkManager süresi gelmeden çalıştırmaz)"
adb shell input keyevent 3; oldur; echo "servis=$(servis)"; ileri 2400
for n in $(adb shell dumpsys jobscheduler | tr -d '\r' | grep -oE "JOB #u0a[0-9]+/[0-9]+: [0-9a-f]+ $P" | grep -oE '/[0-9]+' | tr -d / ); do adb shell cmd jobscheduler run -f $P $n; done &
ver fused 39.9180,32.8620 20 & bekle yerAd 'Çankaya, Ankara' 60; hal A; wait
echo "== B kilit servisi açık, uygulama açılmadan ekran açılışı"
adb shell locksettings set-disabled false; ac --ez kilitResmi true --ez saatServisi true --ez xiaomiDuzen true --ez uygula true; sleep 12; echo "servis=$(servis)"
adb shell input keyevent 3; kapa; ileri 1200; ver fused 38.4690,27.2210 20 & sleep 1; yak; bekle yerAd 'Bornova, İzmir' 60; hal B; cek k9_kilit_bornova; wait
adb logcat -d | grep -E ' Konum|WM-Worker|KonumIsi' | tail -30; cokme konum2
