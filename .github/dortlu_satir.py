"""Beş şablon temada Kıble · Zikirmatik · Widget satırının dört düğmeli biçimini üretir: assets/tema/tN_dort.jpg ve dort.json.
Üç düğme aynı oranla küçülür, dördüncüsü Widget düğmesinin simgesi silinmiş hâlidir; simgesini ve yazısını uygulama çizer (Sablon.kt).
yazi_sil.py'den sonra, webp_yap.py'den önce çalışır. Ölçüler şablon pikselidir (duzen.json'daki W)."""
import json, os, cv2, numpy as np
T = 'app/src/main/assets/tema/'; ARA = 11; PAY = 7; YAN = 10  # YAN: komşu düğmelerin kenar payları birbirinin üstünde erir, aralarında açık şerit kalmaz
# alt/üst: satırın zemine açılan sınırları · kutu: üç düğmenin sol-sağı · dy: düğmelerin üst-altı · sil: Widget simgesinin yeri
OLCU = [dict(ust=905, alt=1164, kutu=[(27, 313), (330, 614), (631, 915)], dy=(914, 1153), sil=(684, 930, 868, 1108)),
        dict(ust=944, alt=1172, kutu=[(32, 321), (330, 617), (631, 915)], dy=(957, 1160), sil=(700, 978, 850, 1112)),
        dict(ust=954, alt=1159, kutu=[(39, 321), (333, 611), (623, 907)], dy=(962, 1153), sil=(714, 972, 820, 1100)),
        dict(ust=860, alt=1127, kutu=[(22, 311), (326, 616), (632, 920)], dy=(873, 1119), sil=(700, 900, 890, 1066)),
        dict(ust=880, alt=1150, kutu=[(48, 312), (325, 592), (602, 868)], dy=(888, 1144), sil=(664, 936, 806, 1086))]
def bosalt(g, m):
    """m olan yer çevresindeki renklerin yumuşak devamıyla dolar (küçük ölçekte yayılım denklemi)."""
    h, w = m.shape; k = 6; s = cv2.resize(g, (w // k, h // k), interpolation=cv2.INTER_AREA).astype(np.float32); q = cv2.resize(m, (w // k, h // k), interpolation=cv2.INTER_AREA) > .01
    s[q] = s[~q].mean(0)
    for _ in range(4000): b = cv2.blur(s, (3, 3), borderType=cv2.BORDER_REFLECT); s[q] = b[q]
    d = cv2.resize(s, (w, h), interpolation=cv2.INTER_CUBIC) + np.random.default_rng(1).normal(0, 1, (h, w, 1)); a = cv2.GaussianBlur(m, (0, 0), 3)[..., None]
    return g * (1 - a) + d * a
if __name__ == '__main__':
    duzen = json.load(open(T + 'duzen.json', encoding='utf8')); cikti = []
    for n, o in enumerate(OLCU):
        im = cv2.imread(f'{T}t{n}.jpg').astype(np.float32); k = im.shape[1] / duzen[n]['W']; P = lambda v: int(round(v * k))
        L, R = o['kutu'][0][0], o['kutu'][2][1]; w4 = (R - L - 3 * ARA) / 4; y0, y1 = o['dy']; s = w4 / max(b - a for a, b in o['kutu']); kis = round((1 - s) * (y1 - y0))
        serit = im[P(o['ust']):P(o['alt'])]
        # zemin: düğmeler silinir
        m = np.zeros(serit.shape[:2], np.float32)
        for a, b in o['kutu']: m[P(y0 - 3 - o['ust']):P(y1 + 4 - o['ust']), P(a - 5):P(b + 6)] = 1
        z = bosalt(serit, m); h = P(o['alt'] - o['ust'] - kis); z = cv2.resize(z, (z.shape[1], h), interpolation=cv2.INTER_AREA)
        # şeridin üst ve alt kenarı görselin komşu satırlarıyla birebir aynı kalır
        kutular = []
        for i in range(4):
            a, b = o['kutu'][min(i, 2)]; g = im[P(y0 - PAY):P(y1 + PAY), P(a - YAN):P(b + YAN)].copy()
            if i == 3:
                q = np.zeros(g.shape[:2], np.float32); x0, v0, x1, v1 = o['sil']; q[P(v0 - y0 + PAY):P(v1 - y0 + PAY), P(x0 - a + YAN):P(x1 - a + YAN)] = 1; g = bosalt(g, q)
            t = cv2.resize(g, (P((b - a + 2 * YAN) * s), P((y1 - y0 + 2 * PAY) * s)), interpolation=cv2.INTER_AREA)
            r = max(3, P(PAY * s) - 1); y = np.minimum.outer(np.minimum(np.arange(t.shape[0]), np.arange(t.shape[0])[::-1]), np.full(t.shape[1], 9999)); x = np.minimum(np.arange(t.shape[1]), np.arange(t.shape[1])[::-1])[None]
            ry = max(2, P(2 * YAN * s - ARA)); al = (np.clip(y / r, 0, 1) * np.clip(x / ry, 0, 1))[..., None].astype(np.float32)
            merkez = L + w4 / 2 + i * (w4 + ARA); X = P(merkez) - t.shape[1] // 2; Y = P(y0 - o['ust'] - PAY * s)
            Y = max(0, Y); t = t[:h - Y]; al = al[:h - Y]; z[Y:Y + t.shape[0], X:X + t.shape[1]] = z[Y:Y + t.shape[0], X:X + t.shape[1]] * (1 - al) + t * al
            kutular.append([round(merkez - w4 / 2, 1), y0, round(merkez + w4 / 2, 1), round(y0 + (y1 - y0) * s, 1)])
        gec = min(P(6), 12)
        for r in range(gec):
            a = 1 - r / gec; z[r] = z[r] * (1 - a) + serit[0] * a; z[-1 - r] = z[-1 - r] * (1 - a) + serit[-1] * a
        cv2.imwrite(os.environ.get('CIKTI', T) + f't{n}_dort.jpg', z.clip(0, 255).astype(np.uint8), [cv2.IMWRITE_JPEG_QUALITY, 93])
        cikti.append(dict(ust=o['ust'], alt=o['alt'], kis=kis, s=round(s, 4), kutu=kutular, eski=[list(x) for x in o['kutu']], y0=y0))
    json.dump(cikti, open(os.environ.get('CIKTI', T) + 'dort.json', 'w'))
    print('Dört düğmeli satır hazır:', [(c['kis'], c['s']) for c in cikti])
