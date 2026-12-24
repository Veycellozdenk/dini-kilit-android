# Emülatör testlerinin ortak işlevleri.
P=com.bizozdenkiz.dinikilit; A=$P/com.bizozdenkiz.kilit.MainActivity; PR=/data/data/$P/shared_prefs
kapat(){ adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS >/dev/null; }
cek(){ adb exec-out screencap -p > "$1.png"; echo "resim $1"; }
ac(){ adb shell am start -S -n $A "$@" >/dev/null; sleep 6; }
dok(){ bash .github/dokun.sh "$1" | head -3 | sed "s/^/[$1] /"; sleep "${2:-2}"; }
var(){ adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb shell cat /sdcard/u.xml | grep -qiE "(text|content-desc)=\"$1\""; }
kay(){ adb shell input swipe 600 1900 600 "${1:-900}" 500; sleep 1.5; }
# Yazı görünene kadar aşağı kaydırıp dokunur
ara(){ for _ in 1 2 3 4 5 6 7 8 9 10; do if var "$1"; then dok "$1" "${2:-2}"; return; fi; kay 1100; done; echo "HATA bulunamadi: $1"; }
ayar(){ adb shell cat $PR/kilit.xml | tr -d '\r' | grep -oE "name=\"$1\"[^/]*" | tail -1; }
yer(){ adb shell cat $PR/vakit.xml | tr -d '\r' | grep -oE 'name="yerAd">[^<]*'; }
kimlik(){ adb shell dumpsys wallpaper | tr -d '\r' | grep -oE 'mId=[0-9]+' | tr '\n' ' '; }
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
