// W-19（令 #075）：QQ 登录/绑定（web 侧）。
// 登录页/注册页的按钮与 oauth_error 展示由 gate 渲染（管理端 #074）；本模块负责：
// 账户页「绑定 QQ」入口（config.qq 驱动）、发起绑定、返回站点的成功/失败提示（不显示原始错误码）。
import { translate } from '../../i18n/index.js'

const KEY_PENDING = 'chat-demo:qq-bind-pending'

/** /api/v1/config.qq 兼容布尔与 {enabled:true} 两种形态 */
export const qqEnabled = (config: Record<string, unknown> | null | undefined): boolean => {
  const flag = config?.qq
  if (flag === true) {
    return true
  }
  if (flag && typeof flag === 'object' && (flag as { enabled?: unknown }).enabled === true) {
    return true
  }
  return false
}

const clearPending = (): void => {
  try {
    localStorage.removeItem(KEY_PENDING)
  } catch {
    // 忽略
  }
}

const hasPending = (): boolean => {
  try {
    return localStorage.getItem(KEY_PENDING) !== null
  } catch {
    return false
  }
}

/** 账户页「绑定 QQ」：记录意图后交给服务端 /oauth/qq/start（已登录时绑定到当前账号） */
export const startQqBinding = (): void => {
  try {
    localStorage.setItem(KEY_PENDING, String(Date.now()))
  } catch {
    // 存储不可用时仍继续跳转
  }
  window.location.assign('/oauth/qq/start')
}

/** oauth_error → 中文提示（不透出原始错误码/上游报文） */
const errorMessage = (code: string): string => {
  const normalized = code.toLowerCase()
  if (normalized.includes('cancel') || normalized.includes('denied') || normalized.includes('access_denied')) {
    return translate('qqAuthCancelled')
  }
  if (normalized.includes('state') || normalized.includes('expired') || normalized.includes('replay')) {
    return translate('qqAuthExpired')
  }
  if (normalized.includes('unavailable') || normalized.includes('not_configured') || normalized.includes('server')) {
    return translate('qqAuthUnavailable')
  }
  return translate('qqAuthFailed')
}

/**
 * 启动时调用：处理 QQ 回调返回站点后的 query。
 * - oauth_error → 友好中文提示（清 pending）
 * - oauth_bound=qq / oauth=qq / qq_bound=1 → 绑定成功提示（清 pending）
 * - 无参数的返回：仅清理 pending，不误报成功
 */
export const watchQqReturn = (): void => {
  let params: URLSearchParams
  try {
    params = new URLSearchParams(window.location.search)
  } catch {
    return
  }
  const error = params.get('oauth_error')
  const bound =
    params.get('oauth_bound') === 'qq' ||
    params.get('oauth') === 'qq' ||
    params.get('qq_bound') === '1'
  const hadPending = hasPending()
  if (!error && !bound) {
    if (window.location.pathname !== '/login' && hadPending) {
      // 从绑定流程返回且无错误参数：gate 成功即 302 回 '/'，按绑定成功提示并清 pending
      clearPending()
      void import('../../components/base/toastState.js').then((m) => m.showToast({ key: 'qqBindSuccess' }))
      return
    }
    if (window.location.pathname !== '/login') {
      clearPending()
    }
    return
  }
  clearPending()
  void import('../../components/base/toastState.js').then((m) => {
    if (error) {
      // 文案按类别映射，绝不透出原始 code/上游报文
      m.showToast(errorMessage(error))
      return
    }
    if (bound || hadPending) {
      m.showToast({ key: 'qqBindSuccess' })
    }
  })
  // 清理 URL 上的 oauth 参数，避免刷新重复提示
  try {
    const url = new URL(window.location.href)
    for (const key of ['oauth_error', 'oauth_bound', 'oauth', 'qq_bound']) {
      url.searchParams.delete(key)
    }
    window.history.replaceState(null, '', url.pathname + (url.search ? url.search : ''))
  } catch {
    // 忽略
  }
}

/** oauth_error 的友好文案（供登录页/gate 或调试复用；不返回原始 code） */
export const qqErrorText = (code: string): string => errorMessage(code)
