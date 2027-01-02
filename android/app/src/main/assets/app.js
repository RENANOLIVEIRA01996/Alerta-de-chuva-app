'use strict';
const $=i=>document.getElementById(i), DADOS='https://raw.githubusercontent.com/RENANOLIVEIRA01996/Alerta-de-chuva-app/dados/';
const QUIETO=matchMedia('(prefers-reduced-motion: reduce)');
let E={}, tela='agora', clima=null, coords=null, cidade='';
const pad=n=>String(n).padStart(2,'0'), hm=d=>pad(d.getHours())+':'+pad(d.getMinutes());
const json=async u=>{const r=await fetch(u,{cache:'no-store'}); if(!r.ok) throw new Error(r.status); return r.json();};
const dist=(a,b,c,d)=>{const q=Math.PI/180,x=Math.sin((c-a)*q/2)**2+Math.cos(a*q)*Math.cos(c*q)*Math.sin((d-b)*q/2)**2;return 12742*Math.asin(Math.sqrt(x));};
const el=(t,c,x)=>{const e=document.createElement(t); if(c) e.className=c; if(x!=null) e.textContent=x; return e;};
const guarda={ler(k){try{return JSON.parse(localStorage.getItem(k));}catch(e){return null;}},por(k,v){try{localStorage.setItem(k,JSON.stringify(v));}catch(e){}}};
function icone(c,noite){ return c>=95?['raio','Tempestade']:c>=51?['chuva','Chuva']:c>=3?['nuvem','Nublado']:c===2||c===1?[noite?'nuvem':'solnuvem',noite?'Poucas nuvens':'Sol com nuvens']:[noite?'lua':'sol',noite?'Céu limpo':'Sol']; }
function img(n,a){const i=el('img'); i.src=(n==='nuvem'?'nuvem_i':n)+'.webp'; i.alt=a; return i;}
function dica(t){const d=$('dica'); d.textContent=t; d.classList.add('on'); clearTimeout(dica.t); dica.t=setTimeout(()=>d.classList.remove('on'),2200);}
const LADOS=['ao norte','a nordeste','a leste','a sudeste','ao sul','a sudoeste','a oeste','a noroeste'];

/* ---------- Estado que vem do vigia ---------- */
function lerEstado(){
  E=JSON.parse(App.estado()); margem(E.topo||28);
  if(!coords||dist(coords.lat,coords.lon,E.lat,E.lon)>.03){ const longe=!coords||!lerEstado.p||dist(lerEstado.p.lat,lerEstado.p.lon,E.lat,E.lon)>1; coords={lat:E.lat,lon:E.lon}; marcar(); if(longe){ lerEstado.p={...coords}; tudo(); nome(); } }
  pintarAgora(); faltas();
}
function margem(n){ document.documentElement.style.setProperty('--topo',Math.max(20,n)+'px'); }
function situacao(){
  const novo=Date.now()-E.tHora<30*60000;
  if(!E.tHora) return {modo:'espera'};
  if(!novo) return {modo:'velho'};
  if(E.tKm>=999) return {modo:'limpo'};
  const forte=E.tForte<=Math.max(E.km,E.tKm+3);
  return {modo:E.tKm<=2?'aqui':'longe',km:Math.max(1,Math.round(E.tKm)),forte,real:E.tKm};
}
function pintarAgora(){
  const s=situacao(), g=$('grande'), f=$('frase'); let t,fr,pal=true;
  const raio=E.tRaio<80?` Raio a ${Math.max(1,Math.round(E.tRaio))} km.`:'';
  if(s.modo==='espera'){t='Conferindo';fr='Olhando o radar da sua região.';}
  else if(s.modo==='velho'){t='Sem dados';fr='Não consegui ver o radar. Confira a internet do celular.';}
  else if(s.modo==='limpo'){t='Sem chuva';fr='Nada em até 80 km de você.';}
  else if(s.modo==='aqui'){t='Chovendo';fr=(s.forte?'Chuva forte':'Chuva')+' na sua localização.'+raio;}
  else{ pal=false; t=s.km; const q=s.forte?'Chuva forte':'Chuva'; fr=E.tVindo&&E.tMin>0&&E.tMin<=90?`${q} vindo para cá, perto das ${hm(new Date(E.tHora+E.tMin*60000))}.`:`${q} ${LADOS[Math.round(E.tDir/45)%8]}, ${s.km<=10?'perto de você':'sem vir para cá'}.`; fr+=raio; }
  const chave=t+pal; if(g.dataset.k!==chave){ g.dataset.k=chave; g.className=pal?'palavra':''; g.textContent=t; if(!pal) g.append(el('small','', 'km')); }
  f.textContent=fr.replace(/(\d+) km/g,'$1\u00a0km'); $('cidade').textContent=cidade||'Sua localização';
  $('mapaT').textContent=s.modo==='longe'?`Chuva a ${s.km} km, ${LADOS[Math.round(E.tDir/45)%8]}`:s.modo==='aqui'?'Chovendo na sua localização':s.modo==='limpo'?'Sem chuva por perto':'Mapa da chuva';
  $('vigia').textContent=(E.ultimaOk&&Date.now()-E.ultimaOk<30*60000?`Vigia ligado, mesmo com o app fechado. Última conferência às ${hm(new Date(E.ultimaOk))}. `:'Vigia ligado, aguardando dados. ')+`O alerta toca com chuva a até ${E.km} km. Versão ${E.versao}.`;
  Cena.mostrar(s, E.km, clima?clima.current.is_day===0:(new Date().getHours()<6||new Date().getHours()>=19), clima?clima.current.cloud_cover:0);
}
const FALTA={atualizar:()=>['Tem versão nova: '+E.nova,'Atualizar'],aviso:()=>['O app precisa de notificações para alertar','Permitir'],local:()=>['Sem localização, uso Tuiuti','Permitir'],sempre:()=>['Para seguir você com o app fechado, permita a localização o tempo todo','Permitir'],bateria:()=>['Para tocar com a tela apagada, libere a bateria','Permitir'],auto:()=>['Ligue o início automático','Abrir'],instalar:()=>['Para atualizar sozinho, permita instalações','Permitir']};
function faltas(){
  const k=(E.falta||[]).join(); if(faltas.k===k) return; faltas.k=k; const b=$('faltas'); b.textContent='';
  const q=(E.falta||[])[0]; if(!q) return;   // um pedido por vez
  const [t,a]=FALTA[q](), x=el('button','falta',t); x.append(el('span','',a)); x.onclick=()=>App.acao(q); b.append(x);
}

