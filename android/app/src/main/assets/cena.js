'use strict';
/* Cena 3D: paisagem renderizada, nuvem que anda conforme a distância do radar e chuva animada. */
const Cena=(()=>{
  const AR=1080/1911, T=[[1,0.456,0.4816,0.6787,10.731],[2,0.4576,0.47,0.6599,11.138],[3,0.4589,0.4611,0.642,11.472],[5,0.4608,0.4472,0.6146,12.031],[7,0.4623,0.4363,0.5932,12.508],[10,0.4641,0.4233,0.5704,13.136],[15,0.4664,0.4065,0.5379,14.04],[20,0.4682,0.3934,0.5183,14.834],[30,0.4709,0.3737,0.5016,16.224],[40,0.473,0.3589,0.4747,17.444],[60,0.4759,0.3375,0.4307,19.58],[80,0.478,0.3222,0.4009,21.456]], ROT={"1":[0.4978,0.7745],"2":[0.4903,0.7453],"3":[0.5041,0.7207],"4":[0.5142,0.7001],"5":[0.553,0.6844],"6":[0.6044,0.6724],"7":[0.5753,0.6608],"8":[0.6669,0.6502],"9":[0.6699,0.6387],"10":[0.686,0.632],"11":[0.7023,0.6258],"12":[0.4514,0.6179],"13":[0.4832,0.6072],"14":[0.4826,0.599],"15":[0.4551,0.5936],"16":[0.4816,0.5877],"17":[0.5189,0.5823],"18":[0.4418,0.5772],"19":[0.4404,0.5693],"20":[0.4189,0.5662],"21":[0.531,0.5608],"22":[0.5422,0.554],"23":[0.543,0.5478],"24":[0.5109,0.5422],"25":[0.5111,0.536],"26":[0.5,0.533],"27":[0.4771,0.5313],"28":[0.4768,0.5276],"29":[0.4765,0.5235],"30":[0.4762,0.5199],"31":[0.5241,0.5153],"32":[0.5244,0.5118],"33":[0.5123,0.5111],"34":[0.5125,0.5096],"35":[0.5126,0.5077]}, CX={"x": 0.0713, "y": 0.2004, "w": 0.7667, "h": 0.2376};
  const q=i=>document.getElementById(i), mundo=q('mundo'), cena=q('cena'), nuvem=q('nuvem'), cv=q('chuva'), c2=cv.getContext('2d');
  let W=0,H=0,km=null,alvo=null,ligada=false,raf=0,ult=0,gotas=[],est=null,limite=5,tudoChove=false;
  const quieto=matchMedia('(prefers-reduced-motion: reduce)');
  const em=k=>{ k=Math.max(T[0][0],Math.min(T[T.length-1][0],k)); let i=1; while(i<T.length-1&&T[i][0]<k) i++; const a=T[i-1],b=T[i],f=(k-a[0])/(b[0]-a[0]); return a.map((v,j)=>v+(b[j]-v)*f); };
  const REF=em(12);
  function medir(){
    const w=cena.clientWidth,h=cena.clientHeight; if(!w||!h) return; W=w; H=w/AR; if(H<h){ H=h; W=h*AR; }
    const top=Math.max(h-H,Math.min(0,h-.895*H)); mundo.style.cssText=`width:${W}px;height:${H}px;margin-left:${-W/2}px;top:${top}px`;
    const d=Math.min(2,devicePixelRatio||1); cv.width=W*d; cv.height=H*d; c2.setTransform(d,0,0,d,0,0); rotulos(); por();
  }
  function rotulos(){
    const s=q('rotulos'), r=ROT[limite]; s.setAttribute('viewBox',`0 0 ${W} ${H}`); let o='';
    for(const [n,x,y] of [[20,.24,.571],[10,.29,.628]]) if(Math.abs(n-limite)>2) o+=`<text x="${x*W}" y="${y*H}">${n} km</text>`;
    if(r) o+=`<text x="${r[0]*W}" y="${r[1]*H-7}" fill="#FFC400">${limite} km</text>`; s.innerHTML=o;
  }
  function por(){
    if(km==null||!W) return; const p=em(km), s=REF[4]/p[4], w=CX.w*W*s, h=CX.h*H*s;
    // ponto de apoio: centro da base da nuvem
    const x=p[1]*W-(REF[1]-CX.x)*W*s, y=p[2]*H-(REF[2]-CX.y)*H*s; nuvem.style.width=w+'px'; nuvem.style.height=h+'px'; nuvem.style.transform=`translate(${x}px,${y}px)`; est={x:p[1]*W,cima:p[2]*H,chao:p[3]*H,larg:CX.w*W*s*.72};
  }
  function quadro(t){
    raf=0; if(!ligada) return; const dt=Math.min(50,t-ult); ult=t;
    if(alvo!=null&&km!=null&&Math.abs(alvo-km)>.05){ km+=(alvo-km)*Math.min(1,dt/700); por(); }
    c2.clearRect(0,0,W,H);
    const cai=(alvo!=null&&est)||tudoChove;
    if(cai){
      const n=tudoChove?260:180; while(gotas.length<n) gotas.push({x:Math.random(),p:Math.random(),v:.9+Math.random()*.6,z:Math.random()}); gotas.length=n;
      c2.lineCap='round'; c2.beginPath();
      for(const g of gotas){ g.p+=dt/1000*g.v*(tudoChove?1.5:1.25); if(g.p>1){ g.p%=1; g.x=Math.random(); }
        let x,y0,y1,l; if(tudoChove){ x=g.x*W*1.15; y0=.38*H; y1=(.62+.36*g.z)*H; l=16+14*g.z; } else { x=est.x+(g.x-.5)*est.larg; y0=est.cima-4; y1=est.chao+(g.z-.5)*est.larg*.14; l=est.larg*.07; }
        const y=y0+(y1-y0)*g.p; c2.moveTo(x-(y-y0)*.1,y); c2.lineTo(x-(y-y0)*.1-l*.12,Math.min(y1,y+l)); }
      c2.strokeStyle='rgba(222,234,255,.75)'; c2.lineWidth=tudoChove?1.5:1.2; c2.stroke();
    }
    if(!quieto.matches&&(cai||Math.abs((alvo??0)-(km??0))>.05)) raf=requestAnimationFrame(quadro);
  }
  const andar=()=>{ if(ligada&&!raf){ ult=performance.now(); raf=requestAnimationFrame(quadro); } };
  new ResizeObserver(()=>{medir(); andar();}).observe(cena);
  return {
    ativa(v){ ligada=v; if(!v&&raf){ cancelAnimationFrame(raf); raf=0; } andar(); },
    mostrar(s,lim,noite,cobertura){
      if(lim!==limite||!q('anel').src){ limite=lim; q('anel').src=`anel${lim}.webp`; if(W) rotulos(); }
      const perto=s.modo==='longe'||s.modo==='aqui', temporal=perto&&s.forte&&s.real<=Math.max(lim,2);
      const f=temporal?'alerta':noite?'noite':perto||cobertura>70?'cinza':'limpo', i=q('f_'+f); if(!i.src) i.src=f+'.webp';
      for(const x of ['limpo','cinza','noite','alerta']) q('f_'+x).classList.toggle('on',x===f);
      tudoChove=s.modo==='aqui'||temporal; const nv=perto&&!temporal; alvo=nv?s.real:null; if(nv&&km==null) km=Math.min(80,s.real+25);
      if(nv&&quieto.matches) km=s.real; por(); nuvem.style.opacity=nv?1:0; nuvem.style.filter=noite?'brightness(.42) saturate(1.2)':s.forte?'brightness(.72)':'none'; andar();
    }
  };
})();
