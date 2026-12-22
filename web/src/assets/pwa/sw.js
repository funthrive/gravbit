// 只为两个独立应用入口提供同路径的离线回退。
const build = self.gravbitBuild
const CACHE = build ? 'gravbit-local-' + build.version : 'gravbit-shell-v7'
const SHELL = ['/manifest.webmanifest', '/icons/pwa-192.png?v=3', '/icons/pwa-512.png?v=3']
const APP_PATHS = new Set(['/', '/byok/app'])
const FRESH_PREFIXES = ['/brand/', '/icons/', '/manifest.webmanifest']

self.addEventListener('install', (event) => {
  event.waitUntil(
    caches
      .open(CACHE)
      .then(async (cache) => {
        if (build) {
          await cache.addAll(['/', ...build.assets].map(path => new Request(path, {
            credentials: 'omit', cache: 'reload', redirect: 'error',
          })))
        }
        return cache
      })
      .then((cache) =>
        // 逐项容错：未登录窗口个别资源 404 不阻断安装
        Promise.allSettled(
          SHELL.map((url) =>
            fetch(url, { cache: 'no-store' }).then((response) => {
              if (response.ok) return cache.put(url, response)
              return Promise.reject(new Error(`HTTP ${response.status}`))
            })
          )
        )
      )
      .then(() => self.skipWaiting())
  )
})

self.addEventListener('activate', (event) => {
  event.waitUntil(
    caches
      .keys()
      .then((keys) => Promise.all(keys.filter((key) => key !== CACHE && /^(?:gravbit-shell-v\d+|gravbit-local-[a-f0-9]{16})$/.test(key)).map((key) => caches.delete(key))))
      .then(() => self.clients.claim())
  )
})

self.addEventListener('fetch', (event) => {
  const request = event.request
  const { origin, pathname, search } = new URL(request.url)
  if (request.method !== 'GET' || origin !== self.location.origin) return
  if (build && build.assets.includes(pathname)) {
    event.respondWith(caches.open(CACHE).then(async (cache) =>
      (await cache.match(pathname)) || fetch(request)
    ))
    return
  }
  if (pathname.startsWith('/static/')) {
    // 内容哈希资源：命中即用，同时后台刷新副本
    event.respondWith(
      caches.match(request).then((cached) => {
        const network = fetch(request)
          .then((response) => {
            if (response.ok) {
              const copy = response.clone()
              caches.open(CACHE).then((cache) => cache.put(request, copy))
            }
            return response
          })
          .catch(() => cached)
        return cached || network.then((response) => response || Response.error())
      })
    )
    return
  }
  // 品牌与图标资产：network-first（文件名固定，必须拿到最新版；离线才回落缓存）
  if (FRESH_PREFIXES.some((prefix) => pathname.startsWith(prefix))) {
    event.respondWith(
      fetch(request, { cache: 'no-store' })
        .then((response) => {
          if (response.ok) {
            const copy = response.clone()
            caches.open(CACHE).then((cache) => cache.put(request, copy))
          }
          return response
        })
        .catch(() => caches.match(request).then((cached) => cached || Response.error()))
    )
    return
  }
  if (build && request.mode === 'navigate' && !search && APP_PATHS.has(pathname)) {
    event.respondWith(
      fetch(request)
        .then(async (response) => {
          const cache = await caches.open(CACHE).catch(() => null)
          if (response.ok && !response.redirected && response.url === request.url && response.headers.get('X-Gravbit-Page') !== 'guest') {
            await cache?.put(request, response.clone()).catch(() => {})
          } else if (response.redirected || response.headers.get('X-Gravbit-Page') === 'guest') {
            await cache?.delete(request).catch(() => {})
          }
          return response
        })
        .catch(async () => {
          const cache = await caches.open(CACHE)
          const cached = await cache.match(request)
          return cached || (build && await cache.match('/')) || Response.error()
        })
    )
  }
})