/* ---------- Previsão ---------- */
const OM='&current=temperature_2m,apparent_temperature,relative_humidity_2m,precipitation,weather_code,wind_speed_10m,wind_direction_10m,wind_gusts_10m,pressure_msl,cloud_cover,uv_index,is_day&minutely_15=precipitation&hourly=temperature_2m,precipitation_probability,precipitation,weather_code,is_day&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max,precipitation_sum,uv_index_max,sunrise,sunset&forecast_days=7&forecast_minutely_15=12&timezone=auto';
async function previsao(){
  let d=null;
  try{ d=await json(`https://api.open-meteo.com/v1/forecast?latitude=${coords.lat}&longitude=${coords.lon}${OM}`); guarda.por('clima',{t:Date.now(),d}); }
  catch(e){ const v=guarda.ler('clima'); if(v&&Date.now()-v.t<6*3600000) d=v.d; else if(dist(coords.lat,coords.lon,-22.879,-46.796)<40) try{ d=await json(DADOS+'previsao.json?t='+Math.floor(Date.now()/60000)); }catch(x){} }
  if(!d){ if(!clima){ $('duas').textContent='Não consegui baixar a previsão agora. Tento de novo em 5 minutos.'; } return; }
  clima=d; for(const f of [horas,duasHoras,dados,dias,pintarAgora]) try{ f(); }catch(e){ console.error(f.name+': '+e.message); }
}
function horas(){
  const h=clima.hourly,t=h.time.map(x=>new Date(x)); let s=t.findIndex(x=>x>new Date())-1; if(s<0) s=0; const b=$('horas'); b.textContent='';
  for(let i=s;i<s+18&&i<t.length;i++){ const H=t[i].getHours(), n=h.is_day?h.is_day[i]===0:(H<6||H>=19), [ic,a]=icone(h.weather_code[i],n), c=el('div'), p=h.precipitation_probability[i]??0;
    c.append(i===s?'Agora':H+'h',img(ic,a),el('b','',Math.round(h.temperature_2m[i])+'°'),el('i','',p+'%')); b.append(c); }
  $('graus').textContent=Math.round(clima.current.temperature_2m)+'°';
}
function duasHoras(){
  const m=clima.minutely_15,t=m.time.map(x=>new Date(x)); let s=t.findIndex(x=>x>=new Date(Date.now()-9e5)); if(s<0) s=0;
  const v=m.precipitation.slice(s,s+8).map(x=>x||0), mx=Math.max(1,...v), b=$('barras'); b.textContent='';
  v.forEach(x=>{const d=el('div',x>=.1?'m':''); d.style.height=Math.round(x/mx*60)+'px'; b.append(d);});
  $('eixo').textContent=''; $('eixo').append(el('span','','Agora'),el('span','','1 hora'),el('span','','2 horas'));
  const tot=v.reduce((a,x)=>a+x,0), k=v.findIndex(x=>x>=.1);
  $('duas').textContent=k<0?'A previsão não mostra chuva nas próximas 2 horas.':`A previsão mostra ${tot.toFixed(1).replace('.',',')} mm, começando ${k===0?'agora':'perto das '+hm(t[s+k])}.`;
}
function dados(){
  const c=clima.current,d=clima.daily,V=['norte','nordeste','leste','sudeste','sul','sudoeste','oeste','noroeste'],b=$('dados'); b.textContent='';
  const uv=c.uv_index||0;
  for(const [n,v] of [['Sensação',Math.round(c.apparent_temperature)+'°'],['Umidade',c.relative_humidity_2m+'%'],['Vento',`${V[Math.round((c.wind_direction_10m||0)/45)%8]}, ${Math.round(c.wind_speed_10m)} km/h`],['Rajadas',Math.round(c.wind_gusts_10m)+' km/h'],['Índice UV',`${Math.round(uv)}, ${uv<3?'baixo':uv<6?'moderado':uv<8?'alto':uv<11?'muito alto':'extremo'}`],['Chuva hoje',(d.precipitation_sum[0]||0).toFixed(1).replace('.',',')+' mm'],['Pressão',Math.round(c.pressure_msl)+' hPa'],['Sol nasce e se põe',d.sunrise[0].slice(11,16)+' e '+d.sunset[0].slice(11,16)]]){ const r=el('div','dado',n); r.append(el('b','',v)); b.append(r); }
}
function dias(){
  const d=clima.daily,N=['Domingo','Segunda','Terça','Quarta','Quinta','Sexta','Sábado'],b=$('dias'); b.textContent='';
  d.time.forEach((x,i)=>{ const p=d.precipitation_probability_max[i]??0,mm=d.precipitation_sum[i]||0,[ic,a]=icone(d.weather_code[i]),r=el('div','dia'),q=el('div','p'+(p>=40?' m':''),p+'% de chuva'),g=el('div','g');
    if(mm>=.1) q.append(el('small','',mm.toFixed(1).replace('.',',')+' mm')); g.append(el('span','',Math.round(d.temperature_2m_min[i])+'° '),Math.round(d.temperature_2m_max[i])+'°');
    r.append(el('div','n',i?N[new Date(x+'T12:00').getDay()]:'Hoje'),img(ic,a),q,g); b.append(r); });
}
async function nome(){
  const c={...coords}, v=guarda.ler('nome'); if(v&&dist(v.lat,v.lon,c.lat,c.lon)<3) cidade=v.n;
  else if(!E.temLocal) cidade='Tuiuti';
  pintarAgora();
  try{ const n=((await json(`${DADOS}nome.json?lat=${c.lat}&lon=${c.lon}`)).nome||'').split(',')[0]; if(n){ cidade=n; guarda.por('nome',{...c,n}); pintarAgora(); } }catch(e){}
}

