#!/usr/bin/env python3
"""Alarm sesleri: app/src/main/assets/ses/ (derlemeden önce çalışır, dosyalar varsa atlanır).
Ezan kayıtları açık izinlidir, kaynaktan indirilir ve özeti denetlenir:
  Kalkan  : Piotrek Zyla, radio aporee, 2022, kamu malı işaretli  https://archive.org/details/aporee_58326_66906
  Patara  : sazman, 1992, CC BY 4.0  https://freesound.org/people/sazman/sounds/28775/  (kesildi, gürültüsü azaltıldı)
İki kayıt da sabah ezanıdır. Öteki vakitler için yalnız sabah okunan "es-salâtü hayrun mine'n-nevm" bölümü çıkarılır.
Bip, zil ve çan sesleri burada hesapla üretilir."""
import hashlib, math, os, array, shutil, subprocess, sys, tempfile, time, urllib.request, wave
HEDEF = 'app/src/main/assets/ses'
K = {'kalkan': ('https://archive.org/download/aporee_58326_66906/915cABKALKANMuezzincallat545220922674.mp3', 'b142dfc7a8f6f66c18f1d00d03956b51a5b928facdfcb232e37517edea65562c'),
     'patara': ('https://cdn.freesound.org/previews/28/28775_5726-hq.mp3', 'b1183fa80479f91c25e0df15d236ee65a1edbe2842dd1908f3dce60002540b1d')}
# ad: (kayıt, [(baş, son) saniye...], süzgeç)
KS = 'highpass=f=140,lowpass=f=4600'; PS = 'highpass=f=140,lowpass=f=4000,afftdn=nr=8:nf=-38'
EZAN = {'kalkan_sabah': ('kalkan', [(17.6, 304.5)], KS), 'kalkan': ('kalkan', [(17.6, 232.6), (269.4, 304.5)], KS), 'tekbir': ('kalkan', [(17.6, 38.6)], KS),
        'patara_sabah': ('patara', [(177.4, 398.0)], PS), 'patara': ('patara', [(177.4, 340.2), (367.6, 398.0)], PS), 'sala': ('patara', [(0.0, 176.4)], PS)}
KISA = ['bip', 'bip2', 'uzunbip', 'telefon', 'masasaati', 'can', 'huzur']
R = 44100

def al(ad, u, oz):
    onb = os.environ.get('SES_ONBELLEK')
    if onb and os.path.exists(f'{onb}/{ad}.mp3'): b = open(f'{onb}/{ad}.mp3', 'rb').read()
    else:
        b = None
        for i in range(6):
            try: b = urllib.request.urlopen(urllib.request.Request(u, headers={'User-Agent': 'Mozilla/5.0'}), timeout=120).read(); break
            except Exception as e: print('tekrar', u, e); time.sleep(10 * (i + 1))
        if b is None: raise SystemExit('indirilemedi ' + u)
    h = hashlib.sha256(b).hexdigest(); assert h == oz, f'{ad} beklenen özetle aynı değil: {h}'
    return b

def ff(*a): subprocess.run(['ffmpeg', '-v', 'error', '-y', *a], check=True)

def ton(sure, f):
    """f(t) → -1..1; başı ve sonu yumuşatılır."""
    n = int(sure * R); s = []
    for i in range(n):
        t = i / R; z = min(1, t / .004, (sure - t) / .012); s.append(f(t) * max(0, z))
    return s
def sin(h, t): return math.sin(2 * math.pi * h * t)
def bos(s): return [0.0] * int(s * R)
def canSesi(h, sure, sonum):  # çan: uyumsuz üst sesler, üstel sönüm
    return ton(sure, lambda t: .5 * sum(g * sin(h * k, t) * math.exp(-t * sonum * z) for k, g, z in ((1, 1, 1), (2.0, .55, 1.5), (2.76, .35, 2.2), (5.4, .15, 4))))
