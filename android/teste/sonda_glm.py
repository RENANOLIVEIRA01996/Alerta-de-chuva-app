import urllib.request as u,re,datetime as dt,io,h5py
B='https://noaa-goes19.s3.amazonaws.com/'
n=dt.datetime.utcnow()-dt.timedelta(minutes=6);pre=f"GLM-L2-LCFA/{n:%Y}/{n.timetuple().tm_yday:03d}/{n:%H}/"
k=re.findall(r'<Key>([^<]+)</Key>',u.urlopen(B+'?list-type=2&prefix='+pre).read().decode())
class T(io.BytesIO):
    def __init__(s,b): super().__init__(b); s.log=[]
    def read(s,n=-1): s.log.append((s.tell(),n)); return super().read(n)
    def readinto(s,b): s.log.append((s.tell(),len(b))); return super().readinto(b)
print('arquivos',len(k), k[-1] if k else '')
for q in k[-4:]:
    b=u.urlopen(B+q).read();t=T(b);f=h5py.File(t,'r')
    v=[f['flash_lat'],f['flash_lon']]
    for d in v:
        d[()]
        print(d.name,d.shape,d.dtype,d.chunks,d.compression,d.shuffle,'off',d.id.get_offset(),[ (d.id.get_chunk_info(i).byte_offset,d.id.get_chunk_info(i).size) for i in range(d.id.get_num_chunks())],{a:d.attrs[a] for a in ('scale_factor','add_offset','_Unsigned','valid_range') if a in d.attrs})
    print(len(b),'lidos',sum(n for _,n in t.log),t.log)
