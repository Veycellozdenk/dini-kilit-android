"""Şablon görsellerine basılı kalan sabit yazıları siler (assets/tema/tN.jpg yerinde değişir); uygulama aynı yerlere sabit.json'daki yazıyı seçili yazı tipiyle çizer.
Derlemeden önce, depodaki özgün görsel üzerinde çalışır."""
import json, os, cv2, numpy as np
T = 'app/src/main/assets/tema/'
W = [941, 941, 941, 941, 916]
def sil(im, tur, r):
    """Yazı pikselleri zeminden farkla bulunur, kutunun çevresindeki yazısız piksellerden yumuşakça doldurulur."""
    x0, y0, x1, y1 = r; g = im[y0:y1, x0:x1].astype(np.float32); h, w = g.shape[:2]
    # zemin: kapanış/açılışla yazı yok edilir, sonra yumuşatılır
    q = cv2.morphologyEx(g, cv2.MORPH_CLOSE if tur == 'd' else cv2.MORPH_OPEN, cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (31, 31)))
    f = (g - cv2.GaussianBlur(q, (0, 0), 5)).mean(2); m = ((f < -14) if tur == 'd' else (f > 14)).astype(np.uint8)
    m = cv2.dilate(m, cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (15, 15)))
    c = (1 - m).astype(np.float32); d = g.copy(); top = np.zeros_like(g); ag = np.zeros((h, w), np.float32)
    for s in (6, 14, 30):   # yakın pikseller ağır basar, uzaklar yalnız boşluğu tamamlar
        k = 10. ** (-s / 4); b = cv2.GaussianBlur(c, (0, 0), s); top += k * cv2.GaussianBlur(d * c[..., None], (0, 0), s); ag += k * b
    dolgu = top / (ag[..., None] + 1e-9) + np.random.default_rng(1).normal(0, 1.2, (h, w, 1))
    a = cv2.GaussianBlur(m.astype(np.float32), (0, 0), 2)[..., None]; a = np.maximum(a, cv2.erode(m, np.ones((5, 5), np.uint8))[..., None])
    im[y0:y1, x0:x1] = np.clip(g * (1 - a) + dolgu * a, 0, 255).astype(np.uint8)
for n, l in enumerate(json.load(open(T + 'sabit.json', encoding='utf8'))):
    im = cv2.imread(f'{T}t{n}.jpg'); k = im.shape[1] / W[n]
    for a in l: sil(im, a[0], [round(v * k) for v in a[1:5]])
    cv2.imwrite(os.environ.get('CIKTI', T) + f't{n}.jpg', im, [cv2.IMWRITE_JPEG_QUALITY, 92, cv2.IMWRITE_JPEG_OPTIMIZE, 1])
print('Şablon yazıları silindi')
