"""Seçilen adayları (aday.json numaraları) indirir: dikey 3:5 kırpma, en çok 2304x3840 (4K yükseklik).
Eklemeli çalışır: önceki çalıştırmada inenler korunur, yalnız eksikler denenir (Wikimedia 429 sınırı yüzünden
birkaç çalıştırmada tamamlanır). Seçimde olmayan eski fotoğraflar silinir."""
import json, sys, os, io, glob, time, urllib.request, urllib.parse
from PIL import Image, ImageOps
Image.MAX_IMAGE_PIXELS = None
UA = {"User-Agent": "HuzurKilitBuild/1.2 (GitHub Actions; contact via repository)"}
aday = {a["no"]: a for a in json.load(open(sys.argv[1]))}
secim = [int(x) for x in sys.argv[2].replace(" ", "").split(",") if x]
merkez = {}
for x in sys.argv[3].split(",") if len(sys.argv) > 3 and sys.argv[3] else []:
    n, c = x.split(":"); merkez[int(n)] = float(c)
D = "app/src/main/assets/foto"
BAS = "# dosya\tbaşlık\tyazar\tlisans\tcommons_dosyası"
eski = {}
if os.path.exists(f"{D}/kaynaklar.tsv"):
    for l in open(f"{D}/kaynaklar.tsv", encoding="utf-8"):
        r = l.rstrip("\n").split("\t")
        if len(r) >= 5 and not l.startswith("#") and os.path.exists(f"{D}/{r[0]}"): eski[r[4]] = r
istenen = {aday[n]["dosya"] for n in secim}
for dosya, r in list(eski.items()):
    if dosya not in istenen: os.remove(f"{D}/{r[0]}"); del eski[dosya]
# Önceki hatalı indirmede küçük resim (500px) olarak inenler yeniden indirilir
dosyadan = {a["dosya"]: a for a in aday.values()}
for dosya, r in list(eski.items()):
    a0 = dosyadan.get(dosya); beklenen = min(3840, a0["h"]) if a0 else 0
    if Image.open(f"{D}/{r[0]}").height < 0.98 * beklenen:
        print("küçük, yeniden", r[0]); os.remove(f"{D}/{r[0]}"); del eski[dosya]
kullanilan = {r[0] for r in eski.values()}
def yeni_ad():
    i = 1
    while f"g{i:02d}.jpg" in kullanilan: i += 1
    kullanilan.add(f"g{i:02d}.jpg"); return f"g{i:02d}.jpg"
def kaydet():
    satir = [BAS] + ["\t".join(eski[aday[n]["dosya"]]) for n in secim if aday[n]["dosya"] in eski]
    open(f"{D}/kaynaklar.tsv", "w", encoding="utf-8").write("\n".join(satir) + "\n")
print("önceden inen", len(eski), "/", len(secim))
for n in secim:
    a = aday[n]
    if a["dosya"] in eski: continue
    u = a["kucuk"].split("?")[0]
    # 3840'tan genişse standart 3840 küçük resim, değilse özgün dosya
    # Özgün dosya: 3840px küçük resim genişliktir, yatay fotoğrafta yükseklik 3840'ın altında kalıyordu
    url = "https://commons.wikimedia.org/wiki/Special:FilePath/" + urllib.parse.quote(a["dosya"][5:])
    b = None
    for dene in range(3):
        try: b = urllib.request.urlopen(urllib.request.Request(url, headers=UA), timeout=180).read(); break
        except Exception as e: print("tekrar", n, dene, str(e)[:60]); time.sleep(60 * (dene + 1))
    if b is None: print("atlandı", n); time.sleep(30); continue
    # EXIF yönü uygulanır (yoksa bazı telefon fotoğrafları yan duruyordu)
    try: im = ImageOps.exif_transpose(Image.open(io.BytesIO(b))).convert("RGB")
    except Exception as e: print("açılamadı", n, e); continue
    if im.height > 3840: im = im.resize((round(im.width * 3840 / im.height), 3840), Image.LANCZOS)
    oran = 0.6
    if im.width / im.height > oran:
        cw = round(im.height * oran); c = merkez.get(n, 0.5)
        x = min(max(0, round(im.width * c - cw / 2)), im.width - cw); im = im.crop((x, 0, x + cw, im.height))
    ad = yeni_ad(); im.save(f"{D}/{ad}", quality=84, optimize=True, progressive=True)
    eski[a["dosya"]] = [ad, a["baslik"].replace("\t", " "), a["yazar"].replace("\t", " ") or "Wikimedia Commons", a["lisans"], a["dosya"]]
    kaydet(); print(ad, n, im.size, os.path.getsize(f"{D}/{ad}") // 1024, "KB")
    time.sleep(25)
kaydet(); print("toplam", len(eski), "/", len(secim))
