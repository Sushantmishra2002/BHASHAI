// Cache only the public app shell. Never cache account or provider requests.
const name = "bhshai-shell-1"
const shell = [
  "./",
  "index.html",
  "app.css",
  "app.js",
  "media.js",
  "scripts.js",
  "icons.js",
  "languages.tsv",
  "manifest.webmanifest",
  "apple-touch-icon.png",
  "icon-192.png",
  "icon.webp",
  "globe.svg",
]
const urls = shell.map((path) => new URL(path, self.registration.scope).href)
self.addEventListener("install", (e) =>
  e.waitUntil(
    caches
      .open(name)
      .then((c) => c.addAll(urls))
      .then(() => self.skipWaiting()),
  ),
)
self.addEventListener("activate", (e) =>
  e.waitUntil(
    (async () => {
      for (const k of await caches.keys()) if (k.startsWith("bhshai-shell-") && k !== name) await caches.delete(k)
      await self.clients.claim()
    })(),
  ),
)
self.addEventListener("fetch", (e) => {
  if (e.request.method !== "GET" || !urls.includes(e.request.url)) return
  e.respondWith(
    (async () => {
      const c = await caches.open(name)
      try {
        const r = await fetch(e.request, { cache: "no-cache" })
        if (r.ok) {
          await c.put(e.request, r.clone())
          return r
        }
        return (await c.match(e.request)) || r
      } catch {
        return (await c.match(e.request)) || Response.error()
      }
    })(),
  )
})
