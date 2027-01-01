# Emülatör testlerinin ortak işlevleri.
P=com.bizozdenkiz.dinikilit; A=$P/com.bizozdenkiz.kilit.MainActivity; PR=/data/data/$P/shared_prefs
kapat(){ adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS >/dev/null; }
cek(){ adb exec-out screencap -p > "$1.png"; echo "resim $1"; }
ac(){ adb shell am start -S -f 0x10008000 -n $A ${SORUK---ez soruKapali true} "$@" >/dev/null; sleep 6; }
dok(){ bash .github/dokun.sh "$1" | head -3 | sed "s/^/[$1] /"; sleep "${2:-2}"; }
var(){ adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb shell cat /sdcard/u.xml | grep -qiE "(text|content-desc)=\"$1\""; }
kay(){ adb shell input swipe 600 1900 600 "${1:-900}" 500; sleep 1.5; }
# Yazı görünene kadar aşağı kaydırıp dokunur
ara(){ for _ in 1 2 3 4 5 6 7 8 9 10 11 12 13 14 15 16; do b=$(merkez "$1"); if [ -n "$b" ]; then echo "[$1] $b"; adb shell input tap $b; sleep "${2:-2}"; return; fi; kay 1200; done; echo "HATA bulunamadi: $1"; }
# Yazının ortası; alt menünün ve durum çubuğunun altında kalanlar sayılmaz
merkez(){ adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb shell cat /sdcard/u.xml > /tmp/u.xml; python3 - "$1" "$(adb shell wm size | tail -1 | grep -oE '[0-9]+$')" <<'PY'
import sys,re,xml.etree.ElementTree as E
try: k=E.parse('/tmp/u.xml').getroot()
except Exception: sys.exit()
for e in k.iter('node'):
    if any(x and re.fullmatch(sys.argv[1],x,re.I|re.S) for x in (e.get('text'),e.get('content-desc'))):
        a,b,c,d=map(int,re.findall(r'\d+',e.get('bounds')))
        if b>120 and (b+d)/2<int(sys.argv[2])*.88: print((a+c)//2,(b+d)//2); break
PY
}
ayar(){ adb shell cat $PR/kilit.xml | tr -d '\r' | grep -oE "name=\"$1\"[^/]*" | tail -1; }
yer(){ adb shell cat $PR/vakit.xml | tr -d '\r' | grep -oE 'name="yerAd">[^<]*'; }
kimlik(){ adb shell dumpsys wallpaper | tr -d '\r' | grep -oE '\bid=[0-9]+' | tr '\n' ' '; }
servis(){ adb shell dumpsys activity services $P | grep -c "ServiceRecord.*SaatServisi"; }
durum(){ echo "$1 | $(adb shell date +%H:%M:%S) | servis=$(servis) kimlik=$(kimlik) | $(ayar baskasiAldi) $(ayar yaziliyor) $(ayar sonBasim) | $(yer)"; }
kapa(){ adb shell input keyevent 223; sleep 2; }
yak(){ adb shell input keyevent 224; }
cokme(){ echo "cokme sayisi ($1): $(adb logcat -d | grep -c 'FATAL EXCEPTION')"; }
# Bugünkü vakitlerden i. sıradakinin (0 imsak … 5 yatsı) $2 saniye öncesine saati alır
saatAl(){ adb shell cat $PR/vakit.xml > /tmp/v.xml; ms=$(TZ=Europe/Istanbul python3 - "$1" "$2" "$(adb shell date +%s | tr -d '\r')" <<'PY'
import sys,re,html,json,datetime,xml.etree.ElementTree as E
i,once,simdi=int(sys.argv[1]),int(sys.argv[2]),int(sys.argv[3])
v=[e.text for e in E.parse('/tmp/v.xml').getroot() if e.get('name')=='veri'][0]
d=datetime.datetime.fromtimestamp(simdi); t=d.strftime('%d.%m.%Y')
g=[x for x in json.loads(v) if x['t']==t][0]['v'][i]
h,m=map(int,g.split(':')); sys.stderr.write(f'vakit {i} = {g}\n')
print(int(d.replace(hour=h,minute=m,second=0,microsecond=0).timestamp()-once)*1000)
PY
); adb shell cmd alarm set-time "$ms"; sleep 4; adb shell date; }
# Telefonun konumunu (bütün sağlayıcılar) 50 sn boyunca verilen enlem,boylam olarak bildirir. Kabuk kullanıcısıyla çalışır: root'a izin verilmiyor.
kon(){ adb shell su 2000 cmd location providers "$@" 2>&1 | grep -m1 -i exception; }
konumla(){ for _ in $(seq 16); do for s in fused network gps; do kon set-test-provider-location $s --location "$1" --accuracy 20; done; sleep 2; done | sort | uniq -c; }
