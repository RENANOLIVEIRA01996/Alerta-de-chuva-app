# lugar com mais raios agora e conferencia do formato em arquivos dos ultimos 3 dias
import urllib.request as u,re,datetime as dt,struct,zlib,random,collections,sys
B='https://noaa-goes19.s3.amazonaws.com/'
def l(n): p=f"GLM-L2-LCFA/{n:%Y}/{n.timetuple().tm_yday:03d}/{n:%H}/"; return re.findall(r'<Key>([^<]+)</Key>',u.urlopen(B+'?list-type=2&prefix='+p).read().decode())
def r(k,a,n): return u.urlopen(u.Request(B+k,headers={'Range':f'bytes={a}-{a+n-1}'})).read()
def v(k,a):
    t=r(k,a,2096); assert t[:4]==b'TREE' and t[4]==1 and t[5]==0; o=[]
    for i in range(struct.unpack('<H',t[6:8])[0]):
        s,=struct.unpack_from('<I',t,24+i*32); e,=struct.unpack_from('<Q',t,48+i*32); d=zlib.decompress(r(k,e,s)); o+=struct.unpack('<2048f',bytes(d[g*2048+x] for x in range(2048) for g in range(4)))
    return o
n=dt.datetime.now(dt.timezone.utc); ok=0; ru=[]
for h in range(1,73,3):
    k=random.choice(l(n-dt.timedelta(hours=h)))
    try:
        a,o=v(k,139625),v(k,120761); assert max(abs(x) for x in a if x<1e30)<67 and any(-160<x<10 for x in o); ok+=1
    except Exception as e: ru.append((k[-60:],repr(e)[:60]))
print('formato ok em',ok,'de 24',ru,file=sys.stderr)
c=collections.Counter()
for k in (l(n-dt.timedelta(minutes=5)))[-6:]:
    for a,o in zip(v(k,139625),v(k,120761)):
        if abs(a)<60 and -120<o<-30: c[round(a*10)/10,round(o*10)/10]+=1
(a,o),q=c.most_common(1)[0]; print(q,'raios no ponto',file=sys.stderr); print(a,o)
