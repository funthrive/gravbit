import path from 'node:path'
import { fileURLToPath } from 'node:url'
import { defineConfig } from '@rspack/cli'
import { rspack, type Configuration } from '@rspack/core'

const dev = process.env.NODE_ENV !== 'production'
const targets = ['chrome >= 105', 'edge >= 105', 'safari >= 16', 'firefox >= 110']
const root = path.dirname(fileURLToPath(import.meta.url))
const edition = 'family'
const standalone = process.env.GRAVBIT_SELF_HOSTED !== '0'

const cssLoader = {
  loader: 'builtin:lightningcss-loader',
  options: { targets },
}

type ConfigOptions = {
  /** 公开 API 的地址，注入为 __API_ORIGIN__ */
  apiOrigin?: string
  /** 开发服务器配置，支持本地接口代理 */
  devServer?: Configuration['devServer']
}

// An empty origin uses the same host as the web app. Explicit deployments must use HTTPS.
const resolveApiOrigin = (origin: string): string => {
  if (!origin) return ''
  const url = new URL(origin)
  if (url.protocol !== 'https:' || url.username || url.password || url.pathname !== '/' || url.search || url.hash) {
    throw new Error('GRAVBIT_API_ORIGIN must be an HTTPS origin without credentials or a path')
  }
  return url.origin
}

/** 创建构建配置，支持自定义 API 地址和开发服务器选项 */
export const createConfig = ({
  apiOrigin = standalone ? '' : resolveApiOrigin(process.env.GRAVBIT_API_ORIGIN || process.env.JINGLIAO_API_ORIGIN || ''),
  devServer,
}: ConfigOptions = {}): Configuration => ({
  mode: dev ? 'development' : 'production',
  entry: './src/main.tsx',
  output: {
    path: path.resolve(root, standalone ? 'dist-self-hosted' : 'dist'),
    // 使用绝对路径，避免 /byok/app 把静态资源请求解析到 /byok/static。
    publicPath: '/',
    filename: 'static/js/[name].[contenthash:8].js',
    chunkFilename: 'static/js/async/[name].[contenthash:8].js',
    cssFilename: 'static/css/[name].[contenthash:8].css',
    cssChunkFilename: 'static/css/async/[name].[contenthash:8].css',
    assetModuleFilename: 'static/media/[name].[contenthash:8][ext]',
    clean: true,
  },
  devtool: dev ? 'cheap-module-source-map' : false,
  // 开发模式预编译异步模块，保持首次加载代码高亮和公式时的页面状态
  lazyCompilation: false,
  resolve: {
    extensions: ['.tsx', '.ts', '.js'],
    // 将 .js 导入路径解析到同名 .ts、.tsx 或 .js 文件
    extensionAlias: { '.js': ['.ts', '.tsx', '.js'] },
  },
  module: {
    // CSS Modules 使用默认导出：`import styles from './x.module.css'`
    parser: { 'css/module': { namedExports: false } },
    generator: { 'css/module': { localIdentName: '[local]-[hash:6]' } },
    rules: [
      // AudioWorkletProcessor exists only in the worklet realm. Keep this file out of the app bundle.
      { test: /call-frames\.js$/, type: 'asset/resource', generator: { filename: 'static/js/voice-frames.[contenthash:8].js' } },
      {
        test: /[\\/]pdfjs-dist[\\/]build[\\/]pdf\.mjs$/,
        loader: path.resolve(root, 'scripts/pdf-browser.cjs'),
      },
      { test: /\.module\.css$/, type: 'css/module', use: [cssLoader] },
      { test: /\.css$/, exclude: /\.module\.css$/, type: 'css', use: [cssLoader] },
      {
        test: /\.(j|t)sx?$/,
        exclude: [/[\\/]node_modules[\\/]/, /call-frames\.js$/],
        loader: 'builtin:swc-loader',
        options: {
          jsc: {
            parser: { syntax: 'typescript', tsx: true },
            transform: { react: { runtime: 'automatic', development: dev } },
            externalHelpers: true,
          },
          env: { targets },
        },
        type: 'javascript/auto',
      },
      { test: /\.(woff2?|ttf)$/, type: 'asset/resource' },
    ],
  },
  plugins: [
    new rspack.HtmlRspackPlugin({
      template: './src/index.family.html',
      scriptLoading: 'defer',
    }),
    new rspack.DefinePlugin({
      __API_ORIGIN__: JSON.stringify(standalone ? '' : apiOrigin),
      __GRAVBIT_STANDALONE__: JSON.stringify(standalone),
      __JINGLIAO_EDITION__: JSON.stringify(edition),
    }),
    new rspack.CopyRspackPlugin({
      patterns: [
        { from: path.resolve(root, 'LICENSE'), to: 'LICENSE', toType: 'file' },
        {
          from: path.resolve(root, 'src/assets/pwa/manifest.webmanifest'),
          to: 'manifest.webmanifest',
          toType: 'file',
        },
        { from: path.resolve(root, 'src/assets/pwa/sw.js'), to: 'sw.js', toType: 'file' },
        { from: path.resolve(root, 'src/assets/pwa/icons'), to: 'icons' },
        { from: path.resolve(root, 'src/assets/brand'), to: 'brand' },
      ],
    }),
  ],
  performance: { hints: false },
  devServer: { host: '127.0.0.1', port: 8090, historyApiFallback: true, ...devServer },
})

// eslint-disable-next-line import/no-default-export
export default defineConfig(createConfig())
