# Huzur Vakti: kaldığımız yer

Son güncelleme: 1 Ocak 2027. Dal: `vakit-ekrani`.
Deneme yeri: Android 16 emülatör. **Gerçek telefonda hiçbir şey denenmedi.**

## Yapılan

1. **Yeni vakit ekranı** (`VakitEkrani.kt`): vakit girince tam sayfa açılır. Arka plan, vaktin simgesi, ilçe, ezan saati, kutu içinde kaynaklı söz, altı vaktin şeridi.
   - Görseller uygulamanın kendi görselleri, sözler yalnız uygulamanın hazır listesinden.
   - Ezan alarmı ekranı da aynı tasarımda: "Durdur" ve "5 dk ertele".
   - Ayar: "Vakit girince vakit sayfasını göster" (açık gelir), "Güneşin doğuşu" (kapalı gelir, sessiz bildirim).
2. **Üstte duran bildirim**: nedeni kilit resmini yenileyen sürekli servis (`SaatServisi`). Android çalışan servise bildirim zorunlu tutar.
   - Servis artık kapalı gelir; eski kurulumda da güncellemede bir kez kapatılır.
   - Yerine ekran açılınca gelen dakikalık alarm kilit ve ana ekran resmini yeniler.
   - **Tam kaldırılamadığı durum:** "Kilit ekranında da parallax" açıksa servis gerekir, bildirim görünür. Ayarlarda "Sürekli duran bildirimi gizle" satırı çıkar; gizlemeyi kullanıcı yapar.
   - Vakit ve namaz bildirimleri artık kendiliğinden silinir.
3. **Servis çökmesi**: servis başlarken hemen kapatılınca uygulama çöküyordu, düzeltildi.
4. **Konum (K5, Gebze / Çankaya)**: uygulama hatası değil, test hatası. Android süresi gelmeyen arka plan işini zorla da çalıştırmıyor. Süre dolunca Çankaya ve Bornova doğru bulundu. `konum.sh` düzeltildi.
5. **`tus` 3 hata**: test hatası; liste sona kadar kaydırılmıyordu. Sayfa 2 ve 5 sonuna inince yazılar tuşların üstünde kalıyor. `tus.sh` düzeltildi.
6. **`bolumler`**: "Ekran koruyucu (şarjdayken)" satırı ve pil izni penceresindeki "Allow" yerinde ve çalışıyor. Test daha çok kaydıracak biçimde düzeltildi (`ortak.sh`).
7. **Ezan kontrolü** (`EzanKontrol.kt`, sayfa 20; "Ezan ve alarmlar" sayfasından açılır): ezanı engelleyebilecek ayarları denetler ve düzeltir, 10 sn / 1 dk sonra deneme çalar, son çalışları (zamanında, geç, sessiz, çalmadı) kaydeder.

8. **Kilit ekranında vakit sayfası** (2 Ocak 2027, dal `ezan-kilit-soru`): kullanıcı sayfanın ancak kilit açılınca geldiğini bildirdi. Bulunan nedenler:
   - Ekran yanık ama kilitliyken tam ekran hiç istenmiyordu; artık isteniyor.
   - Hareketli kilit ekranı açıksa, ekran yanınca vakit sayfasının üstünü örtüyordu; sayfa açıkken artık açılmaz.
   - Xiaomi'de "Kilit ekranında görüntüle" izni kapalıysa sayfa kilidin arkasında kalır. Uygulama bunu kendisi açamaz; açılışta günde en çok bir kez izni ister.
9. **Önceki namaz sorusu**: vakit ve ezan sayfasında vakti en son çıkan namaz sorulur. "Kıldım" takvime, "Kılmadım" kazaya yazar. Kaza bölümü kilitliyse sorulmaz.
   - Soru sayfaları da artık aynı tasarımda (yer, söz, vakit şeridi). Deneme: `.github/ezan.sh`, iş akışı `ezan.yml`.

## Emülatörde denenen

- Ezan kontrolü: ekran açık ve kapalıyken deneme, Durdur, İptal; pil, bildirim, tam ekran izni, alarm sesi, sessiz kip, tam sessizlik, susturma, arka plan yasağı; kaçan alarm kaydı; büyük yazı ve küçük ekran. Çökme yok.
- Gerçek ikindi vakti (1 Ocak 2027, emülatörde 15:31): vakit sayfası kendiliğinden açıldı.
- Altı vaktin sayfası, ekran kapalıyken. Sesli ezan ekranı, Durdur, 5 dk ertele. Büyük yazı ve küçük ekran.
- Servis kapalıyken kilit resminin ekran açılınca yenilenmesi, servisi hızlı aç/kapa.
- Ekran açılınca kilit ve ana ekran resminin birlikte yenilenmesi; yeni ilçe ikisinde de görünüyor.
- Ekran açıkken gelen vakit bildirimine panelden dokununca vakit sayfasının açılması.
- Servis açıkken "Sürekli duran bildirimi gizle": bildirim kayboldu, servis çalışmaya devam etti.
- Akşam sayfası on kadar denemede bir kez fotoğrafsız (yalnız renkli zemin) çekildi, sonraki iki denemede düzgündü. Büyük olasılıkla fotoğraf yüklenirken çekildi; neden kanıtlanmadı.

## Denenmeyen

- Gerçek telefon, özellikle Xiaomi / HyperOS: pil kısıtı alarmı ve tam ekran sayfayı geciktirebilir.
- Hareketli (parallax) kilit ekranı açıkken servis (servis elle açılarak denendi). Yeni düzenin pil tüketimi.
- Düzeltilen test betiklerinin GitHub'daki tam koşusu. `bolumler` içinde konum adımından sonra pil penceresinin kendiliğinden gelmesi.
- Gerçek vakitte sesli ezan. Ezan kontrolünde Xiaomi satırları, "Tam saatinde çalma izni" eksikken (Android 12) ve görüşme sırasında çalış.

## Kalan

- Ana dala alındı, kullanıcı onayıyla sürüm yayımı başlatıldı (1 Ocak 2027). Sıradaki: gerçek telefonda deneme.
- İmza anahtarı ve depo görünürlüğü: takip sohbetinde karar bekliyor, dokunulmadı.
- Yeni özellik seçimi (yalnız 1 yapıldı):
  1. Ezan güvenilirlik merkezi: izin, pil ve Xiaomi ayarlarını denetler, deneme alarmı çalar
  2. "Kıldım" işaretini geri alma
  3. Cuma, bayram ve Ramazan için özel vakit sayfası
  4. Oruç ve kaza orucu takibi
  5. Yolculuk (seferi) modu
  6. Yakındaki camiler
  7. Sabah ve yatsı için daha karanlık vakit sayfası
  8. Yere göre ses (evde ezan, işte titreşim)
  9. Namaz öğrenme bölümü
  10. Vakit sayfasında sonraki vakte kalan süre

## Notlar

- Görünen sürüm adı 1.0 kalır, `versionCode` artabilir.
- Ezan alarmı kuruluyken durum çubuğundaki küçük saat simgesini Android koyar; alarmın zamanında çalması için gereklidir.
