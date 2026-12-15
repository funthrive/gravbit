import { spawnSync } from 'node:child_process'
import { fileURLToPath } from 'node:url'

const dev = process.argv[2] === 'dev'
const standalone = process.argv.includes('--self-hosted')
const cwd = fileURLToPath(new URL('../', import.meta.url))
const env = {
  ...process.env,
  NODE_ENV: dev ? 'development' : 'production',
  GRAVBIT_DIST_PROBE: process.env.GRAVBIT_DIST_PROBE ?? '0',
  GRAVBIT_SELF_HOSTED: standalone ? '1' : '0',
}

function run(...args) {
  const result = spawnSync(process.execPath, args, { cwd, env, stdio: 'inherit' })
  if (result.error) throw result.error
  if (result.status !== 0) process.exit(result.status ?? 1)
}

run('node_modules/@rspack/cli/bin/rspack.js', dev ? 'serve' : 'build', '-c', 'rspack.config.ts')
if (!dev) run('scripts/stamp-html.mjs', standalone ? 'dist-self-hosted' : 'dist')