/* ---------- Avisos do INMET ---------- */
let avisos=[];
const dentro=(lat,lon,g)=>!!g&&(g.type==='Polygon'?[g.coordinates]:g.coordinates||[]).some(p=>{const r=p[0];let d=false;for(let i=0,j=r.length-1;i<r.length;j=i++){const [a,b]=r[i],[c,e]=r[j];if((b>lat)!==(e>lat)&&lon<(c-a)*(lat-b)/(e-b)+a) d=!d;}return d;});
const quando=s=>{const d=new Date(s.replace(' ','T')),h=new Date(),a=new Date();a.setDate(h.getDate()+1);return (d.toDateString()===h.toDateString()?'hoje':d.toDateString()===a.toDateString()?'amanhã':pad(d.getDate())+'/'+pad(d.getMonth()+1))+' às '+hm(d);};
async function carregarAvisos(){
  try{ avisos=(await json(DADOS+'alertas.json?t='+Math.floor(Date.now()/60000))).avisos||[]; }catch(e){ return; }
  const o={'Grande Perigo':3,'Perigo':2,'Perigo Potencial':1}, b=$('avisos'); b.textContent='';
  avisos.filter(a=>Date.parse((a.fim||'').replace(' ','T'))>Date.now()&&dentro(coords.lat,coords.lon,a.poligono)).sort((x,y)=>(o[y.severidade]||0)-(o[x.severidade]||0)).forEach(a=>{
    const d=el('details','aviso'+((o[a.severidade]||0)>1?' grave':'')),s=el('summary'),n=el('b','',`${a.evento} (${(a.severidade||'').toLowerCase()})`); n.style.fontWeight=750;
    s.append(n,el('br'),`De ${quando(a.inicio)} até ${quando(a.fim)}. `,el('u','','Ver riscos')); d.append(s);
    for(const [t,l] of [['Riscos',a.riscos],['O que fazer',a.instrucoes]]) if(l&&l.length){ const h=el('b','',t); h.style.cssText='display:block;margin-top:10px'; const u=el('ul'); [].concat(l).forEach(x=>u.append(el('li','',x))); d.append(h,u); }
    d.append(el('small','','Fonte: INMET')); b.append(d); });
  camadaAvisos();
}

