"""Wikimedia Commons'tan özgür lisanslı cami / hat / İslam mimarisi fotoğraflarını indirir.
Çıktı: app/src/main/assets/foto/fNN.jpg (uzun kenar en çok 1600 px) + kaynaklar.tsv (dosya, başlık, yazar, lisans)
ve inceleme için gorsel_onizleme.jpg (numaralı küçük resimler)."""
import json, re, os, sys, html, io, urllib.request, urllib.parse
from PIL import Image, ImageDraw
API = "https://commons.wikimedia.org/w/api.php"
UA = {"User-Agent": "HuzurKilitBuild/1.0 (GitHub Actions; contact via repository)"}
KATEGORILER = sys.argv[1].split("|") if len(sys.argv) > 1 else [
    "Featured pictures of mosques in Turkey", "Featured pictures of mosques",
    "Quality images of mosques in Turkey", "Featured pictures of Islamic architecture",
    "Featured pictures of Islamic calligraphy", "Quality images of Islamic calligraphy"]
UYGUN = re.compile(r"^(CC0|Public domain|PD|CC BY(-SA)? ?[0-9.]*|CC BY-SA [0-9.]+( [a-z]+)?|CC BY [0-9.]+)", re.I)
def api(**p):
    p.update(format="json", action="query")
    r = urllib.request.Request(API + "?" + urllib.parse.urlencode(p), headers=UA)
    return json.load(urllib.request.urlopen(r, timeout=60))
def temiz(s):
    s = re.sub(r"<[^>]+>", "", html.unescape(s or "")); return re.sub(r"\s+", " ", s).strip()
aday = {}
for kat in KATEGORILER:
    devam = {}
    while True:
        try:
            d = api(generator="categorymembers", gcmtitle="Category:" + kat, gcmtype="file", gcmlimit="50",
                    prop="imageinfo", iiprop="url|size|extmetadata|mime", iiurlwidth="1600", **devam)
        except Exception as e:
            print("HATA", kat, e); break
        for p in (d.get("query", {}).get("pages", {}) or {}).values():
            ii = (p.get("imageinfo") or [{}])[0]; m = ii.get("extmetadata", {})
            lis = temiz(m.get("LicenseShortName", {}).get("value"))
            if ii.get("mime") != "image/jpeg" or not UYGUN.match(lis or ""): continue
            if min(ii.get("width", 0), ii.get("height", 0)) < 1200: continue
            baslik = temiz(m.get("ObjectName", {}).get("value")) or re.sub(r"^File:|\.[a-z]+$", "", p["title"], flags=re.I)
            yazar = temiz(m.get("Artist", {}).get("value"))[:60]
            aday[p["title"]] = dict(url=ii.get("thumburl") or ii["url"], baslik=baslik[:60], yazar=yazar, lisans=lis, kat=kat, w=ii["width"], h=ii["height"])
        print(kat, "toplam aday:", len(aday))
        if "continue" not in d: break
        devam = {k: v for k, v in d["continue"].items() if k != "continue"}
        if len(aday) > 400: break
secim = list(aday.items())
# dikey ve kareye yakın olanlar önce (kilit ekranı dikey)
secim.sort(key=lambda kv: -(kv[1]["h"] / kv[1]["w"]))
secim = secim[:int(os.environ.get("ADET", "60"))]
os.makedirs("app/src/main/assets/foto", exist_ok=True)
satirlar = ["# dosya\tbaşlık\tyazar\tlisans\tcommons_dosyası"]
kucukler = []
for i, (t, a) in enumerate(secim, 1):
    ad = f"f{i:02d}.jpg"
    try:
        b = urllib.request.urlopen(urllib.request.Request(a["url"], headers=UA), timeout=120).read()
        im = Image.open(io.BytesIO(b)).convert("RGB"); im.thumbnail((1600, 1600))
        im.save("app/src/main/assets/foto/" + ad, quality=86)
    except Exception as e:
        print("indirilemedi", t, e); continue
    satirlar.append("\t".join([ad, a["baslik"].replace("\t", " "), a["yazar"].replace("\t", " "), a["lisans"], t]))
    k = im.copy(); k.thumbnail((240, 240)); kucukler.append((ad, k))
open("app/src/main/assets/foto/kaynaklar.tsv", "w", encoding="utf-8").write("\n".join(satirlar) + "\n")
# önizleme
sut = 8; sat = (len(kucukler) + sut - 1) // sut
pano = Image.new("RGB", (sut * 250, max(1, sat) * 270), "white"); d = ImageDraw.Draw(pano)
for j, (ad, k) in enumerate(kucukler):
    x, y = (j % sut) * 250 + 5, (j // sut) * 270 + 5; pano.paste(k, (x, y)); d.text((x, y + 245), ad, fill="black")
pano.save("gorsel_onizleme.jpg", quality=85)
print("indirilen:", len(kucukler))
