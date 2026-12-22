import { createRoot } from 'react-dom/client'
import { App } from './app/App.js'
import { ByokSetup } from './components/family/ByokSetup.js'
import { ContinueShareFromByok } from './components/family/ContinueShareFromByok.js'
import { getMode, hasSavedKey } from './services/family/byok.js'
import { getContinuationShareId } from './services/family/conversationShareLink.js'
import { setupTheme } from './app/theme.js'
import { bindDocumentLocale } from './services/settings.js'
import { ensureKatex } from './services/markdown/katex.js'
import './app/theme.css'
import './app/global.css'

bindDocumentLocale()
ensureKatex()
setupTheme()

// Gravbit family：BYOK 入口（/byok 落地页由 gate 渲染；/byok/app 为公开 SPA 壳）。
// 已有 mode=byok + Key 直接进应用（#229 免登录）；否则先显示 Key 输入页。
const pathname = window.location.pathname
const byokEntry = __GRAVBIT_STANDALONE__ || pathname === '/byok' || pathname === '/byok/app'
const byok = getMode() === 'byok'
const byokShareId = !__GRAVBIT_STANDALONE__ && byok ? getContinuationShareId(new URL(location.href)) : null
const root = createRoot(document.getElementById('root') as HTMLElement)
if (__JINGLIAO_EDITION__ === 'family' && byokShareId) {
  root.render(<ContinueShareFromByok shareId={byokShareId} />)
} else if (__JINGLIAO_EDITION__ === 'family' && byokEntry && !(byok && hasSavedKey())) {
  const openHistory = () => root.render(<App />)
  root.render(<ByokSetup onOpenHistory={__GRAVBIT_STANDALONE__ ? openHistory : undefined} />)
} else {
  root.render(<App />)
}

// 首屏启动壳只在 family 模板存在；React 首帧绘制后淡出移除，避免遮住应用的加载态
const removeBootSplash = () => {
  const splash = document.getElementById('boot-splash')
  if (!splash) {
    return
  }
  splash.classList.add('boot-leave')
  window.setTimeout(() => splash.remove(), 320)
}
requestAnimationFrame(() => requestAnimationFrame(removeBootSplash))

// 家人版构建注册 Service Worker（PWA 应用壳；更新静默生效，无任何提醒 UI）
if (__JINGLIAO_EDITION__ === 'family' && 'serviceWorker' in navigator) {
  window.addEventListener('load', () => {
    void navigator.serviceWorker.register('/sw.js').catch(() => {
      // 注册失败（如非安全上下文）静默忽略，功能不受影响
    })
  })
}