/* ---------- Mapa ---------- */
let mapa=null,eu=null,circ=null,quadros=[],camR=[],qi=0,anim=null,tocando=true,ultimo=0,cRaio=null,cAviso=null,cSat=null,mexeu=0;
const LIG=Object.assign({radar:true,raios:true,avisos:false,sat:false},guarda.ler('camadas')||{});
function abrirMapa(){
  if(!mapa){
    mapa=L.map('leaf',{zoomControl:false,attributionControl:true,maxZoom:13,minZoom:5,preferCanvas:true}).setView([coords.lat,coords.lon],10);
    mapa.attributionControl.setPrefix(false).addAttribution('© OpenStreetMap, RainViewer, NOAA, NASA, INMET'); mapa.attributionControl.setPosition('topright');
    L.control.zoom({position:'topleft',zoomInTitle:'Aproximar',zoomOutTitle:'Afastar'}).addTo(mapa);
    const b=L.tileLayer('https://tile.openstreetmap.org/{z}/{x}/{y}.png',{maxZoom:13,className:'base'}); b.on('tileerror',()=>{ if(!mapa._f){ mapa._f=1; L.tileLayer('https://{s}.basemaps.cartocdn.com/rastertiles/voyager/{z}/{x}/{y}.png',{maxZoom:13}).addTo(mapa); } }); b.addTo(mapa);
    for(const [n,z] of [['sat',350],['radar',400],['aviso',420],['raio',450]]) mapa.createPane(n).style.zIndex=z;
    mapa.on('dragstart',()=>{mexeu=Date.now();}); marcar(); camadaAvisos(); radar(); raios(); ligar('sat');
  }
  setTimeout(()=>{ mapa.invalidateSize(); if(Date.now()-mexeu>60000) mapa.setView([coords.lat,coords.lon],mapa.getZoom()); },60); if(tocando) animar();
}
function marcar(){
  if(!mapa) return; if(eu) mapa.removeLayer(eu); if(circ) mapa.removeLayer(circ);
  circ=L.circle([coords.lat,coords.lon],{radius:(E.km||5)*1000,color:'#E0A800',weight:4,fill:false}).addTo(mapa);
  eu=L.marker([coords.lat,coords.lon],{icon:L.divIcon({className:'',html:'<div class="eu"></div>',iconSize:[22,22]}),zIndexOffset:900,alt:'Você está aqui'}).addTo(mapa); if(Date.now()-mexeu>60000) mapa.panTo([coords.lat,coords.lon]);
}
async function radar(){
  if(!mapa) return;
  try{ const j=await json('https://api.rainviewer.com/public/weather-maps.json'), p=j.radar.past; if(!p.length||p[p.length-1].time===ultimo) return; ultimo=p[p.length-1].time;
    camR.forEach(l=>mapa.removeLayer(l)); quadros=p; camR=p.map(f=>L.tileLayer(`${j.host}${f.path}/256/{z}/{x}/{y}/2/1_1.png`,{opacity:0,maxNativeZoom:7,maxZoom:13,pane:'radar'}).addTo(mapa));
    $('tempo').max=p.length-1; quadro(p.length-1); }catch(e){ $('quando').textContent='sem radar'; }
}
function quadro(i){ qi=i; camR.forEach((l,k)=>l.setOpacity(LIG.radar&&k===i?.72:0)); $('tempo').value=i; if(quadros[i]) $('quando').textContent=hm(new Date(quadros[i].time*1000)); }
function botao(){ $('play').innerHTML=tocando?'<svg width="18" height="18" aria-hidden="true"><path fill="#fff" d="M3 1h4v16H3zM11 1h4v16h-4z"/></svg>':'<svg width="18" height="18" aria-hidden="true"><path fill="#fff" d="M4 1l13 8-13 8z"/></svg>'; $('play').setAttribute('aria-label',tocando?'Pausar a animação':'Tocar a animação'); }
function animar(){ parar(); if(QUIETO.matches) return; let espera=0; anim=setInterval(()=>{ if(!camR.length) return; if(qi===camR.length-1&&espera++<3) return; espera=0; quadro((qi+1)%camR.length); },600); }
function parar(){ clearInterval(anim); anim=null; }
async function raios(){
  if(!mapa) return;
  try{ const j=await json(`${DADOS}raios.json?t=${Math.floor(Date.now()/60000)}&lat=${coords.lat}&lon=${coords.lon}`), x=(Date.now()-Date.parse(j.gerado_em))/60000; if(cRaio) mapa.removeLayer(cRaio); cRaio=L.layerGroup();
    for(const [a,o,i] of j.pontos){ const t=i+x; if(t<=40) L.circleMarker([a,o],{radius:t<10?5:3.5,color:'#16233F',weight:1,fillColor:t<10?'#FFC400':t<20?'#FF9A3C':'#D9705A',fillOpacity:.95,pane:'raio'}).addTo(cRaio); } ligar('raios'); }catch(e){}
}
function camadaAvisos(){ if(!mapa) return; if(cAviso) mapa.removeLayer(cAviso); cAviso=L.layerGroup(); avisos.forEach(a=>{ if(a.poligono) L.geoJSON(a.poligono,{pane:'aviso',style:{color:a.cor||'#E0A800',weight:2,fillOpacity:.08}}).addTo(cAviso); }); ligar('avisos'); }
function ligar(l){
  if(!mapa) return; const on=LIG[l];
  if(l==='radar') return quadro(qi);
  if(l==='sat'&&on&&!cSat) cSat=L.tileLayer(`https://gibs.earthdata.nasa.gov/wmts/epsg3857/best/GOES-East_ABI_GeoColor/default/default/GoogleMapsCompatible_Level7/{z}/{y}/{x}.png?r=${Math.floor(Date.now()/6e5)}`,{maxNativeZoom:7,maxZoom:13,opacity:.8,pane:'sat'});
  const c={raios:cRaio,avisos:cAviso,sat:cSat}[l]; if(c) on?c.addTo(mapa):mapa.removeLayer(c);
}
document.querySelectorAll('[data-l]').forEach(c=>{ c.checked=LIG[c.dataset.l]; c.onchange=()=>{ LIG[c.dataset.l]=c.checked; guarda.por('camadas',LIG); ligar(c.dataset.l); }; });
$('play').onclick=()=>{ tocando=!tocando; botao(); tocando?animar():parar(); };
$('tempo').oninput=e=>{ tocando=false; botao(); parar(); quadro(+e.target.value); }; botao();

