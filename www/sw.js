/* 구름 홈 서비스 워커 — 브라우저에서 열었을 때만 쓰여요(앱 안에서는 필요 없음).
   코드는 네트워크 우선(새로 고치면 다음에 열 때 새 판), 그림은 캐시 우선. */
const VER = 'grum-home-v1';
const IMG = /\.(png|webp|jpg|jpeg|svg|ico)$/i;

self.addEventListener('install', e => { self.skipWaiting(); });
self.addEventListener('activate', e => {
  e.waitUntil((async () => {
    const keys = await caches.keys();
    await Promise.all(keys.filter(k => k !== VER).map(k => caches.delete(k)));
    await self.clients.claim();
  })());
});

self.addEventListener('fetch', e => {
  const req = e.request;
  if (req.method !== 'GET') return;
  const url = new URL(req.url);
  if (url.origin !== location.origin) return;
  if (IMG.test(url.pathname)) {
    e.respondWith((async () => {
      const hit = await caches.match(req);
      if (hit) return hit;
      const res = await fetch(req);
      try { const c = await caches.open(VER); c.put(req, res.clone()); } catch (err) { }
      return res;
    })());
    return;
  }
  e.respondWith((async () => {
    try { return await fetch(req); } catch (err) { const hit = await caches.match(req); if (hit) return hit; throw err; }
  })());
});
