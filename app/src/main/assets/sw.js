const CACHE_NAME = "my-study-v1";
const CORE_ASSETS = [
  "./",
  "./index.html",
  "./lessons.js",
  "./manifest.json",
  "./icons/icon-192.png",
  "./icons/icon-512.png"
];

importScripts("./lessons.js");

const LESSON_ASSETS = (typeof LESSONS !== "undefined" && Array.isArray(LESSONS))
  ? LESSONS.map((item) => "./lessons/" + encodeURIComponent(item[2]))
  : [];

self.addEventListener("install", (event) => {
  event.waitUntil(
    caches.open(CACHE_NAME).then((cache) => cache.addAll([...CORE_ASSETS, ...LESSON_ASSETS]))
  );
  self.skipWaiting();
});

self.addEventListener("activate", (event) => {
  event.waitUntil(
    caches.keys().then((keys) =>
      Promise.all(keys.filter((k) => k !== CACHE_NAME).map((k) => caches.delete(k)))
    )
  );
  self.clients.claim();
});

self.addEventListener("fetch", (event) => {
  if (event.request.method !== "GET") return;
  event.respondWith(
    caches.match(event.request).then((cached) => {
      if (cached) return cached;
      return fetch(event.request).then((response) => {
        if (response && response.status === 200 && response.type === "basic") {
          const copy = response.clone();
          caches.open(CACHE_NAME).then((cache) => cache.put(event.request, copy));
        }
        return response;
      });
    })
  );
});
