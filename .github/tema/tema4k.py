# Şablon parçalarını (sablon.py çıktısı) Real-ESRGAN x2 ile netleştirip 1440 px genişliğe getirir, assets/tema'ya koyar.
import glob, os, sys
import cv2, numpy as np
from basicsr.archs.rrdbnet_arch import RRDBNet
from realesrgan import RealESRGANer
G, C = sys.argv[1], sys.argv[2]; os.makedirs(C, exist_ok=True)
for f in glob.glob(C + '/t*.*'): os.remove(f)
m2 = RealESRGANer(scale=2, model_path='/tmp/w/RealESRGAN_x2plus.pth', model=RRDBNet(num_in_ch=3, num_out_ch=3, num_feat=64, num_block=23, num_grow_ch=32, scale=2), tile=384, tile_pad=12, half=False)
SOLMA = [8, 15, 13, 9, 16]     # alt menü görselinin üstünde sayfaya karışan satırlar
for n in range(5):
    k = 1440 / cv2.imread(f'{G}/t{n}.png').shape[1]
    def boyut(im, inter): h, w = im.shape[:2]; return lambda x: cv2.resize(x, (round(w * k), round(h * k)), interpolation=inter)
    for f in sorted(glob.glob(f'{G}/t{n}*.png')):
        ad = os.path.basename(f)[:-4]; im = cv2.imread(f, cv2.IMREAD_UNCHANGED)
        if im.ndim == 2:        # simge maskesi: beyaz + saydamlık
            a = boyut(im, cv2.INTER_CUBIC)(im); o = np.dstack([np.full(a.shape + (3,), 255, np.uint8), a]); cv2.imwrite(f'{C}/{ad}.webp', o, [cv2.IMWRITE_WEBP_QUALITY, 101]); continue
        net, _ = m2.enhance(im[..., :3], outscale=2); net = boyut(im, cv2.INTER_AREA)(net)
        if im.shape[2] == 4: a = boyut(im, cv2.INTER_CUBIC)(im[..., 3])
        elif ad.endswith('_nav'):
            a = np.full(net.shape[:2], 255, np.uint8); s = round(SOLMA[n] * k); a[:s] = (np.linspace(0, 1, s)[:, None] * 255).astype(np.uint8)
        else: cv2.imwrite(f'{C}/{ad}.jpg', net, [cv2.IMWRITE_JPEG_QUALITY, 90, cv2.IMWRITE_JPEG_OPTIMIZE, 1]); print(ad, net.shape, flush=True); continue
        cv2.imwrite(f'{C}/{ad}.webp', np.dstack([net, a]), [cv2.IMWRITE_WEBP_QUALITY, 92]); print(ad, net.shape, flush=True)
