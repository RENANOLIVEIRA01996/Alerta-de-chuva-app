import urllib.request as u,re,datetime as dt,io,h5py,struct,zlib,random,collections
B='https://noaa-goes19.s3.amazonaws.com/'
def l(n): p=f"GLM-L2-LCFA/{n:%Y}/{n.timetuple().tm_yday:03d}/{n:%H}/"; return re.findall(r'<Key>([^<]+)</Key>',u.urlopen(B+'?list-type=2&prefix='+p).read().decode())
n=dt.datetime.now(dt.timezone.utc);seen=collections.Counter()
ks=[random.choice(l(n-dt.timedelta(hours=h))) for h in range(0,72,4)]+l(n-dt.timedelta(minutes=5))[-4:]
for j,k in enumerate(ks):
    b=u.urlopen(B+k).read();f=h5py.File(io.BytesIO(b),'r')
    own={}
    def vis(nm,d):
        if isinstance(d,h5py.Dataset) and d.chunks:
            for i in range(d.id.get_num_chunks()): own[d.id.get_chunk_info(i).byte_offset]=nm
    f.visititems(vis)
    trees={}
    i=b.find(b'TREE')
    while i>=0:
        if b[i+4]==1 and b[i+5]==0 and struct.unpack('<H',b[i+6:i+8])[0]: trees[own.get(struct.unpack_from('<Q',b,i+24+8+8*(2))[0]) or own.get(struct.unpack_from('<Q',b,i+48)[0]) or '?']=(i,struct.unpack('<H',b[i+6:i+8])[0])
        i=b.find(b'TREE',i+1)
    la,lo=f['flash_lat'],f['flash_lon']
    print('RES',k[-50:-34],len(b),la.shape,la.dtype,'lat',trees.get('flash_lat'),'lon',trees.get('flash_lon'),'em139625',[x for x,v in trees.items() if v[0]==139625],'em120761',[x for x,v in trees.items() if v[0]==120761],[round(float(x),2) for x in la[:3]],[round(float(x),2) for x in lo[:3]])
    if j==0: print('RES todos',trees)