def ustuste(sure, notalar):
    a = [0.0] * int(sure * R)
    for bas, s in notalar:
        b = int(bas * R)
        for i, x in enumerate(s):
            if b + i < len(a): a[b + i] += x
    return a
def uret(ad):
    bip = lambda h, s: ton(s, lambda t: .7 * sin(h, t) + .15 * sin(h * 2, t))
    if ad == 'bip': return (bip(1000, .16) + bos(.12)) * 2 + bos(.2)
    if ad == 'bip2': return bip(880, .14) + bos(.05) + bip(1175, .14) + bos(.05) + bip(1568, .26) + bos(.2)
    if ad == 'uzunbip': return (bip(960, .55) + bos(.35)) * 6
    if ad == 'telefon':  # iki tonlu klasik zil: 25 Hz titreşim, 1 sn çalar 1 sn susar
        z = ton(1.1, lambda t: (.55 + .45 * (1 if math.sin(2 * math.pi * 25 * t) > 0 else -.6)) * (.4 * sin(1000, t) + .4 * sin(1250, t)))
        return (z + bos(.9)) * 5
    if ad == 'masasaati':  # dört bip, gittikçe hızlanan masa saati
        return sum(((bip(2050, .07) + bos(.055)) * 4 + bos(.5) for _ in range(12)), [])
    if ad == 'can': return ustuste(5, [(0, canSesi(523.25, 4.8, 1.0)), (1.1, canSesi(392, 3.8, 1.0))])
    if ad == 'huzur':  # sakin beş ses, iki tur
        d = [(0, 440), (.55, 523.25), (1.1, 587.33), (1.65, 659.25), (2.6, 587.33), (3.2, 523.25), (3.8, 440)]
        return ustuste(12, [(b + k * 5.6, canSesi(h, 2.6, 1.6)) for k in range(2) for b, h in d])

if all(os.path.exists(f'{HEDEF}/{a}.ogg') for a in [*EZAN, *KISA]): print('Sesler hazır'); sys.exit()
if not shutil.which('ffmpeg'): subprocess.run('sudo apt-get update -qq && sudo apt-get install -y -qq ffmpeg', shell=True, check=True)
os.makedirs(HEDEF, exist_ok=True)
with tempfile.TemporaryDirectory() as g:
    for ad, (u, oz) in K.items(): open(f'{g}/{ad}.mp3', 'wb').write(al(ad, u, oz))
    for ad, (k, par, suz) in EZAN.items():
        f = f'[0:a]aresample=48000,pan=mono|c0=.5*c0+.5*c1,{suz},asplit={len(par)}' + ''.join(f'[x{i}]' for i in range(len(par))) + ';'
        for i, (b, s) in enumerate(par): f += f'[x{i}]atrim={b}:{s},asetpts=PTS-STARTPTS,afade=t=in:d=0.35,afade=t=out:st={s - b - .9:.2f}:d=0.9[y{i}];'
        f += ''.join(f'[y{i}]' for i in range(len(par))) + f'concat=n={len(par)}:v=0:a=1,loudnorm=I=-15:TP=-1.5:LRA=9,aresample=48000[o]'
        ff('-i', f'{g}/{k}.mp3', '-filter_complex', f, '-map', '[o]', '-map_metadata', '-1', '-c:a', 'libopus', '-b:a', '40k', f'{HEDEF}/{ad}.ogg')
    for ad in KISA:
        s = uret(ad); t = max(map(abs, s)) or 1
        with wave.open(f'{g}/k.wav', 'wb') as w: w.setnchannels(1); w.setsampwidth(2); w.setframerate(R); w.writeframes(array.array('h', [int(x / t * 26000) for x in s]).tobytes())
        ff('-i', f'{g}/k.wav', '-map_metadata', '-1', '-c:a', 'libopus', '-b:a', '64k', f'{HEDEF}/{ad}.ogg')
for a in sorted(os.listdir(HEDEF)): print(a, os.path.getsize(f'{HEDEF}/{a}') // 1024, 'KB')
