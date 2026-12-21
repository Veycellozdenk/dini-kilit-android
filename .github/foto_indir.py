"""Seçilen adayları (aday.json numaraları) indirir: dikey 3:5 kırpma, en çok 2304x3840 (4K yükseklik), eski fotoğrafları değiştirir."""
import json, sys, os, io, glob, time, urllib.request
from PIL import Image
Image.MAX_IMAGE_PIXELS = None
UA = {"User-Agent": "HuzurKilitBuild/1.1 (GitHub Actions; contact via repository)"}
aday = {a["no"]: a for a in json.load(open(sys.argv[1]))}
secim = [int(x) for x in sys.argv[2].replace(" ", "").split(",") if x]
# kırpma merkezi isteğe bağlı: "12:0.3" = 12 numara, yatay merkez %30
merkez = {}
for x in sys.argv[3].split(",") if len(sys.argv) > 3 and sys.argv[3] else []:
    n, c = x.split(":"); merkez[int(n)] = float(c)
D = "app/src/main/assets/foto"
for f in glob.glob(D + "/*.jpg"): os.remove(f)
satir = ["# dosya\tbaşlık\tyazar\tlisans\tcommons_dosyası"]
k = 0
for n in secim:
    a = aday[n]
    # Wikimedia yalnız standart genişlikte (…, 1920, 3840) küçük resmi önbellekten verir; standart dışı ve özgün dosyada sık 429 veriyor
    import urllib.parse
    gen = next((g for g in (3840, 1920) if g < a["w"]), None)
    url = a["kucuk"].replace("/360px-", f"/{gen}px-") if gen and "/360px-" in a["kucuk"] else \
        "https://commons.wikimedia.org/wiki/Special:FilePath/" + urllib.parse.quote(a["dosya"][5:])
    try:
        b = None
        for dene in range(8):  # Wikimedia 429 (çok istek) verirse bekleyip yeniden dener
            try: b = urllib.request.urlopen(urllib.request.Request(url, headers=UA), timeout=180).read(); break
            except Exception as e:
                print("tekrar", n, dene, e); time.sleep(30 * (dene + 1))
        if b is None: raise RuntimeError("8 denemede indirilemedi")
        im = Image.open(io.BytesIO(b)).convert("RGB")
        time.sleep(6)
    except Exception as e:
        print("indirilemedi", n, e); continue
    if im.height > 3840: im = im.resize((round(im.width * 3840 / im.height), 3840), Image.LANCZOS)
    oran = 0.6
    if im.width / im.height > oran:
        cw = round(im.height * oran); c = merkez.get(n, 0.5)
        x = min(max(0, round(im.width * c - cw / 2)), im.width - cw); im = im.crop((x, 0, x + cw, im.height))
    k += 1; ad = f"g{k:02d}.jpg"
    im.save(f"{D}/{ad}", quality=84, optimize=True, progressive=True)
    satir.append("\t".join([ad, a["baslik"].replace("\t", " "), a["yazar"].replace("\t", " ") or "Wikimedia Commons", a["lisans"], a["dosya"]]))
    print(ad, n, im.size, os.path.getsize(f"{D}/{ad}") // 1024, "KB")
open(f"{D}/kaynaklar.tsv", "w", encoding="utf-8").write("\n".join(satir) + "\n")
print("toplam", k)
