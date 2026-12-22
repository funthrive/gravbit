import { readFileSync, readdirSync, writeFileSync } from 'node:fs'
import { createHash } from 'node:crypto'
import path from 'node:path'

const dist = process.argv[2] ?? 'dist-self-hosted'
const file = path.resolve(dist, 'index.html')
let html = readFileSync(file, 'utf8')
if (!html.includes('__BUILD_TIME__')) {
  process.exit(0)
}
const { version } = JSON.parse(readFileSync('package.json', 'utf8'))
html = html.replace('__APPLICATION_VERSION__', version).replace('__BUILD_TIME__', new Date().toISOString())

writeFileSync(file, html)

const voiceLicenses = path.resolve('third-party/libfvad')
for (const name of ['LICENSE', 'PATENTS']) {
  writeFileSync(path.resolve(dist, 'libfvad-' + name + '.txt'), readFileSync(path.join(voiceLicenses, name)))
}

// Only pre-cache the anonymous build. Hosted HTML can contain account-specific bootstrap data.
if (dist === 'dist-self-hosted') {
  const assets = readdirSync(dist, { recursive: true, withFileTypes: true })
    .filter(entry => entry.isFile())
    .map(entry => '/' + path.relative(dist, path.join(entry.parentPath, entry.name)).split(path.sep).join('/'))
    .filter(url => /^\/(?:static|brand|icons)\//.test(url))
    .sort()
  if (!assets.some(asset => html.includes(asset) && asset.endsWith('.js'))) throw new Error('Missing entry script')
  const sw = path.resolve(dist, 'sw.js')
  const script = readFileSync(sw, 'utf8')
  const version = createHash('sha256').update(html).update(script).digest('hex').slice(0, 16)
  writeFileSync(sw, 'self.gravbitBuild = ' + JSON.stringify({ version, assets }) + '\n' + script)
}
