import json,urllib.request as u,io,math
from PIL import Image
g=lambda x:u.urlopen(u.Request(x,headers={'User-Agent':'teste'}),timeout=30).read()
j=json.loads(g('https://api.rainviewer.com/public/weather-maps.json'));f=j['radar']['past'][-1]['path']
def ch(p):
    r,gg,b,a=p
    return a>=120 and ((b>r+40 and r<120) or (r>180 and (b<60 or gg<140)))
import collections,sys
for tx,ty in [(47,72),(46,72),(47,71),(46,73),(48,71),(45,73),(34,50),(33,50),(35,49),(66,44),(67,44),(104,60),(32,51)]:
    im=Image.open(io.BytesIO(g(f"{j['host']}{f}/256/7/{tx}/{ty}/2/1_1.png"))).convert('RGBA');px=im.load()
    n=sum(ch(px[x,y]) for x in range(256) for y in range(256))
    print(tx,ty,'chuva px',n,collections.Counter(im.getdata()).most_common(6),file=sys.stderr)
    for y in range(10,246):
        for x in range(10,246):
            if len(sys.argv)>1 and any(ch(px[X,Y]) and px[X,Y][0]>180 for X in range(max(0,x-16),min(256,x+17)) for Y in range(max(0,y-16),min(256,y+17))): continue
            if all(ch(px[x+i,y+k]) for i in range(-2,3) for k in range(-2,3)):
                N=256*128;XX=tx*256+x+.5;YY=ty*256+y+.5
                print(round(math.degrees(math.atan(math.sinh(math.pi*(1-2*YY/N)))),4),round(XX/N*360-180,4));raise SystemExit
