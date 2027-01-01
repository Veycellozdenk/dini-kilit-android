#!/bin/bash
# Geri/ana ekran/son uygulamalar tuşlu gezinme, 5 sütunlu widget'lar ve kaldırılan Cumhuriyet teması
. .github/ortak.sh
gez(){ adb shell cmd overlay enable-exclusive --category com.android.internal.systemui.navbar.$1; sleep 6; }
# Sayfa başında yalnız alt menünün yazılarına, sayfa sonunda ve düzenleyicide bütün yazılara bakılır: tuş çubuğunun alanına girmemeliler
alt(){ adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb shell cat /sdcard/u.xml > /tmp/u.xml; python3 - "$1" "$2" "$PAY" <<'PY'
import sys,re,xml.etree.ElementTree as E
ad,boy,pay=sys.argv[1],int(sys.argv[2]),int(sys.argv[3]); sinir=boy-pay; yalniz_menu=not re.search('son|duzenleyici',ad); MENU={'Ana','Görseller','Görsel','Ayet/Hadis','Ayetler','Ayet','Vakitler','Vakit','Ayarlar','Ayar'}
try: k=E.parse('/tmp/u.xml').getroot()
except Exception: print('HATA dump',ad); sys.exit()
kotu=[]; enalt=0
for e in k.iter('node'):
    y=e.get('text') or e.get('content-desc')
    if not y or 'dinikilit' not in e.get('package',''): continue
    a,b,c,d=map(int,re.findall(r'\d+',e.get('bounds')))
    if yalniz_menu and (y not in MENU or b<boy*.8): continue
    if b<boy and (b+d)/2>120: enalt=max(enalt,d)
    if d>sinir+(24 if y in MENU else 2) and b<boy: kotu.append((y[:22],b,d))
print(('HATA tuslarin altinda' if kotu else 'tamam'),ad,'sinir',sinir,'en alt yazi',enalt,kotu[:4])
PY
}
# Ekran artık değişmeyene kadar aşağı kaydırır (uzun listeler 12 kaydırmada bitmiyor)
sonaKay(){ local on= h; for _ in $(seq 15); do adb shell 'for i in 1 2 3 4 5 6 7 8; do input swipe 600 2000 600 500 90; done'; sleep 1.5; adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; h=$(adb shell md5sum /sdcard/u.xml); [ "$h" = "$on" ] && return; on=$h; done; echo "HATA liste sonu bulunamadi"; }
pay(){ adb shell dumpsys window | tr -d '\r' | grep -m1 -oE 'type=navigationBars frame=\[[0-9,]+\]\[[0-9,]+\]'; }
adb shell pm grant $P android.permission.POST_NOTIFICATIONS; adb shell wm size 1220x2712; adb shell wm density 480; sleep 4
adb shell getprop ro.build.version.sdk
for gz in threebutton gestural; do gez $gz; echo "== $gz"; pay
  PAY=$(pay | python3 -c "import re,sys; m=re.findall(r'\d+',sys.stdin.read()); print(int(m[3])-int(m[1]) if len(m)==4 else 0)"); echo "pay $PAY"
  for u in 5 6 7 8 9 10 0 1 2 3; do ac --ei uiTema $u --ei sayfa 0; cek n_${gz}_$u; alt "$gz tema$u ana" 2712; done
  [ $gz = gestural ] && continue
  for s in 1 2 3 4 5 7 8 9 10; do for u in 5 0; do ac --ei uiTema $u --ei sayfa $s; sonaKay; cek n_s${s}_$u; [ $s = 1 ] || alt "$gz tema$u sayfa$s son" 2712; done; done
  ac --ei uiTema 5 --ei sayfa 0 --ei secGorsel 5 --ez duzenle true; sleep 3; cek n_duzenleyici; alt "$gz duzenleyici" 2712; dok "Kaydet" 3; cek n_duzenleyici_kaydet; dok "Ayarlar" 3; cek n_menu_dokunma
  adb shell wm size 720x1600; adb shell wm density 320; sleep 4; for u in 5 0 1; do ac --ei uiTema $u --ei sayfa 0; cek n_kucuk$u; PAY=$((PAY*2/3)) alt "$gz kucuk tema$u" 1600; done; ac --ei uiTema 5 --ei sayfa 0 --ei secGorsel 5 --ez duzenle true; sleep 3; cek n_kucuk_duzen; PAY=$((PAY*2/3)) alt "$gz kucuk duzenleyici" 1600
  adb shell wm size 1220x2712; adb shell wm density 480; sleep 4
done
[ "$1" = kisa ] && { cokme tus; exit; }
# 5 sütunlu widget'lar: canlı görünüm, ayet, iki palet ve ana ekrana ekleme
for wb in 5x1 5x2 5x3 5x4 4x1; do ac --ei uiTema 5 --ei sayfa 9; ara "$wb" 2; adb shell input swipe 600 900 600 2300 300; sleep 1; cek w_$wb; done
ac --ei sayfa 9; ara "Ayet / hadis" 2; ara "5x1" 2; adb shell input swipe 600 900 600 2300 300; sleep 1; cek w_soz51
adb shell input keyevent 3; sleep 2
for wb in 5x1 5x2 5x3; do ac --ei sayfa 9; ara "$wb" 2; ara "Ana ekrana ekle" 5; cek w_ekle_$wb; dok "Add to home screen" 4; done
adb shell dumpsys appwidget | tr -d '\r' | grep -E "provider=.*Genis|OPTION|appWidgetM" | sort | uniq | head -20
adb shell input keyevent 3; sleep 4; cek w_ev1; adb shell input swipe 1100 1300 100 1300 200; sleep 2; cek w_ev2; adb shell input swipe 1100 1300 100 1300 200; sleep 2; cek w_ev3
ac --ei sayfa 9; for _ in 1 2 3 4 5 6; do kay 700; done; cek w_ekliler
# Cumhuriyet seçiliyken güncelleyen telefon: Sedef Bahçesi'ne geçmeli, önceki kart dönmeli
ac --ei uiTema 5 --ei vkStil 17 --ei sayfa 0; ac --ei uiTema 4 --ei sayfa 0; adb shell am force-stop $P; adb shell "sed -i 's/name=\"ui\" value=\"[0-9]*\"/name=\"ui\" value=\"4\"/; s/name=\"vkStil\" value=\"[0-9]*\"/name=\"vkStil\" value=\"10\"/' $PR/kilit.xml"; echo "once: $(ayar ui) $(ayar vkStil) $(ayar vkOnceStil)"
ac --ei sayfa 3; echo "sonra (ui 5, vkStil 17 olmali): $(ayar ui) $(ayar vkStil)"; cek c_ayar; var "Cumhuriyet" && echo "HATA Cumhuriyet gorunuyor"; adb shell input swipe 200 620 1000 620 300; adb shell input swipe 200 620 1000 620 300; sleep 1; cek c_ayar_bas; var "Cumhuriyet" && echo "HATA Cumhuriyet gorunuyor"; dok "Açık Cam" 5; echo "$(ayar ui) $(ayar vkStil)"; ac --ei sayfa 3; adb shell input swipe 1000 620 300 620 400; sleep 2; dok "Sedef Bahçesi" 5; echo "$(ayar ui) $(ayar vkStil)"
ac --ei sayfa 10; ara ".*Takvim" 3; ayar vkStil; cek c_takvim; ara ".*Mozaik" 3; ayar vkStil; cek c_mozaik; ac --ei vkStil 0 --ei sayfa 0
cokme tus; adb logcat -d | grep -A20 "FATAL EXCEPTION" | head -60
