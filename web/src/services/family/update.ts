// Gravbit 更新交互（UPDATE-UX.md v1）：不打断原则——启动无任何提示；
// 唯一提示=侧栏头像红点；安装入口在用户页；进入用户页自动弹（被抑制除外）。
// 桌面 Web：更新=有新构建（比对 / 的 build-time meta），「确认」=刷新加载新版；抑制按版本号存 localStorage。
// 壳注入契约：window.__gravbitShell={hasUpdate,versionName} 优先；安装弹窗可委托 window.GravbitShell?.openUpdateDialog?.()。
import { create } from 'zustand'
import { getMode } from './byok.js'

const KEY_SUPPRESS = 'chat-demo:update-suppressed'

type UpdateState = {
  /** 检测到可用更新（壳声明或 web 检测到新构建） */
  available: boolean
  /** 新版本名（壳注入或远端 application-version）；抑制按此版本号 */
  versionName: string | null
  /** 首轮检测已完成（避免闪烁） */
  checked: boolean
}

export const useUpdateCheck = create<UpdateState>(() => ({
  available: false,
  versionName: null,
  checked: false,
}))

type ShellBridge = { hasUpdate?: boolean; versionName?: string }
type ShellHost = Window & { __gravbitShell?: ShellBridge; GravbitShell?: { openUpdateDialog?: () => void } }

/** 壳注入的更新声明（Android/iOS 壳由原生写入） */
const shellBridge = (): ShellBridge | null => (window as ShellHost).__gravbitShell ?? null

/** 壳提供的原生安装弹窗（有则委托，Web 无则用 DOM 弹窗） */
export const shellOpenUpdateDialog = (): boolean => {
  const host = window as ShellHost
  if (typeof host.GravbitShell?.openUpdateDialog === 'function') {
    host.GravbitShell.openUpdateDialog()
    return true
  }
  return false
}

/** 本版本是否被「不再提醒」抑制（按版本号记 localStorage） */
export const suppressedVersion = (): string | null => {
  try {
    return localStorage.getItem(KEY_SUPPRESS)
  } catch {
    return null
  }
}

const suppressVersion = (versionName: string): void => {
  try {
    localStorage.setItem(KEY_SUPPRESS, versionName)
  } catch {
    // 存储不可用时抑制失效，仅表现为会再次提醒
  }
}

/** 取消+勾选「不再提醒」：本版本抑制（弹窗与红点消失，用户页保留安装入口） */
export const skipThisVersion = (versionName: string | null): void => {
  if (versionName) {
    suppressVersion(versionName)
  }
  // localStorage 写入不会触发 React 重渲；抛新 state 引用让红点订阅者立即重算（红点即刻消失）
  useUpdateCheck.setState((state) => ({ ...state }))
}

/** 红点/自动弹条件：有更新 且 未被该版本抑制 */
export const updateNoticed = (state: UpdateState = useUpdateCheck.getState()): boolean =>
  state.available && !!state.versionName && suppressedVersion() !== state.versionName

const pageBuildTime = (): string | null =>
  document.querySelector<HTMLMetaElement>('meta[name="build-time"]')?.content ?? null

const pageVersion = (): string | null =>
  document.querySelector<HTMLMetaElement>('meta[name="application-version"]')?.content ?? null

/** 桌面 Web 检测：拉 / （绕缓存）比对 build-time；不同 = 有新构建 */
const checkWebUpdate = async (): Promise<{ available: boolean; versionName: string | null }> => {
  const response = await fetch(`/?t=${Date.now()}`, { cache: 'no-store' })
  if (!response.ok) {
    throw new Error(`HTTP ${response.status}`)
  }
  const html = await response.text()
  const remoteBuild = /<meta[^>]+name="build-time"[^>]+content="([^"]+)"/.exec(html)?.[1]
  const remoteVersion = /<meta[^>]+name="application-version"[^>]+content="([^"]+)"/.exec(html)?.[1]
  const localBuild = pageBuildTime()
  const available = !!remoteBuild && remoteBuild !== localBuild
  return { available, versionName: available ? (remoteVersion ?? null) : null }
}

let started = false
/** 更新检测轮询：壳声明优先（有 __gravbitShell 即采信，不再自检）；否则 web 检测。启动即查 + 每 10 分钟。 */
export const startUpdatePolling = (): void => {
  // #229：BYOK 免登录零 gate 请求（更新检测会 fetch /）
  if (__JINGLIAO_EDITION__ === 'family' && getMode() === 'byok') {
    return
  }
  if (started) {
    return
  }
  started = true
  const tick = async () => {
    const bridge = shellBridge()
    if (bridge && typeof bridge.hasUpdate === 'boolean') {
      useUpdateCheck.setState({
        available: bridge.hasUpdate,
        versionName: bridge.versionName ?? pageVersion(),
        checked: true,
      })
      return
    }
    try {
      const result = await checkWebUpdate()
      useUpdateCheck.setState({ ...result, versionName: result.versionName ?? pageVersion(), checked: true })
    } catch {
      // 检测失败保持现状；下轮再试
      useUpdateCheck.setState({ checked: true })
    }
  }
  void tick()
  setInterval(() => void tick(), 600_000)
  document.addEventListener('visibilitychange', () => {
    if (document.visibilityState === 'visible') {
      void tick()
    }
  })
}

/** 「确认」：清抑制（新版即当前），刷新加载新构建（SW 已缓存新静态，index network-first） */
export const applyUpdate = (): void => {
  const versionName = useUpdateCheck.getState().versionName
  if (versionName) {
    suppressVersion(versionName)
  }
  if (window.location.pathname === '/login') {
    return
  }
  window.location.reload()
}
