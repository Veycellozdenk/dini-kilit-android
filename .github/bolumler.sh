#!/bin/bash
# Uygulamanın bütün bölümleri: aç, düğmelere dokun, sonucu görüntüle.
[ -f .github/kisa ] && { echo "kisa tur: atlandi"; exit 0; }
. .github/ortak.sh
adb shell wm size 1220x2712; adb shell wm density 480; sleep 4
# İlk açılış soruları
adb shell pm revoke $P android.permission.ACCESS_BACKGROUND_LOCATION; adb shell pm revoke $P android.permission.ACCESS_COARSE_LOCATION
adb shell am force-stop $P; adb shell "sed -i '/otoKonum/d' $PR/vakit.xml; sed -i '/izinSoruldu/d' $PR/kilit.xml"
adb shell am start -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n $A >/dev/null; sleep 8; cek b01_ilk_soru
ara "Aç" 3; cek b02_konum_izni; ara "While using the app" 4; cek b03_her_zaman; ara "Devam" 4; cek b04_izin_ekrani; ara "Allow all the time" 2; adb shell input keyevent 4; sleep 3; cek b05_pil; ara "Allow" 3; cek b06_ana
adb shell dumpsys package $P | grep -E "ACCESS_(COARSE|BACKGROUND)_LOCATION: granted" ; adb shell dumpsys deviceidle whitelist | grep $P
# Ana
for u in 6 7 8 9 10 0; do ac --ei uiTema $u --ei sayfa 0; sleep 2; cek b0_tema$u; done
ac --ei uiTema 5 --ei sayfa 0; cek b10_ana; kay 700; cek b11_ana_2; kay 700; cek b12_ana_3
ac --ei sayfa 1; ara "Sonraki" 5; cek b13_sonraki; ara ".*Yerleşim" 3; cek b14_yerlesim; adb shell input keyevent 4; sleep 1
ara "Vakit kartının rengi ve görünümü" 4; cek b15_kart; ara ".*Tablo" 3; ayar vkStil; ara ".*Gökyüzü" 2; cek b16_kart_tablo; adb shell input swipe 600 900 600 2300 200; sleep 1; ara ".*Klasik" 2; ayar vkStil; adb shell input keyevent 4; sleep 2; cek b17_geri
ac --ei sayfa 0; ara "Metin ekle" 3; cek b18_metin; ara "Metin .ayet meali, hadis, dua." 1; adb shell input text Deneme; adb shell input keyevent 4; sleep 1; dok "Ekle" 3; cek b19_metin_eklendi
ac --ei sayfa 0; ara "Görsel ekle" 5; cek b20_gorsel_ekle; adb shell input keyevent 4; sleep 2; ac --ei sayfa 0; ara "Karıştır" 6; cek b21_karistir
# Düzenleyici
ac --ei sayfa 0 --ei secGorsel 5 --ez duzenle true; sleep 3; cek b22_duzenleyici; adb shell input swipe 610 1000 610 1300 900; sleep 2; cek b23_duzenleyici_tasindi; dok "Kaydet" 3; cek b24_duzen_kaydedildi
ac --ei secGorsel 5 --es serbest x --es serbestSoz x --ei sayfa 0
# Görseller
ac --ei sayfa 1; sleep 4; cek b30_gorseller; ara ".*Hiçbirini seçme" 4; cek b31_hicbiri; ara ".*Hepsini seç" 4; ara ".*Çoklu seç.*" 3; kay 900; sleep 3; adb shell input tap 300 1500; adb shell input tap 900 1500; sleep 2; cek b32_coklu; ac --ei sayfa 1; ara "Yalnızca hazır fotoğraflar" 4; cek b33_hazir; kay 700; kay 700
adb shell input swipe 300 1800 300 1800 900; sleep 2; cek b34_gorsel_uzun_bas; adb shell input keyevent 4
# Ayet/Hadis
ac --ei sayfa 2; cek b40_ayet; dok "Hadis" 4; cek b41_hadis; dok "Bunları kaldır" 3; cek b42_kaldir; dok "Bunları seç" 3; kay 700; adb shell input swipe 600 1500 600 1500 900; sleep 2; cek b43_soz_uzun_bas; adb shell input keyevent 4
# Kur'an
ac --ei sayfa 2; ara "Kur'ân-ı Kerîm .*" 5; [ "$(var 'Kur&#39;ân-ı Kerîm.*'; echo $?)" = 1 ] || true; ac --ei sayfa 5; cek b44_kuran; ara "Yâsîn" 5; cek b45_sure; dok "Sonraki ›" 5; cek b46_sonraki_sure; dok "‹ Önceki" 5; ara ".*Kilit ekranına koy" 3; cek b47_ayet_pencere; dok "Listeye ekle" 2; cek b48_listeye
# Vakitler
ac --ei sayfa 4; cek b50_vakitler; kay 700; cek b51_vakitler_2; ac --ei sayfa 4; ara ".*Güncelle" 6; cek b52_guncelle
ara ".*Konum: .*" 6; cek b53_iller; ara "Ankara" 5; [ -n "$(adb shell cat /sdcard/u.xml | grep -o 'text="Ankara"')" ] || echo "HATA Ankara yok"; cek b54_ilceler; ara "Ankara" 7; cek b55_ankara; yer; adb shell cat $PR/vakit.xml | grep otoKonum
# Kıble, Zikirmatik, Widget
ac --ei sayfa 7; cek b60_kible; kay 700; cek b61_kible_2
ac --ei sayfa 8; for _ in 1 2 3; do adb shell input tap 610 1250; sleep 0.5; done; sleep 1; cek b62_zikir; ara "Hedef: .*" 4; cek b63_hedef; ara "Sıfırla" 2; dok "Sıfırla" 2; cek b64_sifir
ac --ei sayfa 9; cek b65_widget; kay 700; cek b66_widget_2; ara "2x2" 2; ara "Ana ekrana ekle" 5; cek b67_widget_ekle; dok "Add to home screen" 3; adb shell input keyevent 3; sleep 4; cek b68_ana_ekran
# Ayarlar: her satır
ac --ei sayfa 3; cek b70_ayar; for i in 1 2 3 4 5; do kay 800; cek b7${i}_ayar; done
ac --ei sayfa 3; for s in "Sıklık" "Nereye uygulansın" "Saat stili" "Saat/takvim boyutu" "Telefon saatinin yeri \(kilit ekranı\)" "Hareket miktarı"; do ara "$s" 2; n=$((n+1)); cek b8${n}_secim; adb shell input keyevent 4; sleep 1; done
ac --ei sayfa 3; ara "Otomatik başlatmaya izin ver \(Xiaomi\)" 3; cek b87_oto; ac --ei sayfa 3; ara "Pil kısıtlamasını kaldır \(donmayı önler\)" 2; cek b88_pil; ac --ei sayfa 3; ara "Ekran koruyucu \(şarjdayken\)" 4; cek b89_dream_ayar
# Anahtarlar: her birine iki kez dokunulur, eski hâline döner
ac --ei sayfa 3; for s in "Otomatik değiştir" "Kilit ekranında uygulama saati" "Hazır fotoğraflar tam ekran" "Yalnızca doğrulanmış sözler" "Kaynak satırını göster" "Parallax hareketi .*" "3B derinlik .*"; do for _ in 1 2; do b=$(merkez "$s"); [ -n "$b" ] || { kay 1200; kay 1200; b=$(merkez "$s"); }; [ -n "$b" ] && adb shell input tap 1030 "${b#* }"; sleep 1.5; done; echo "anahtar $s $b $(ayar aktif) $(ayar kilitSaati) $(ayar pAcik) $(ayar derinlik)"; done; cek b86b_anahtarlar
# Ekran koruyucu
adb shell settings put secure screensaver_enabled 1; adb shell settings put secure screensaver_components $P/com.bizozdenkiz.kilit.SaatDream; adb shell cmd dreams start-dreaming; sleep 8; cek b90_ekran_koruyucu; adb shell input keyevent 224; adb shell input tap 600 600; sleep 1; adb shell wm dismiss-keyguard
adb shell wm size reset; adb shell wm density reset; sleep 3
bash .github/tema5.sh > tema5.txt 2>&1
bash .github/tus.sh kisa > tus.txt 2>&1
bash .github/takvim.sh kisa > takvim.txt 2>&1
cokme bolumler; adb logcat -d | grep -A25 "FATAL EXCEPTION" | head -120