/* ---------- Ajustes ---------- */
const MODOS=['Desligado','Só notificação','Toque curto','Sirene e voz'];
function salvar(k,v){ if(!App.salvar(k,String(v))) dica('Não consegui salvar. Tente de novo.'); E[k]=v; }
function montarAjustes(){
  const b=$('corpo'); b.textContent='';
  const barra=(n,k,min,max,p,f)=>{ const d=el('div','barra'),c=el('div'),l=el('label','',n),o=el('output','',f(E[k])),i=el('input'); i.type='range'; i.id='a_'+k; l.htmlFor=o.htmlFor=i.id; i.min=min; i.max=max; i.step=p; i.value=E[k]; i.oninput=()=>{o.textContent=f(+i.value);}; i.onchange=()=>{salvar(k,+i.value); if(k==='km'){marcar();pintarAgora();}}; c.append(l,o); d.append(c,i); b.append(d); };
  const op=(n,k,nomes,ic,base=0)=>{ const d=el('label','op'),s=el('select'); s.id='a_'+k; if(ic) d.append(img(ic,'')); nomes.forEach((x,i)=>{const q=el('option','',x); q.value=typeof E[k]==='boolean'?!!i:i+base; s.append(q);}); s.value=String(E[k]); s.onchange=()=>salvar(k,typeof E[k]==='boolean'?s.value==='true':+s.value); d.append(el('span','',n),s); b.append(d); };
  const ch=(n,k)=>{ const d=el('label','op'),i=el('input'); i.type='checkbox'; i.id='a_'+k; i.checked=E[k]; i.onchange=()=>salvar(k,i.checked); d.append(el('span','',n),i); b.append(d); };
  const hr=(n,k)=>{ const d=el('label','op'),i=el('input'); i.type='time'; i.id='a_'+k; i.value=pad(Math.floor(E[k]/60))+':'+pad(E[k]%60); i.onchange=()=>{ const [h,m]=i.value.split(':').map(Number); if(i.value) salvar(k,h*60+m); }; d.append(el('span','',n),i); b.append(d); };
  const bt=(n,v,a)=>{ const d=el('button','op'); d.append(el('span','',n),el('b','',v)); d.onclick=a; b.append(d); }, h=t=>b.append(el('h2','',t)), nt=t=>b.append(el('p','nota',t));
  barra('Tocar com chuva a até','km',1,35,1,v=>v+' km'); nt('Acima de 10 km, só toca se a chuva estiver vindo para cá.');
  barra('Tocar com raio a até','kmRaio',1,20,1,v=>v+' km'); barra('Volume','volume',0,100,5,v=>v?v+'%':'Sem som');
  bt('Ouvir como fica','Tocar',()=>App.acao('ouvir')); bt('Testar com o app fechado','Escolher',()=>App.acao('testar'));
  op('Repetir a sirene','vezes',['1 vez','2 vezes','3 vezes'],null,1); ch('Vibrar','vibrar');
  h('O que tocar'); op('Chuva fraca','m_fraca',MODOS,'nuvem'); op('Chuva forte','m_forte',MODOS,'chuva'); op('Raios','m_raio',MODOS,'raio'); op('Perigo do INMET','m_inmet',MODOS,'solnuvem');
  h('Hora de silêncio'); ch('Usar hora de silêncio','noite'); hr('Para de tocar','noiteIni'); hr('Volta a tocar','noiteFim'); op('Nesse horário','noiteTudo',['Só tempestade toca','Nada toca']); nt('O que não toca ainda aparece como notificação, sem som.');
}
$('salvar').onclick=()=>{ dica('Ajustes salvos'); App.acao('checar'); setTimeout(()=>ir('agora'),700); };

