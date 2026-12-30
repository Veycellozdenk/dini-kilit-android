import json,csv,sys,unicodedata
K=sys.argv[1]; out=sys.argv[2]
def n(s):
    s=s.replace('İ','i').replace('I','i').lower().replace('ı','i')
    return ''.join(c for c in unicodedata.normalize('NFD',s) if c.isalpha() and c.isascii())
s=json.load(open(K+'/tools/diyanet_snapshot/sehirler_2.json'))
ov={r['adm2_pcode']:(r['diyanet_province'],r['diyanet_district']) for r in csv.DictReader(open(K+'/tools/diyanet_locations/overrides.csv'))}
D={}
for x in s: D[n(x['SehirAdi'])]=(x,json.load(open(f"{K}/tools/diyanet_snapshot/ilceler/{x['SehirID']}.json")))
def duz(a): return a.replace('i\u0307','\0').replace('i','ı').replace('\0','i')
def bas(a):
    a=a.replace('İ','i').replace('I','ı').lower(); return ' '.join({'i':'İ','ı':'I'}.get(w[0],w[0].upper())+w[1:] for w in a.split())
OZEL={'Sarkışla':'Şarkışla','Gazi Osmanpaşa':'Gaziosmanpaşa','Oniki Şubat':'Onikişubat'}
def ad(x,r): a=duz(r['adm2_tr']); return bas(x['SehirAdi']) if n(a)==n(x['SehirAdi']) else OZEL.get(a,a)
rows=[];used=set();merkez=[]
for r in csv.DictReader(open(K+'/tools/diyanet_locations/district_coordinates.csv')):
    x,L=D[n(r['adm1_tr'])]
    m=None
    if r['adm2_pcode'] in ov: m=[i for i in L if i['IlceAdi']==ov[r['adm2_pcode']][1]]
    else: m=[i for i in L if n(i['IlceAdi'])==n(r['adm2_tr'])]
    if not m:
        m=[i for i in L if i['IlceAdi']==x['SehirAdi']]; merkez.append(r['adm1_tr']+'/'+r['adm2_tr'])
    assert len(m)==1,(r,m)
    m=m[0]; used.add(m['IlceID'])
    rows.append([bas(x['SehirAdi']),ad(x,r),r['lat'],r['lon'],x['SehirAdi'],x['SehirID'],m['IlceAdi'],m['IlceID']])
# merkez ilçesi listede ayrı satırı olmayan (sınır verisinde karşılığı bulunmayan) Diyanet kayıtları
for x,L in D.values():
    for i in L:
        if i['IlceID'] not in used: rows.append(['','','','',x['SehirAdi'],x['SehirID'],i['IlceAdi'],i['IlceID']]); print('koordinatsiz',x['SehirAdi'],i['IlceAdi'])
# Çıktı: "#İl<TAB>merkez kaydı" satırı, altında "ilçe, enlem, boylam, Diyanet kaydı (boşsa merkez kaydı), Diyanet adı (farklıysa)"
buyuk=lambda a: a.replace('i','İ').replace('ı','I').upper()
with open(out,'w') as f:
    for x,L in sorted(D.values(),key=lambda v:n(v[0]['SehirAdi'])):
        il=x['SehirAdi']; assert buyuk(bas(il))==il
        m=[i['IlceID'] for i in L if i['IlceAdi']==il]; assert len(m)==1
        f.write('#'+bas(il)+'\t'+m[0]+'\n')
        for r in sorted((r for r in rows if r[4]==il and r[1]),key=lambda r:r[7]):
            s_=[r[1],'%.3f'%float(r[2]),'%.3f'%float(r[3])]
            if r[7]!=m[0]:
                s_.append(r[7])
                if n(r[6])!=n(r[1]): s_.append(r[6])
            f.write('\t'.join(s_)+'\n')
print(len(rows),len(used),len(merkez))
