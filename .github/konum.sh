# Otomatik konum: telefonda ters gidebilecek durumlar. Tek başına koşar (.github/yalniz = konum.sh).
. .github/ortak.sh
K="android.permission.ACCESS_COARSE_LOCATION"; B="android.permission.ACCESS_BACKGROUND_LOCATION"
vk(){ adb shell cat $PR/vakit.xml | tr -d '\r' | grep -oE "name=\"$1\"(>[^<]*| value=\"[^\"]*\")" | tail -1; }
hal(){ echo "$1 | $(vk otoKonum) | $(vk yerAd) | $(vk ilceId) | $(vk otoHata) | $(vk otoDurum) | $(vk yerNot)"; }
# Kayıt $2 desenine uyana kadar en çok $3 sn bekler
bekle(){ for _ in $(seq $(( ${3:-60} / 3 ))); do vk "$1" | grep -qE "$2" && { echo "GECTI $1 ~ $2"; return; }; sleep 3; done; echo "HATA beklenen $1 ~ $2, olan: $(vk "$1")"; }
# Kayıt dosyasını düzenler (bilgisayarda: telefonun sed'i Türkçe metinde çöküyor). Süreç aynı komutta öldürülür ki eski kaydı geri yazamasın.
duz(){ adb shell cat $PR/$1.xml | tr -d '\r' | sed -E "$2" > /tmp/k.xml; grep -q '</map>' /tmp/k.xml || { echo "HATA kayit okunamadi: $1"; return; }
  adb push /tmp/k.xml /data/local/tmp/x.xml >/dev/null; adb shell "kill -9 \$(pidof $P) 2>/dev/null; cat /data/local/tmp/x.xml > $PR/$1.xml; rm -f $PR/$1.xml.bak"; }
oldur(){ adb shell "kill -9 \$(pidof $P)" 2>/dev/null; sleep 1; }
sagla(){ adb shell appops set com.android.shell android:mock_location allow; for s in fused network gps; do kon remove-test-provider $s; done; for s in "$@"; do kon add-test-provider $s; kon set-test-provider-enabled $s true; done; }
ver(){ for _ in $(seq ${3:-10}); do kon set-test-provider-location $1 --location "$2" --accuracy 20 >/dev/null; sleep 2; done; }
sil(){ adb shell am force-stop $P; duz vakit '/name="(oto[A-Za-z]*|yer[A-Za-z]*|ilceId|sehirAd)"/d'; }
adb shell settings put global hide_error_dialogs 1; adb shell pm grant $P android.permission.POST_NOTIFICATIONS 2>/dev/null
adb shell cmd appops set $P SYSTEM_ALERT_WINDOW allow; adb shell cmd deviceidle whitelist +$P >/dev/null
ac --ei sayfa 4; sleep 5; adb shell am force-stop $P; duz kilit '/izinSoruldu/d; s#</map>#<boolean name="izinSoruldu" value="true" /></map>#'
adb shell pm grant $P $K; adb shell pm grant $P $B 2>/dev/null
echo "== K1 izin var, düğmeye hiç dokunulmadı, telefonun konumu kapalı"
sil; adb shell cmd location set-location-enabled false; ac --ei sayfa 4; bekle otoHata kapali 30; hal K1; cek k1_konum_kapali
echo "== K2 konum açılınca uygulamaya dönmek yeter (Bornova: Diyanet listesinde ayrı yok)"
adb shell input keyevent 3; adb shell cmd location set-location-enabled true; sagla fused network gps
adb shell am start -n $A >/dev/null; ver fused 38.4690,27.2210 12 & bekle yerAd 'Bornova, İzmir' 60; bekle otoYer '38' 30; hal K2; wait; cek k2_bornova
echo "== K3 yalnız GPS cevap veriyor (ağ konumu kapalı)"
sil; sagla fused network gps; ac --ei sayfa 4; ver gps 40.0800,29.5100 12 & bekle yerAd 'İnegöl, Bursa' 60; hal K3; wait
echo "== K4 internet yok: yaklaşık ilçe, internet gelince doğrulanır"
sil; adb shell svc wifi disable; adb shell svc data disable; sleep 4; sagla fused network gps; ac --ei sayfa 4; ver fused 40.7900,29.4400 14 & bekle otoDurum 'Gebze.*yaklaşık|Darıca.*yaklaşık|Çayırova.*yaklaşık' 70; hal K4a; wait; cek k4_internetsiz
adb shell svc wifi enable; adb shell svc data enable; adb shell input keyevent 3; sleep 125; adb shell am start -n $A >/dev/null; ver fused 40.7900,29.4400 14 & bekle otoYer '40' 60; hal K4b; wait
echo "== K5 uygulama kapalı, kilit servisi yok: arka plan işi yeni ilçeyi bulur"
N=$(adb shell dumpsys jobscheduler | tr -d '\r' | grep -oE "JOB #u0a[0-9]+/[0-9]+: [0-9a-f]+ $P" | grep -oE '/[0-9]+' | tr -d / ); echo "isler: $N"
oldur; adb shell "am stopservice -n $P/com.bizozdenkiz.kilit.SaatServisi" | tail -1; oldur
duz vakit 's#name="otoSon" value="[0-9]+"#name="otoSon" value="0"#'
# WorkManager süresi gelmeyen işi zorla da çalıştırmaz: saat 40 dakika ileri alınır
adb shell settings put global auto_time 0; adb shell cmd alarm set-time $(( ($(adb shell date +%s | tr -d '\r') + 2400) * 1000 )); sleep 2
ver fused 39.9180,32.8620 20 & for n in $N; do adb shell cmd jobscheduler run -f $P $n; done; bekle yerAd 'Çankaya, Ankara' 60; hal K5; wait
echo "== K6 izin var ama düğme eski sürümden kapalı: bir kez sorulur"
adb shell am force-stop $P; duz vakit '/otoHatirlatildi/d; s#name="otoKonum" value="true"#name="otoKonum" value="false"#'
adb shell am start -a android.intent.action.MAIN -n $A >/dev/null; sleep 8; cek k6_soru; ver fused 38.4690,27.2210 14 & dok "Aç" 3; bekle yerAd 'Bornova, İzmir' 50; hal K6; wait
echo "== K7 Türkiye dışı: eski ilçe kalır"
adb shell input keyevent 3; adb shell am force-stop $P; duz vakit 's#name="otoSon" value="[0-9]+"#name="otoSon" value="0"#'
ac --ei sayfa 4; ver fused 52.5200,13.4050 12 & bekle otoHata disari 50; hal K7; wait
echo "== K8 elle seçim: iller internetsiz açılır"
ac --ei sayfa 4; ara "📍 Konum:.*" 4; cek k8_iller
adb logcat -d | grep ' Konum' | tail -30; adb logcat -d | grep -A12 'FATAL EXCEPTION' | head -40; cokme konum
