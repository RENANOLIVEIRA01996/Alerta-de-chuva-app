// Service Worker do Alerta de Chuva
const CACHE = 'alerta-chuva-v13';
const ASSETS = ['./', './index.html', './manifest.json', './icon-192.png', './icon-512.png',
                './alarme.wav?v=5', './lib/leaflet.js', './lib/leaflet.css'];

self.addEventListener('install', e => {
  e.waitUntil(caches.open(CACHE).then(c => c.addAll(ASSETS)).catch(() => {}).then(() => self.skipWaiting()));
});

self.addEventListener('activate', e => {
  e.waitUntil(caches.keys()
    .then(keys => Promise.all(keys.filter(k => k !== CACHE).map(k => caches.delete(k))))
    .then(() => self.clients.claim()));
});

// Rede primeiro (sempre a versão nova); sem internet, usa a cópia guardada.
self.addEventListener('fetch', e => {
  if (e.request.method !== 'GET') return;
  const url = new URL(e.request.url);
  if (url.origin !== self.location.origin) return;   // clima, radar, mapas: sempre da rede
  e.respondWith(
    fetch(e.request).then(res => {
      const copy = res.clone();
      caches.open(CACHE).then(c => c.put(e.request, copy)).catch(() => {});
      return res;
    }).catch(() => caches.match(e.request).then(r => r || caches.match('./index.html')))
  );
});

// Aviso vindo do vigia (funciona com o app fechado)
self.addEventListener('push', e => {
  let d = { title: '⚠️ Alerta de Chuva', body: 'Chuva se aproximando da sua região.', url: './?alerta=1' };
  try { if (e.data) d = Object.assign(d, e.data.json()); } catch (err) {}
  e.waitUntil(Promise.all([
    self.registration.showNotification(d.title, {
      body: d.body, icon: 'icon-192.png', badge: 'icon-192.png',
      vibrate: [500, 200, 500, 200, 500, 200, 500], tag: 'alerta-chuva', renotify: true,
      requireInteraction: true, data: { url: d.url }
    }),
    // se o app estiver aberto, avisa a tela para tocar o alarme com voz
    self.clients.matchAll({ type: 'window', includeUncontrolled: true })
      .then(cs => cs.forEach(c => c.postMessage({ tipo: 'alerta', texto: d.body })))
  ]));
});

self.addEventListener('notificationclick', e => {
  e.notification.close();
  const alvo = (e.notification.data && e.notification.data.url) || './?alerta=1';
  e.waitUntil(self.clients.matchAll({ type: 'window', includeUncontrolled: true }).then(cs => {
    for (const c of cs) { if ('focus' in c) { c.navigate && c.navigate(alvo); return c.focus(); } }
    return self.clients.openWindow(alvo);
  }));
});
