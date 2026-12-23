"""Kullanıcının beş ana ekran şablonundan (PNG) uygulama temalarını üretir.
Örnek yazılar silinir (canlı veriyle yeniden yazılır), vurgu kutuları ve simgeler ayrı parçalara alınır."""
import sys, os, glob, cv2, numpy as np
G, C = (sys.argv + ['', ''])[1:3]
if C and __name__ == '__main__': os.makedirs(C, exist_ok=True)
# d: koyu yazı, a: açık yazı. (x0,y0,x1,y1)
T = [
 dict(  # Sedef Bahçesi
  sil=[('d',80,798,92,813),('d',383,802,401,813),('d',92,14,184,56),('d',320,66,628,128),('d',338,134,612,172),('a',136,276,384,362),('d',196,376,320,420),('a',168,532,352,584),('a',168,670,328,701),
       ('d',402,1244,616,1284)]+[('d',x-50,805,x+50,877) for x in (120,266,410,697,844)],
  hsil=[('a',508,798,522,811),('d',508,798,522,811),('d',502,806,604,880)], hucre=(464,740,634,908), kaynak=('yan',146),
  ik=[(92,758,146,804),(236,758,294,804),(380,752,438,803),(522,754,582,802),(666,758,726,804),(812,758,862,804)], ikd='hepsi', nav=1528,
  e=(20,40), ns=(38,1522,202,1662), nx=(120,299,478,657,830), ni=(1562,1604), nl=(1608,1645), kabe=(62,926,282,1100)),
 dict(  # Gül Şafağı
  sil=[('a',30,8,118,46),('d',296,80,646,140),('d',330,142,614,190),('d',200,496,424,580),('y',250,590,378,637),('y',566,527,752,580),('d',574,592,752,634),
       ('d',376,1256,566,1292)]+[('d',x,698,x+106,784) for x in (156,462,762)]+[('d',x,842,x+110,920) for x in (462,764)],
  hsil=[('a',156,830,268,920)], hucre=(12,811,333,953), kaynak=('kay',0,-134),
  ik=[(70,712,134,774),(366,718,444,770),(668,710,740,778),(66,850,148,910),(366,852,444,912),(674,846,740,910)], ikd='hepsi', nav=1530,
  e=(45,40), ns=(26,1522,192,1672), nx=(109,290,473,659,841), ni=(1562,1610), nl=(1612,1648), kabe=(66,984,294,1104)),
 dict(  # Çini İncisi
  sil=[('d',22,8,108,44),('d',812,8,926,42),('d',314,64,634,128),('d',360,141,590,180),('d',212,481,420,562),('d',250,566,394,621),('d',560,546,740,590),('y',228,632,408,669),
       ('d',374,1242,564,1274)]+[('d',x,721,x+120,806) for x in (160,458,760)]+[('d',x,842,x+112,918) for x in (458,762)]+[('d',166,1102,179,1113)],
  hsil=[('d',154,838,280,918)], hucre=(23,829,328,945), kaynak=('cevir',827.5),
  ik=[(56,734,146,804),(360,734,446,804),(650,730,736,804),(62,846,148,910),(360,844,446,912),(652,842,738,914)], ikd='hepsi', nav=1514,
  e=(40,80), ns=(28,1500,206,1668), nx=(116,296,478,662,832), ni=(1550,1602), nl=(1604,1640), kabe=(78,970,310,1102)),
 dict(  # Kum ve Zeytin
  sil=[('d',80,736,94,749),('d',389,738,405,749),('d',32,8,120,40),('d',784,8,922,38),('l',300,100,636,168),('d',330,172,612,216),('d',108,282,380,380),('d',108,386,334,466),('a',184,492,362,532),('d',122,608,298,640),
       ('d',398,1214,700,1264)]+[('d',x-50,741,x+50,816) for x in (120,270,415,700,838)]+[('d',147,1061,160,1073)],
  hsil=[('a',513,737,527,750),('a',508,743,604,816)], hucre=(469,672,633,858), kaynak=('yan',143),
  ik=[(98,696,144,740),(242,700,300,736),(388,692,442,738),(532,704,572,738),(670,700,728,736),(814,696,862,740)], ikd='hepsi', nav=1540,
  e=(45,40), ns=(20,1528,182,1672), nx=(99,281,473,663,850), ni=(1566,1614), nl=(1616,1652), kabe=(50,892,262,1058)),
 dict(  # Leylak Huzuru
  sil=[('d',32,12,114,46),('d',758,12,902,44),('d',308,96,614,152),('y',353,165,590,196),('d',158,299,178,314),('d',150,306,344,376),('d',160,384,334,440),('a',190,464,358,502),('d',156,519,322,560),
       ('d',326,1227,516,1274)]+[('d',x,622,x+106,706) for x in (162,450,736)]+[('d',x,753,x+106,840) for x in (450,736)]+[('d',161,1074,174,1085)],
  hsil=[('a',160,752,280,840)], hucre=(30,712,325,874), kaynak=('kay',566,0),
  ik=[(74,628,140,692),(362,632,434,682),(646,628,712,692),(72,756,158,828),(358,762,436,818),(650,762,712,820)], ikd='hepsi', nav=1560,
  e=(30,40), ns=(44,1568,212,1712), nx=(128,302,469,635,797), ni=(1602,1652), nl=(1654,1684), kabe=(80,932,282,1072)),
]
def zemin(im, r, ustsuz=False):
    """Kutunun içini yalnız kenarlarından yumuşakça doldurur (yazının arkasındaki tahmini zemin)."""
    x0,y0,x1,y1 = r; h,w = y1-y0, x1-x0
    b = im.astype(np.float32); ic = max(1, min(h,w)//12)
    ust = cv2.blur(b[max(0,y0-3):y0+1, x0:x1].mean(0, keepdims=True), (31,1)); alt = cv2.blur(b[y1:y1+3, x0:x1].mean(0, keepdims=True), (31,1))
    sol = cv2.blur(b[y0:y1, max(0,x0-3):x0+1].mean(1, keepdims=True), (1,15)); sag = cv2.blur(b[y0:y1, x1:x1+3].mean(1, keepdims=True), (1,15))
    ty = np.linspace(0,1,h)[:,None,None]; tx = np.linspace(0,1,w)[None,:,None]
    if ustsuz: ust = sol[:1]*(1-tx)+sag[:1]*tx
    d = ust*(1-ty)+alt*ty; y = sol*(1-tx)+sag*tx
    wy = 1/np.minimum(ty+.02,1.02-ty); wx = 1/np.minimum(tx+.02,1.02-tx)
    return (d*wy+y*wx)/(wy+wx)
def sil(im, tur, r, esik=11):
    x0,y0,x1,y1 = r
    if tur == 'y':          # düz renkli kutu: satır satır yandaki renkle doldur
        g = im[y0:y1,x0:x1].astype(np.float32); w = x1-x0; tx = np.linspace(0,1,w)[None,:,None]
        s_ = np.median(im[y0:y1,x0-4:x0+3].astype(np.float32),1)[:,None]; e_ = np.median(im[y0:y1,x1-3:x1+4].astype(np.float32),1)[:,None]
        a = np.clip(np.minimum(np.arange(w), np.arange(w)[::-1])/5, 0, 1)[None,:,None]
        gr = np.random.default_rng(1).normal(0, 1, g.shape[:2])[...,None]; o = im.copy()
        o[y0:y1,x0:x1] = np.clip(g*(1-a)+(s_*(1-tx)+e_*tx+gr)*a, 0, 255); return o
    z = zemin(im, r, tur == 'l'); g = im[y0:y1,x0:x1].astype(np.float32); f = g-z
    l = f.mean(2); m = (l < -esik) if tur in 'dl' else (l > esik)
    if tur == 'l': m[:112-y0, 392-x0:546-x0] = False     # başlığın üstündeki cami simgesi korunur
    kc = min(h_ := y1-y0, x1-x0) < 20
    m = cv2.dilate(m.astype(np.uint8), cv2.getStructuringElement(cv2.MORPH_ELLIPSE,(5,5) if kc else (13,13))).astype(np.float32)
    w = 1-m
    if tur == 'l': w[:114-y0, 392-x0:546-x0] = 0; m[:110-y0, 396-x0:542-x0] = 0
    k = lambda q: cv2.GaussianBlur(q, (0,0), 9)
    lf = k(f*w[...,None])/(k(w)[...,None]+.02)
    a = cv2.GaussianBlur(m, (0,0), .8 if kc else 1.6)
    kn = np.pad(np.ones((y1-y0-4, x1-x0-4), np.float32), 2); a = np.maximum(a, m*.999)*cv2.GaussianBlur(kn, (0,0), 1)
    o = im.copy(); gr = np.random.default_rng(1).normal(0, 1.1, g.shape[:2])[...,None]
    o[y0:y1,x0:x1] = np.clip(g*(1-a[...,None])+(z+lf+gr)*a[...,None], 0, 255); return o
def maske(im, r, tur=None):
    """Simgenin saydamlık maskesi: zeminden fark."""
    x0,y0,x1,y1 = r; z = zemin(im, r); f = np.abs(im[y0:y1,x0:x1].astype(np.float32)-z).max(2)
    return np.clip((f-14)/max(30, np.percentile(f,97)-30)*255, 0, 255).astype(np.uint8)
def yumusak(h, w, k):
    m = np.zeros((h,w), np.float32); m[k:h-k,k:w-k] = 1; return cv2.GaussianBlur(m, (0,0), k/2)[...,None]
def sekil(fark, esik):
    """Vurgu kutusunun dolu biçimi; ince artıklar atılır, sivri uçlar korunur."""
    m = (fark > esik).astype(np.uint8); m = cv2.morphologyEx(m, cv2.MORPH_CLOSE, np.ones((7,7),np.uint8))
    c,_ = cv2.findContours(m, cv2.RETR_EXTERNAL, cv2.CHAIN_APPROX_NONE); o = np.zeros_like(m)
    cv2.drawContours(o, [max(c, key=cv2.contourArea)], -1, 1, -1)
    ic = cv2.morphologyEx(o, cv2.MORPH_OPEN, np.ones((25,25),np.uint8)); H,W = o.shape; orta = np.zeros_like(o); orta[:, int(W*.3):int(W*.7)] = 1
    o = np.maximum(ic, o*orta); return cv2.GaussianBlur(cv2.dilate(o, np.ones((3,3),np.uint8)).astype(np.float32)*255, (0,0), .8)
def yaz(ad, im): cv2.imwrite(f'{C}/{ad}', im)
for n, f in enumerate(sorted(glob.glob(G+'/*.png')) if __name__ == '__main__' else []):
    t = T[n]; o = cv2.imread(f); H, W = o.shape[:2]; im = o.copy()
    # simge maskeleri
    for i, r in enumerate(t['ik']): yaz(f't{n}_i{i}.png', maske(o, r))
    # vurgulu hücrenin boş hâli
    v = o.copy()
    for a in t['hsil']: v = sil(v, a[0], a[1:])
    # vurgu hücresindeki simge de silinir (koşullu simge koddan çizilir)
    for tur in 'ad': v = sil(v, tur, t['ik'][3], 10)
    for a in t['sil']: im = sil(im, a[0], a[1:])
    if n == 2:              # halka çentikleri koddan çizilir
        yy, xx = np.mgrid[0:H,0:W]; u = np.hypot(xx-644.5, yy-555); im = cv2.inpaint(im, ((u > 101) & (u < 130)).astype(np.uint8)*255, 5, cv2.INPAINT_TELEA)
    # olağan hücre: komşudan kopya, simgesiz
    x0,y0,x1,y1 = t['hucre']; w,h = x1-x0, y1-y0; q = t['kaynak']; kom = im.copy()
    for j in range(6):
        if j != 3:
            for tur in ('y' if q[0] == 'cevir' else 'ad'): kom = sil(kom, tur, t['ik'][j] if tur != 'y' else (50, 728, 154, 818) if j == 0 else (4, 4, 40, 9), 6)
    if q[0] == 'kay': par = kom[y0+q[2]:y1+q[2], x0+q[1]:x1+q[1]]
    elif q[0] == 'cevir': c = int(2*q[1]); par = kom[c-y1+1:c-y0+1, x0:x1][::-1]
    else:
        b_ = w//2; p1 = kom[y0:y1, x0-q[1]:x1-q[1]].astype(np.float32); p2 = kom[y0:y1, x0+q[1]:x1+q[1]].astype(np.float32)
        g_ = np.clip((np.arange(w)-b_+15)/30, 0, 1)[None,:,None]; par = p1*(1-g_)+p2*g_
    a = yumusak(h, w, 8 if n == 1 else 4)
    im[y0:y1,x0:x1] = (par.astype(np.float32)*a + im[y0:y1,x0:x1]*(1-a)).astype(np.uint8)
    fark = np.abs(o[y0:y1,x0:x1].astype(np.float32)-im[y0:y1,x0:x1]).max(2)
    al = sekil(fark, t['e'][0]); yaz(f't{n}_v.png', np.dstack([v[y0:y1,x0:x1], al.astype(np.uint8)]))
    # alt menü
    nt = t['nav']; nx0,ny0,nx1,ny1 = t['ns']; nav = im.copy(); ny1 = min(ny1, H)
    for i, x in enumerate(t['nx']):
        r = (x-32, t['ni'][0]+(6 if i == 0 else -2), x+32, t['ni'][1]+2); yaz(f't{n}_n{i}.png', maske(o, r))
        if i: nav = sil(nav, 'd', (max(0,x-72), t['ni'][0]-14, min(W-4,x+72), t['nl'][1]+6))
    ob = o.copy(); blk = nav[ny0:ny1, W-nx1:W-nx0][:, ::-1].astype(np.float32); a = yumusak(ny1-ny0, nx1-nx0, 4)
    nav[ny0:ny1,nx0:nx1] = (blk*a + nav[ny0:ny1,nx0:nx1]*(1-a)).astype(np.uint8)
    s = sil(ob, 'y', (t['nx'][0]-32, t['ni'][0]+(5 if n == 4 else 1), t['nx'][0]+32, t['nl'][1]+7))
    al = sekil(np.abs(o[ny0:ny1,nx0:nx1].astype(np.float32)-nav[ny0:ny1,nx0:nx1]).max(2), t['e'][1])
    if n == 2: al[152:] = 0
    x = t['nx'][0]; ya, yb = t['ni'][0]-5, t['ni'][1]+2; f = np.abs(o[ya:yb, x-32:x+32].astype(np.float32)-s[ya:yb, x-32:x+32]).max(2)
    yaz(f't{n}_n0.png', np.clip((f-14)/max(30, np.percentile(f,97)-30)*255, 0, 255).astype(np.uint8))
    yaz(f't{n}_nv.png', np.dstack([s[ny0:ny1,nx0:nx1], al.astype(np.uint8)]))
    yaz(f't{n}_nav.png', nav[nt:H]); yaz(f't{n}.png', nav[:nt])
    # Kâbe ve seccade resmi, kenarları yumuşak
    x0,y0,x1,y1 = t['kabe']; k = im[y0:y1,x0:x1]; a = yumusak(y1-y0, x1-x0, 12)*255
    yaz(f't{n}_kabe.png', np.dstack([k, a[...,0].astype(np.uint8)]))
