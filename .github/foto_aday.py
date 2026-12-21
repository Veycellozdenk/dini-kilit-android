"""Wikimedia Commons'ta gece çekimi cami / hilal / iç mekân fotoğrafı adaylarını arar (özgür lisans, yüksek çözünürlük).
Çıktı: aday.json + numaralı pano_N.jpg (inceleme için)."""
import json, re, io, sys, html, time, urllib.request, urllib.parse, concurrent.futures as cf
from PIL import Image, ImageDraw, ImageStat
API = "https://commons.wikimedia.org/w/api.php"
UA = {"User-Agent": "HuzurKilitBuild/1.1 (GitHub Actions; contact via repository)"}
UYGUN = re.compile(r"^(CC0|Public domain|PD|CC BY(-SA)? ?[0-9.]*|CC BY-SA [0-9.]+( [a-z]+)?|CC BY [0-9.]+)", re.I)
GECE = ["mosque night", "mosque at night illuminated", "mosque blue hour", "mosque dusk minarets", "mosque crescent moon",
        "minaret moon night", "Sultan Ahmed Mosque night", "Süleymaniye Mosque night", "Ortaköy Mosque night", "Selimiye Mosque night",
        "Hagia Sophia night", "Çamlıca Mosque night", "Sheikh Zayed Grand Mosque night", "Hassan II Mosque night", "Faisal Mosque night",
        "Sultan Qaboos Grand Mosque night", "Kocatepe Mosque night", "Yeni Cami night", "Nuruosmaniye night", "Dome of the Rock night",
        "Badshahi Mosque night", "Crystal Mosque night", "Masjid night lights", "Ramadan lantern mosque", "Eyüp Sultan Mosque night",
        "Mihrimah Sultan Mosque night", "Bursa Ulu Cami night", "Ramadan mahya", "mosque reflection night", "Istanbul skyline mosque night"]
IC = ["mosque interior", "Sultan Ahmed Mosque interior", "Süleymaniye Mosque interior", "Selimiye Mosque interior dome",
      "Sheikh Zayed Grand Mosque interior", "Nasir al-Mulk Mosque", "Shah Mosque Isfahan interior", "Sheikh Lotfollah Mosque dome",
      "Rüstem Pasha Mosque interior", "mosque dome interior", "mihrab mosque", "Mosque chandelier", "Hassan II Mosque interior",
      "Sultan Qaboos Grand Mosque interior", "Şehzade Mosque interior", "Mihrimah Sultan Mosque interior", "Kılıç Ali Pasha Mosque interior",
      "Ulu Cami Bursa interior", "Yeni Cami interior", "Nuruosmaniye Mosque interior", "Wazir Khan Mosque interior", "Jameh Mosque Isfahan"]
LOG = open("aday_log.txt", "w")
def api(**p):
    p.update(format="json", action="query")
    for den in range(4):
        try:
            r = urllib.request.Request(API + "?" + urllib.parse.urlencode(p), headers=UA)
            d = json.load(urllib.request.urlopen(r, timeout=60))
            if "error" in d: print("API", d["error"], file=LOG)
            return d
        except Exception as e:
            print("deneme", den, e, file=LOG); time.sleep(5 + 10 * den)
    return {}
def temiz(s):
    s = re.sub(r"<[^>]+>", "", html.unescape(s or "")); return re.sub(r"\s+", " ", s).strip()
KAT_GECE = ["Mosques at night", "Mosques in Istanbul at night", "Sultan Ahmed Mosque at night", "Süleymaniye Mosque at night",
    "Sheikh Zayed Grand Mosque at night", "Ortaköy Mosque at night", "Selimiye Mosque at night", "Hagia Sophia at night", "Çamlıca Mosque at night",
    "Yeni Cami at night", "Mahya", "Crescent Moon and mosques", "Mosques at blue hour", "Featured pictures of mosques", "Quality images of mosques",
    "Quality images of mosques in Turkey", "Quality images of mosques in Istanbul", "Valued images of mosques", "Fanous", "Ramadan lanterns",
    "Featured night shots", "Quality images of Istanbul at night"]
KAT_IC = ["Interiors of mosques", "Featured pictures of mosque interiors", "Quality images of mosque interiors", "Interior of Sultan Ahmed Mosque",
    "Interior of the Süleymaniye Mosque", "Interior of Selimiye Mosque", "Interior of Sheikh Zayed Grand Mosque", "Interior of Şehzade Mosque",
    "Interior of Rüstem Pasha Mosque", "Interior of Mihrimah Sultan Mosque (Edirnekapı)", "Interior of Nasir-ol-Molk Mosque", "Domes of mosques (interior)",
    "Interior of Sheikh Lotfollah Mosque", "Interior of Hagia Sophia", "Mihrabs in Turkey", "Interior of Çamlıca Mosque", "Interior of Kocatepe Mosque"]
