#!/usr/bin/env python3
"""Kur'an sayfası verisi: app/src/main/assets/kuran/ (derlemeden önce çalışır).
Arapça: fawazahmed0/quran-api ara-quranuthmanihaf (KFGQPC Hafs). Meal: tur-diyanetisleri (Diyanet İşleri, tanzil.net).
Metinler DEĞİŞTİRİLMEZ; mealde aynı metinle birlikte çevrilmiş ardışık ayetler tek satır olur.
Çıktının SHA-256'sı denetlenir: kaynak değişirse derleme durur."""
import hashlib, io, json, os, urllib.request, zipfile
HEDEF = 'app/src/main/assets/kuran'
OZET = {'kuran.tsv': '5ad2bb7ed0d1eac4230c36ec92ce8dea02bed33a3147210f3a0bb31f076032e7',
        'AmiriQuran.ttf': 'faee3e7660fa97c9cf243f7ee88e93ce7454d070afa0e033c5ebe2d20221169e',
        'AmiriQuran-OFL.txt': '72de68e5954f4fdd24702292ef5a32f003ca960ec9330dc86e5eefb5dffb9b22'}
def al(u):
    for i in range(4):
        try: return urllib.request.urlopen(u, timeout=60).read()
        except Exception as e: print('tekrar', u, e)
    raise SystemExit('indirilemedi ' + u)
os.makedirs(HEDEF, exist_ok=True)
api = 'https://raw.githubusercontent.com/fawazahmed0/quran-api/1/editions/'
tr = json.loads(al(api + 'tur-diyanetisleri.json'))['quran']
ar = json.loads(al(api + 'ara-quranuthmanihaf.json'))['quran']
T = {(x['chapter'], x['verse']): x['text'] for x in tr}
A = {(x['chapter'], x['verse']): x['text'] for x in ar}
sayi = {}
for (s, v) in T: sayi[s] = max(sayi.get(s, 0), v)
out = ['# sure\tilk ayet\tson ayet\tArapça (her ayet | ile ayrılır)\tDiyanet İşleri meali (tanzil.net; ardışık ayetler mealde birlikte çevrilmişse tek satır)']
for s in range(1, 115):
    g = []
    for v in range(1, sayi[s] + 1):
        if g and T[(s, v)] == T[(s, g[-1][1])]: g[-1][1] = v
        else: g.append([v, v])
    for a, b in g:
        out.append(f"{s}\t{a}\t{b}\t{'|'.join(A[(s, v)] for v in range(a, b + 1))}\t{T[(s, a)]}")
open(f'{HEDEF}/kuran.tsv', 'w', encoding='utf8').write('\n'.join(out) + '\n')
z = zipfile.ZipFile(io.BytesIO(al('https://github.com/aliftype/amiri/releases/download/1.002/Amiri-1.002.zip')))
open(f'{HEDEF}/AmiriQuran.ttf', 'wb').write(z.read('Amiri-1.002/AmiriQuran.ttf'))
open(f'{HEDEF}/AmiriQuran-OFL.txt', 'wb').write(z.read('Amiri-1.002/OFL.txt'))
for ad, oz in OZET.items():
    h = hashlib.sha256(open(f'{HEDEF}/{ad}', 'rb').read()).hexdigest()
    print(ad, h); assert h == oz, f'{ad} beklenen özetle aynı değil'
print('Kur\'an verisi hazır:', len(out) - 1, 'satır')
