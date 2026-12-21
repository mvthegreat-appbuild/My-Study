const CACHE_NAME = "v-study-v11";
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

function isAppShellRequest(url) {
  const path = url.pathname;
  return path.endsWith("/") || path.endsWith("/index.html") || path.endsWith("/lessons.js") || path.endsWith("/manifest.json");
}

self.addEventListener("fetch", (event) => {
  if (event.request.method !== "GET") return;
  const reqUrl = new URL(event.request.url);
  if (reqUrl.origin !== self.location.origin) return;

  if (isAppShellRequest(reqUrl)) {
    event.respondWith(
      fetch(event.request, { cache: "no-cache" })
        .then((response) => {
          if (response && response.status === 200) {
            const copy = response.clone();
            caches.open(CACHE_NAME).then((cache) => cache.put(event.request, copy));
          }
          return response;
        })
        .catch(() => caches.match(event.request))
    );
    return;
  }

  event.respondWith(
    caches.match(event.request).then((cached) => {
      const networkFetch = fetch(event.request)
        .then((response) => {
          if (response && response.status === 200 && response.type === "basic") {
            const copy = response.clone();
            caches.open(CACHE_NAME).then((cache) => cache.put(event.request, copy));
          }
          return response;
        })
        .catch(() => cached);
      return cached || networkFetch;
    })
  );
});