/* ---------- Navegação ---------- */
function ir(t){
  if(t!==tela&&tela==='mapa') parar(); tela=t;
  document.querySelectorAll('.tela').forEach(s=>s.classList.toggle('on',s.id===t)); document.querySelectorAll('nav button').forEach(b=>b.dataset.t===t?b.setAttribute('aria-current','page'):b.removeAttribute('aria-current'));
  $('salvar').hidden=t!=='ajustes'; App.acao(t==='agora'?'claro':'escuro'); Cena.ativa(t==='agora'&&!document.hidden);
  if(t==='mapa') abrirMapa(); if(t==='ajustes'){ E=JSON.parse(App.estado()); montarAjustes(); $('ajustes').scrollTop=0; } if(t==='agora') lerEstado();
}
document.querySelectorAll('nav button').forEach(b=>b.onclick=()=>ir(b.dataset.t));
function voltar(){ if(tela==='agora') return false; ir('agora'); return true; }
function voltou(){ lerEstado(); radar(); }
function tudo(){ previsao(); carregarAvisos(); radar(); raios(); }
document.addEventListener('visibilitychange',()=>{ Cena.ativa(tela==='agora'&&!document.hidden); if(document.hidden) parar(); else{ if(tela==='mapa'&&tocando) animar(); if(Date.now()-(tudo.t||0)>3e5){ tudo.t=Date.now(); tudo(); } } });
const v0=guarda.ler('clima'); if(v0&&Date.now()-v0.t<6*3600000) clima=v0.d;
E=JSON.parse(App.estado()); coords=null; lerEstado(); if(clima) for(const f of [horas,duasHoras,dados,dias]) try{f();}catch(e){}
setInterval(()=>{ if(!document.hidden){ if(tela!=='ajustes') lerEstado(); } },3000);
setInterval(()=>{ if(!document.hidden){ radar(); if(Date.now()-E.tHora>12e4) App.acao('checar'); } },60000);
setInterval(()=>{ if(!document.hidden){ tudo.t=Date.now(); tudo(); } },3e5); tudo.t=Date.now();
Cena.ativa(true);
