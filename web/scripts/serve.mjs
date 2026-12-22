// A loopback-only server for the standalone Gravbit distribution.
import { createServer } from 'node:http'
import { createReadStream, statSync, realpathSync } from 'node:fs'
import { extname, resolve, sep } from 'node:path'
import { fileURLToPath } from 'node:url'
import { pipeline } from 'node:stream'

const directory = realpathSync(fileURLToPath(new URL('../dist-self-hosted/', import.meta.url)))
const port = Number(process.env.GRAVBIT_PORT ?? 8090)
if (!Number.isInteger(port) || port < 1 || port > 65535) throw new Error('Invalid GRAVBIT_PORT')
const mime = {
  '.html': 'text/html; charset=utf-8', '.js': 'text/javascript; charset=utf-8',
  '.mjs': 'text/javascript; charset=utf-8', '.css': 'text/css; charset=utf-8',
  '.webmanifest': 'application/manifest+json', '.json': 'application/json',
  '.woff2': 'font/woff2', '.woff': 'font/woff', '.ttf': 'font/ttf',
  '.svg': 'image/svg+xml', '.png': 'image/png', '.webp': 'image/webp',
  '.jpg': 'image/jpeg', '.wasm': 'application/wasm',
}

const server = createServer((request, response) => {
  function end(status) {
    response.writeHead(status, { 'Cache-Control': 'no-store' })
    response.end()
  }
  if (request.method !== 'GET' && request.method !== 'HEAD') return end(405)
  if (request.headers.host !== '127.0.0.1:' + port && request.headers.host !== 'localhost:' + port) return end(403)
  try {
    const url = new URL(request.url, 'http://127.0.0.1:' + port)
    const pathname = decodeURIComponent(url.pathname)
    const entry = ['/', '/byok/app', '/byok/app/'].includes(pathname)
    const file = realpathSync(resolve(directory, entry ? 'index.html' : '.' + pathname))
    if (!file.startsWith(directory + sep)) return end(404)
    const stat = statSync(file)
    if (!stat.isFile()) return end(404)
    response.writeHead(200, {
      'Content-Type': mime[extname(file)] ?? 'application/octet-stream',
      'Content-Length': stat.size,
      'Cache-Control': 'no-cache',
      'Referrer-Policy': 'no-referrer',
      'X-Content-Type-Options': 'nosniff',
    })
    if (request.method === 'HEAD') return response.end()
    pipeline(createReadStream(file), response, () => {})
  } catch {
    end(404)
  }
})
server.listen(port, '127.0.0.1', () => console.log('Gravbit · http://127.0.0.1:' + port + '/'))
