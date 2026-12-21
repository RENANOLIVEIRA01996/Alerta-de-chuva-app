// Service Worker do Alerta de Chuva
const CACHE = 'alerta-chuva-v2';
const ASSETS = ['./', './index.html', './manifest.json', './icon-192.png', './icon-512.png'];

self.addEventListener('install', e => {
  e.waitUntil(caches.open(CACHE).then(c => c.addAll(ASSETS)).then(() => self.skipWaiting()));
});

self.addEventListener('activate', e => {
  e.waitUntil(
    caches.keys().then(keys => Promise.all(keys.filter(k => k !== CACHE).map(k => caches.delete(k))))
      .then(() => self.clients.claim())
  );
});

self.addEventListener('fetch', e => {
  const url = new URL(e.request.url);
  // Só cacheia os arquivos do próprio app; dados de clima/radar sempre vão à rede.
  if (ASSETS.some(a => url.pathname.endsWith(a.replace('./','/')) || url.pathname.endsWith('/'))) {
    e.respondWith(caches.match(e.request).then(r => r || fetch(e.request)));
  }
});

// Recebe o push do servidor (quando o app estiver fechado) e mostra a notificação
self.addEventListener('push', e => {
  let data = { title: '⚠️ Alerta de Chuva', body: 'Chuva se aproximando da sua região.' };
  try { if (e.data) data = Object.assign(data, e.data.json()); } catch (err) {}
  e.waitUntil(self.registration.showNotification(data.title, {
    body: data.body,
    icon: 'icon-192.png',
    badge: 'icon-192.png',
    vibrate: [300, 150, 300, 150, 300],
    tag: 'chuva',
    renotify: true
  }));
});

self.addEventListener('notificationclick', e => {
  e.notification.close();
  e.waitUntil(clients.matchAll({ type: 'window' }).then(cs => {
    for (const c of cs) { if ('focus' in c) return c.focus(); }
    if (clients.openWindow) return clients.openWindow('./');
  }));
});
