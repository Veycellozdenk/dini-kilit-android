# ChatGPT'de üretilen cami görsellerini (1024x1536) Real-ESRGAN x2 ile büyütüp 2304x3456 boyutunda APK'ya koyar.
# Girdi: .github/yz_giris/yNN.jpg + liste.tsv (dosya<TAB>başlık). Eski hazır fotoğraflar (Wikimedia) kaldırılır.
import os, glob
import cv2, numpy as np
from basicsr.archs.rrdbnet_arch import RRDBNet
from realesrgan import RealESRGANer

GIRIS = '.github/yz_giris'; HEDEF = 'app/src/main/assets/foto'; GEN = 2304
m2 = RealESRGANer(scale=2, model_path='/tmp/w/RealESRGAN_x2plus.pth', model=RRDBNet(num_in_ch=3, num_out_ch=3, num_feat=64, num_block=23, num_grow_ch=32, scale=2), tile=384, tile_pad=12, half=False)
liste = [l.rstrip('\n').split('\t') for l in open(GIRIS + '/liste.tsv', encoding='utf-8') if l.strip() and not l.startswith('#')]
os.makedirs('/tmp/yeni', exist_ok=True)
satir = ['# dosya\tbaşlık\tyazar\tlisans\tkaynak (YZ görsellerinde künye gösterilmez)']
for dosya, baslik in liste:
    img = cv2.imread(os.path.join(GIRIS, dosya), cv2.IMREAD_COLOR)
    if img is None: print('yok', dosya); continue
    net, _ = m2.enhance(img, outscale=2)
    h, w = net.shape[:2]
    net = cv2.resize(net, (GEN, round(h * GEN / w)), interpolation=cv2.INTER_LANCZOS4)
    cv2.imwrite('/tmp/yeni/' + dosya, net, [cv2.IMWRITE_JPEG_QUALITY, 90, cv2.IMWRITE_JPEG_OPTIMIZE, 1])
    satir.append('\t'.join([dosya, baslik, '', '', 'ChatGPT (YZ) + Real-ESRGAN']))
    print(dosya, net.shape, os.path.getsize('/tmp/yeni/' + dosya) // 1024, 'KB', flush=True)
assert len(satir) > 40, 'çok az görsel'
for f in glob.glob(HEDEF + '/*.jpg'): os.remove(f)
for f in glob.glob('/tmp/yeni/*.jpg'): os.replace(f, os.path.join(HEDEF, os.path.basename(f)))
open(HEDEF + '/kaynaklar.tsv', 'w', encoding='utf-8').write('\n'.join(satir) + '\n')
fs = sorted(glob.glob(HEDEF + '/*.jpg')); W, H = 216, 324; cols = 9; rows = (len(fs) + cols - 1) // cols
m = np.full((H * rows, W * cols, 3), 255, np.uint8)
for i, f in enumerate(fs):
    m[(i // cols) * H:(i // cols + 1) * H, (i % cols) * W:(i % cols + 1) * W] = cv2.resize(cv2.imread(f), (W, H), interpolation=cv2.INTER_AREA)
os.makedirs('out', exist_ok=True); cv2.imwrite('out/yz_kolaj.jpg', m, [cv2.IMWRITE_JPEG_QUALITY, 85])
