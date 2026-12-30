# Huzur Kilit (Android)

Kilit ekranına namaz vakti kartı (sıradaki vakit, kalan süre, günün altı vakti, hicrî tarih), saat başı değişen
fotoğraf ve kaynaklı ayet meali / sahih hadis basar. Atatürk Kilit uygulamasının altyapısından türetildi.

- Ayet mealleri: Diyanet İşleri meali, sure adı ve ayet numarasıyla (kaynak veri: github.com/fawazahmed0/quran-api).
- Hadisler: yalnızca Buhârî, Müslim ya da hadis âlimlerince sahih kabul edilenler, kitap ve numarasıyla (github.com/fawazahmed0/hadith-api).
- Namaz vakitleri: Diyanet İşleri Başkanlığı vakitleri (ilçe seçimi), internet yoksa Diyanet yöntemiyle cihazda hesap.
- İlçe listesi (`app/src/main/assets/ilceler.tsv`, `.github/ilce_uret.py` üretir): Diyanet ilçe kayıtları; ilçe orta noktaları OCHA / Harita Genel Komutanlığı COD-AB Türkiye idari sınırlarından türetilmiştir (CC BY-IGO, data.humdata.org/dataset/cod-ab-tur), derleyen github.com/ertugrulcetinkaya-ai/namaz_vakti.
- Fotoğraflar: Wikimedia Commons (özgür lisanslı); künyeler `app/src/main/assets/foto/kaynaklar.tsv`.
- Xiaomi/HyperOS: Pil tasarrufu "Kısıtlama yok" ve "Otomatik başlatma" açık olmalı.
