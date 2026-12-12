const CACHE_NAME = 'monica-pwa-v14';
const APP_SHELL = [
  './',
  './index.html',
  './styles.css',
  './manifest.webmanifest',
  './icon.svg',
  './data/setups-atca.json',
  './data/setups-mopra.json',
  './data/setups-parkes.json',
  './js/app.js',
  './js/api.js',
  './js/chart.js',
  './js/models.js',
  './js/pointTree.js',
  './js/store.js'
];

self.addEventListener('install', (event) => {
  event.waitUntil(
    caches.open(CACHE_NAME).then((cache) => cache.addAll(APP_SHELL))
  );
  self.skipWaiting();
});

self.addEventListener('activate', (event) => {
  event.waitUntil(
    caches.keys().then((keys) =>
      Promise.all(keys.filter((k) => k !== CACHE_NAME).map((k) => caches.delete(k)))
    )
  );
  self.clients.claim();
});

self.addEventListener('fetch', (event) => {
  const url = new URL(event.request.url);

  // Never cache CGI / API requests
  if (event.request.method !== 'GET' || url.pathname.includes('monicainterface')) {
    return;
  }

  event.respondWith(
    caches.match(event.request).then((cached) => {
      if (cached) {
        // Stale-while-revalidate for app shell
        fetch(event.request)
          .then((resp) => {
            if (resp && resp.ok && resp.type === 'basic') {
              caches.open(CACHE_NAME).then((c) => c.put(event.request, resp.clone()));
            }
          })
          .catch(() => {});
        return cached;
      }
      return fetch(event.request);
    })
  );
});
