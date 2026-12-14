// 构建后处理（W-11 令 #027 扩展）：family 模板占位符盖章 + 静态资源源选择引导。
// - 占位符：应用版本 + 构建时间（main 构建无占位符，零改动返回）。
// - 引导：把 HtmlRspackPlugin 注入的 <script defer src> / <link rel=stylesheet> 摘出，
//   改为内联 bootstrap：HEAD https://dist.gravbit.invalid/health（300ms 超时、sessionStorage 30min 缓存），
//   可达→JS/CSS 从 https://dist.gravbit.invalid/gravbit/ 加载并设 __GRAVBIT_ASSET_BASE；不可达→保持本地。
//   先决策后注入（不双下载）；noscript 走本地兜底。
// 用法：node scripts/stamp-html.mjs [distDir]
import { readFileSync, writeFileSync } from 'node:fs'
import path from 'node:path'

const dist = process.argv[2] ?? 'dist'
const file = path.resolve(dist, 'index.html')
let html = readFileSync(file, 'utf8')
// 令 #221：错拼域 funrthrive（公网 NXDOMAIN）曾进入线上包，构建产物出现即失败。
const builtJs = /static\/js\/(main\.[a-f0-9]+\.js)/.exec(html)?.[1]
if (builtJs) {
  const js = readFileSync(path.resolve(dist, 'static/js', builtJs), 'utf8')
  if (js.includes('funrthrive')) {
    throw new Error(`[stamp] ${builtJs} 含错拼域名 funrthrive，拒绝产出`)
  }
}
if (!html.includes('__BUILD_TIME__')) {
  process.exit(0)
}
const { version } = JSON.parse(readFileSync('package.json', 'utf8'))
html = html.replace('__APPLICATION_VERSION__', version).replace('__BUILD_TIME__', new Date().toISOString())

// 临时关闭 dist 内网节点注入：节点缺新资源时不要再产生 404/300ms 探测
if (process.env.GRAVBIT_DIST_PROBE === '0') {
  writeFileSync(file, html)
  console.log('stamped (local assets only)', file, version)
  process.exit(0)
}

const scriptMatch = /<script defer src="\/?(static\/js\/main\.[a-f0-9]+\.js)"><\/script>/.exec(html)
const linkMatch = /<link href="\/?(static\/css\/main\.[a-f0-9]+\.css)" rel="stylesheet">/.exec(html)
if (scriptMatch && linkMatch) {
  const JS = scriptMatch[1]
  const CSS = linkMatch[1]
  html = html.replace(scriptMatch[0], '').replace(linkMatch[0], '')
  const bootstrap = `<script>
(function(){
  var JS='${JS}',CSS='${CSS}',BASE='https://dist.gravbit.invalid/gravbit',KEY='gravbit:asset-src',TTL=1800000;
  function clearSrc(){try{sessionStorage.removeItem(KEY)}catch(e){}}
  // P1-3（令 #037）：任何远端资源加载失败 → 清探测缓存并回退本地（防 dist 挂掉白屏）
  function load(base,retried){
    // 成功与回退都显式赋值（回退=空串，必须重置，否则图片仍指向已挂的 dist 域）
    window.__GRAVBIT_ASSET_BASE = base || "";
    var failed=false;
    function fallback(){if(failed||retried||!base)return;failed=true;clearSrc();load('',1)}
    var l=document.createElement('link');l.rel='stylesheet';l.href=base+'/'+CSS;
    l.onerror=fallback;document.head.appendChild(l);
    function mount(){
      var s=document.createElement('script');s.src=base+'/'+JS;s.defer=true;
      s.onerror=fallback;document.body.appendChild(s)
    }
    if(document.body){mount()}else{document.addEventListener('DOMContentLoaded',mount)}
  }
  var cached=null;try{cached=JSON.parse(sessionStorage.getItem(KEY)||'null')}catch(e){}
  // 只缓存成功探测（失败不缓存=下次立即重探，避免 30 分钟拿不到校园加速）
  if(cached&&cached.ok&&Date.now()-cached.at<TTL){load(BASE);return}
  var ctl=new AbortController(),to=setTimeout(function(){ctl.abort()},300);
  fetch(BASE+'/health',{method:'HEAD',mode:'no-cors',cache:'no-store',signal:ctl.signal})
    .then(function(){clearTimeout(to);try{sessionStorage.setItem(KEY,JSON.stringify({ok:true,at:Date.now()}))}catch(e){}load(BASE)})
    .catch(function(){clearTimeout(to);load('')});
})();
</script><noscript><link rel="stylesheet" href="${CSS}"><script defer src="${JS}"></script></noscript>`
  html = html.replace('</head>', `${bootstrap}</head>`)
}
writeFileSync(file, html)
console.log('stamped', file, version)
