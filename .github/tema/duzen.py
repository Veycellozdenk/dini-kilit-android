"""Tema yerleşimleri: assets/tema/duzen.json üretir. Yazı boyu, şablondaki örnek yazının genişliğinden bulunur."""
import json, sys
from PIL import ImageFont
F=sys.argv[1]
def font(b,w):
    f=ImageFont.truetype(F,1000); f.set_variation_by_axes([w,min(60,max(8,b*.5))]); return f
def boy(ornek,gen,w=600):
    b=40.
    for _ in range(4): b=gen*1000/font(b,w).getlength(ornek)
    return round(b,1)
import runpy
T=[
 dict(W=941,renk='12382A',sec='12382A',ik='8A6320',iks='2F5238',menu='33443A',menus='F7EFD9',zemin='EFE9DF',
  baslik=(472,99,291),konum=(486,152,223),ad=(258,325,232,'c','F6EFDC',330),saat=(258,398,109,'c','123D2A',150),kalan=(258,557,165,'F6EFDC'),tum=(248,685,148,'F6EFDC'),sure=(509,1265,200,'c','12382A'),
  nx=[119,266,410,549,697,844],ns=(77,822),ts=(86,858),hiza='c',hucre=[(47,748,192,895),(194,748,339,895),(338,748,483,895),(475,748,620,895),(625,748,770,895),(752,748,897,895)],
  halka=(258.5,552,98,'E8C98A')),
 dict(W=941,renk='4A1030',sec='FBEFEA',ik='A9684A',iks='F3DCD0',menu='5B1F38',menus='FDF0EE',zemin='EFCFD0',
  baslik=(471,110,338),konum=(486,160,228),ad=(313,546,210,'c','4A1030',290),saat=(313,613,104,'c','4A1030',150),kalan=(662,553,170,'4A1030'),tum=(662,614,165,'4A1030'),sure=(472,1273,200,'c','4A1030'),
  cx=[159,466,765],ry=[(725,766),(860,900)],o=('İmsak',88,96),hucre=[(26,690,318,806),(335,690,616,806),(633,690,917,806),(26,823,318,941),(335,823,616,941),(633,823,917,941)],halka=None),
 dict(W=941,renk='0F2C38',sec='0F2C38',ik='C08A2E',iks='FDF6E3',menu='12323D',menus='FFF8E8',zemin='CFE6EC',
  baslik=(475,99,309),konum=(488,158,197),ad=(317,530,194,'c','0F2C38',210),saat=(322,592,132,'c','0F2C38',180),kalan=(645,567,168,'0F2C38'),tum=(316,650,159,'0F2C38'),sure=(468,1258,200,'c','0F2C38'),
  cx=[167,463,765],ry=[(746,783),(857,897)],o=('İmsak',77,103),hucre=[(35,716,322,826),(328,716,618,826),(624,716,910,826),(35,832,322,937),(328,832,618,937),(624,832,910,937)],halka=None,centik=(644.5,555,107,123,'1F6A7A','C08A2E')),
 dict(W=941,renk='2B391B',sec='FFF8EA',ik='8A4B22',iks='FFF8EA',menu='4A3A28',menus='FFF8EA',zemin='F2E0C8',
  baslik=(469,137,315),konum=(486,191,226),ad=(116,337,257,'l','2B391B',400),saat=(116,424,210,'l','2B391B',300),kalan=(274,511,162,'FFF8EA'),tum=(210,624,162,'3A2E1C'),sure=(404,1238,210,'l','5F6E34'),
  nx=[120,269,415,552,699,839],ns=(75,757),ts=(80,795),hiza='c',hucre=[(54,682,186,845),(203,682,335,845),(349,682,481,845),(485,682,617,845),(633,682,765,845),(773,682,905,845)],halka=None),
 dict(W=916,renk='2A1A5E',sec='FFFFFF',ik='8F6A3C',iks='FFFFFF',menu='3A3266',menus='FFFFFF',zemin='E3D9F5',
  baslik=(461,124,290),konum=(487,178,191),ad=(247,342,183,'c','2A1A5E',300),saat=(247,412,158,'c','2A1A5E',240),kalan=(273,483,152,'FFFFFF'),tum=(239,543,151,'2A1A5E'),sure=(331,1252,200,'l','545299'),
  cx=[168,457,742],ry=[(647,686),(777,819)],o=('İmsak',87,91),hucre=[(44,612,312,720),(329,612,593,720),(610,612,873,720),(44,742,312,860),(329,742,593,860),(610,742,873,860)],halka=None),
]
S=runpy.run_path(sys.argv[2],run_name='x')['T']
O=[]
for n,(t,s) in enumerate(zip(T,S)):
    y=[]
    def e(k,x,yy,b,w,h,r,m): y.append(dict(k=k,x=x,y=yy,b=b,w=w,h=h,r=r,m=m))
    x,a,g=t['baslik']; e('baslik',x,a,boy('Huzur Kilit',g,700),700,'c',t['renk'],430)
    x,a,g=t['konum']; e('konum',x-12,a,boy('Bursa · Osmangazi',g,500),500,'c',t['renk'],205)
    x,a,g,h,r,m=t['ad']; e('ad',x,a,boy('İkindi',g,700),700,h,r,m)
    x,a,g,h,r,m=t['saat']; e('saat',x,a,boy('15:30',g,600),600,h,r,m)
    x,a,g,r=t['kalan']; e('kalan',x,a,boy('01:24:00',g,600),600,'c',r,g*1.05)
    x,a,g,r=t['tum']; e('tum',x,a,boy('Örnek vakitler',g,500),500,'c',r,g*1.05)
    x,a,g,h,r=t['sure']; e('sure',x,a,25,600,h,r,g)
    if 'nx' in t:
        b1=boy('İkindi',t['ns'][0],600); b2=boy('15:30',t['ts'][0],600)
        v=[dict(x=c,ya=t['ns'][1],ys=t['ts'][1]) for c in t['nx']]; hz='c'
    else:
        b1=boy(t['o'][0],t['o'][1],600); b2=boy('06:40',t['o'][2],600); hz='l'
        v=[dict(x=t['cx'][i%3],ya=t['ry'][i//3][0],ys=t['ry'][i//3][1]) for i in range(6)]
    for i,q in enumerate(v): q['h']=t['hucre'][i]; q['i']=s['ik'][i]
    d=dict(W=t['W'],H=s['nav'],renk=t['renk'],sec=t['sec'],ik=t['ik'],iks=t['iks'],menu=t['menu'],menus=t['menus'],zemin=t['zemin'],yazi=y,vakit=v,bAd=b1,bSaat=b2,hiza=hz,
      yama=s['hucre'],halka=t['halka'],centik=t.get('centik'),nx=s['nx'],nu=s['ni'][0]-s['nav'],na=s['ni'][1]-s['nav'],nl=(s['nl'][0]+s['nl'][1])/2-s['nav'],nv=[s['ns'][0],s['ns'][1]-s['nav']],kabe=s['kabe'])
    O.append(d)
D=[ # dokunma alanları: ayar, kıble, zikir, widget, kur'an, kilit, vakitler
 [(800,60,920,160),(30,918,312,1148),(335,918,612,1148),(636,918,914,1148),(28,1172,914,1318),(28,1338,914,1508),(8,185,934,900)],
 [(840,40,941,135),(30,960,320,1156),(335,960,616,1156),(633,960,917,1156),(24,1180,916,1332),(26,1352,916,1518),(20,385,917,945)],
 [(850,45,935,135),(38,963,320,1150),(335,963,612,1150),(625,963,908,1150),(18,1162,922,1316),(18,1330,922,1508),(15,418,925,945)],
 [(830,60,920,150),(24,876,310,1114),(328,876,616,1114),(634,876,920,1114),(20,1134,922,1313),(20,1333,922,1527),(5,220,937,855)],
 [(805,80,890,165),(50,890,310,1138),(328,890,588,1138),(605,890,866,1138),(23,1152,890,1312),(23,1333,890,1547),(23,220,893,882)]]
for d,q in zip(O,D): d['dokun']=q
json.dump(O,open(sys.argv[3],'w'),ensure_ascii=False,separators=(',',':'))
