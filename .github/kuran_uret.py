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
# Uygulama yazı tipleri (google/fonts, OFL): sabit sürümden indirilir, özeti denetlenir
Y = 'https://raw.githubusercontent.com/google/fonts/ba5b6e57f9ba58c967fbe54dafb5eaa12fcc77c9/ofl/'
for ad, yol, oz in [('figtree', 'figtree/Figtree', '26ad3db9b31ff7dde67a91ff515d022d2f495cd506590699cf264f0bfe6fb714'), ('nunito', 'nunito/Nunito', 'bb55a5ca5c2042335b3991af27c4d0705d0ef41cac6164ac737fd8f2a1e85207'),
                    ('jakarta', 'plusjakartasans/PlusJakartaSans', '89b3fb38aa0d275d7a731d0d817a4f1622b316b4d7fbdedcf02ee9099ff68bc8'),
                    ('outfit', 'outfit/Outfit', 'fc7287273e66929776e2ba54f144fe699080bec29f61bf649d70d871468aeade'),
                    ('manrope', 'manrope/Manrope', '3ae11c49db0455a3cc33e37d380f20fdb8c7f8b41dc07625c177e3d87a9d6ae6'),
                    ('sora', 'sora/Sora', '84ff7096ae3ec6c8be47d906d1a0ba4de7f2ce78c615275c77301964a316e16c'),
                    ('sofia', 'sofiasanscondensed/SofiaSansCondensed', '3282c4e1a09d14e91c5fdb10aadee93048d017fa00f857f43fdcc29c989221fd')]:
    b = al(Y + yol + '%5Bwght%5D.ttf'); assert hashlib.sha256(b).hexdigest() == oz, ad + ' yazı tipi beklenen özetle aynı değil'
    open(f'app/src/main/assets/yazi/{ad}.ttf', 'wb').write(b); open(f'app/src/main/assets/yazi/{ad}-OFL.txt', 'wb').write(al(Y + yol.split('/')[0] + '/OFL.txt'))
print('Kur\'an verisi hazır:', len(out) - 1, 'satır')
# Tema görsellerindeki sabit yazılar silinir, uygulama onları seçili yazı tipiyle çizer
import subprocess, sys
subprocess.run([sys.executable, '-m', 'pip', 'install', '-q', '--break-system-packages', 'numpy', 'opencv-python-headless'], check=True)
subprocess.run([sys.executable, '.github/yazi_sil.py'], check=True)
# Kaza düğmesi açıkken kullanılan dört düğmeli satır
subprocess.run([sys.executable, '.github/dortlu_satir.py'], check=True)
# Hazır görseller APK'ya WebP olarak girer
subprocess.run([sys.executable, '-m', 'pip', 'install', '-q', '--break-system-packages', 'pillow'], check=True)
subprocess.run([sys.executable, '.github/webp_yap.py', 'app/src/main/assets/foto', 'app/src/main/assets/tema'], check=True)
# Ezan kayıtları ve bildirim sesleri
subprocess.run([sys.executable, '.github/ses_uret.py'], check=True)
