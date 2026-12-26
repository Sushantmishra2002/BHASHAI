// Cache only the public app shell. Never cache account or provider requests.
const name = "bhshai-shell-6"
const shell = [
  "./",
  "index.html",
  "app.css",
  "app.js",
  "media.js",
  "relay.js",
  "scripts.js",
  "icons.js",
  "languages.tsv",
  "manifest.webmanifest",
  "apple-touch-icon.png?v=362",
  "icon-192.png?v=362",
  "icon.webp?v=362",
  "horizon.svg",
  "intro.webp",
  "launch.js",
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

// A push is only a hint. The signed-in client rechecks the invitation before showing Answer.
const windowsInScope = async () => (await self.clients.matchAll({type:"window",includeUncontrolled:true}))
  .filter(w => w.url.startsWith(self.registration.scope))
self.addEventListener("push", e => e.waitUntil((async () => {
  await self.registration.showNotification("Incoming BHSHAI call", {
    body: "Tap to check the call and answer if it’s still ringing.",
    icon: "icon-192.png?v=362", tag: "bhshai-call", renotify: true,
  })
  for (const w of await windowsInScope()) w.postMessage("call")
})()))
self.addEventListener("notificationclick", e => {
  if (e.notification.tag !== "bhshai-call") return
  e.notification.close()
  e.waitUntil((async () => {
    const [w] = await windowsInScope()
    if (!w) return self.clients.openWindow(self.registration.scope + "#incoming")
    await w.focus()
    w.postMessage("call")
  })())
})