aday = {}
def ekle(tur, q, d):
    n = 0
    for p in (d.get("query", {}).get("pages", {}) or {}).values():
        ii = (p.get("imageinfo") or [{}])[0]; m = ii.get("extmetadata", {})
        lis = temiz(m.get("LicenseShortName", {}).get("value"))
        if ii.get("mime") != "image/jpeg" or not UYGUN.match(lis or "") or p["title"] in aday: continue
        w, h = ii.get("width", 0), ii.get("height", 0)
        if h < 2600 or w < 1500: continue
        aday[p["title"]] = dict(tur=tur, q=q, kucuk=ii.get("thumburl"), w=w, h=h, lisans=lis,
                                baslik=(temiz(m.get("ObjectName", {}).get("value")) or re.sub(r"^File:|\.[a-z]+$", "", p["title"], flags=re.I))[:60],
                                yazar=temiz(m.get("Artist", {}).get("value"))[:60])
        n += 1
    print(tur, q, len((d.get("query", {}).get("pages", {}) or {})), n, "toplam", len(aday), file=LOG, flush=True)
for tur, liste in (("gece", KAT_GECE), ("ic", KAT_IC)):
    for k in liste:
        devam = {}
        for sayfa in range(3):
            d = api(generator="categorymembers", gcmtitle="Category:" + k, gcmtype="file", gcmlimit="100",
                    prop="imageinfo", iiprop="url|size|extmetadata|mime", iiurlwidth="360", **devam)
            ekle(tur, "kat:" + k, d); time.sleep(2)
            if "continue" not in d: break
            devam = {x: v for x, v in d["continue"].items() if x != "continue"}
for tur, liste in (("gece", GECE), ("ic", IC)):
    for q in liste:
        try:
            d = api(generator="search", gsrsearch=q, gsrnamespace="6", gsrlimit="50",
                    prop="imageinfo", iiprop="url|size|extmetadata|mime", iiurlwidth="360")
            time.sleep(3)
        except Exception as e:
            print("HATA", q, e); continue
        n = 0
        for p in (d.get("query", {}).get("pages", {}) or {}).values():
            ii = (p.get("imageinfo") or [{}])[0]; m = ii.get("extmetadata", {})
            lis = temiz(m.get("LicenseShortName", {}).get("value"))
            if ii.get("mime") != "image/jpeg" or not UYGUN.match(lis or "") or p["title"] in aday: continue
            w, h = ii.get("width", 0), ii.get("height", 0)
            # telefonda dikey kırpılınca yükseklik en az ~2700 px kalsın
            if h < 2600 or w < 1500: continue
            aday[p["title"]] = dict(tur=tur, q=q, kucuk=ii.get("thumburl"), w=w, h=h, lisans=lis,
                                    baslik=(temiz(m.get("ObjectName", {}).get("value")) or re.sub(r"^File:|\.[a-z]+$", "", p["title"], flags=re.I))[:60],
                                    yazar=temiz(m.get("Artist", {}).get("value"))[:60])
            n += 1
        print(tur, q, len((d.get("query", {}).get("pages", {}) or {})), n, "toplam", len(aday), file=LOG, flush=True)
def kucuk(t):
    a = aday[t]
    for den in range(4):
        try:
            b = urllib.request.urlopen(urllib.request.Request(a["kucuk"], headers=UA), timeout=60).read()
            im = Image.open(io.BytesIO(b)).convert("RGB")
            a["parlak"] = round(ImageStat.Stat(im.convert("L")).mean[0], 1); return t, im
        except Exception as e:
            time.sleep(3 + 6 * den)
    print("küçük yok", t, file=LOG); return t, None
with cf.ThreadPoolExecutor(2) as ex: sonuc = dict(ex.map(kucuk, list(aday)))
liste = [t for t in aday if sonuc.get(t) is not None]
# gece adayları: karanlık olanlar (ortalama parlaklık < 95); iç mekânlar olduğu gibi
liste = [t for t in liste if aday[t]["tur"] == "ic" or 12 < aday[t]["parlak"] < 100]
liste.sort(key=lambda t: (aday[t]["tur"] != "gece", aday[t]["parlak"]))
json.dump([dict(no=i + 1, dosya=t, **aday[t]) for i, t in enumerate(liste)], open("aday.json", "w"), ensure_ascii=False, indent=0)
SUT, SAT = 8, 5; KW, KH = 220, 300
for s in range(0, len(liste), SUT * SAT):
    pano = Image.new("RGB", (SUT * KW, SAT * KH), "white"); dr = ImageDraw.Draw(pano)
    for j, t in enumerate(liste[s:s + SUT * SAT]):
        im = sonuc[t].copy(); im.thumbnail((KW - 6, KH - 26)); x, y = (j % SUT) * KW + 3, (j // SUT) * KH + 3
        pano.paste(im, (x, y)); dr.rectangle([x, y + KH - 24, x + 60, y + KH - 6], fill="yellow"); dr.text((x + 3, y + KH - 22), str(s + j + 1), fill="black")
    pano.save(f"pano_{s // (SUT * SAT) + 1:02d}.jpg", quality=80)
print("aday sayısı", len(liste), "ham", len(aday), file=LOG); LOG.close()
