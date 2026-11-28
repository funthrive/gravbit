// W-17（令 #067）：拥挤/繁忙提示——输入框上方浮层（对齐安卓 R 批）。
// 触发：HTTP 429/503、错误码 BUSY 族、中英文繁忙文案；发送/新会话/切会话清除。
// 文案优先用服务端原文；空文案回退本地化提示。
import { create } from 'zustand'
import { translate } from '../../i18n/index.js'

export type BusyNoticeColor = 'gray' | 'green' | 'red' | 'yellow'

/** 配色与关闭胶囊由提示发送方决定（服务端 error.notice），不是用户偏好 */
export type BusyNoticeStyle = {
  color?: BusyNoticeColor
  closePill?: boolean
  /** 提示条内手动重试（离线发送等）；由提示发送方提供 */
  retry?: () => void
}

export type BusyNotice = BusyNoticeStyle & { text: string; at: number }

export const useBusyNotice = create<{ notice: BusyNotice | null }>(() => ({ notice: null }))

const BUSY_CODES = new Set([
  'RATE_LIMITED',
  'SERVER_BUSY',
  'UPSTREAM_BUSY',
  'OVERLOADED',
  'SERVICE_UNAVAILABLE',
  'CAPACITY',
  'CAPACITY_EXCEEDED',
])

const BUSY_WORDS = [
  '繁忙',
  '拥挤',
  '过载',
  '已达上限',
  'overloaded',
  'server is busy',
  'capacity',
  'rate limit',
  'too many requests',
  'service unavailable',
  'temporarily unavailable',
]

/** 是否属于拥挤/繁忙类错误（与安卓 isCrowdedError 同规则） */
export const isBusySignal = (signal: {
  status?: number
  code?: string
  message?: string
}): boolean => {
  if (signal.status === 429 || signal.status === 503) {
    return true
  }
  if (signal.code !== undefined && BUSY_CODES.has(signal.code.toUpperCase())) {
    return true
  }
  const message = (signal.message ?? '').toLowerCase()
  return BUSY_WORDS.some((word) => message.includes(word.toLowerCase()))
}

const fallbackText = (signal: { status?: number; code?: string }): string =>
  signal.code?.toUpperCase() === 'RATE_LIMITED' || signal.status === 429
    ? translate('busyRateLimitedFallback')
    : translate('busyFallback')

/** 浮层文案：服务端原文优先（保持与安卓一致），空文案/纯状态码回退本地化提示 */
export const busyNoticeText = (signal: {
  status?: number
  code?: string
  message?: string
}): string => {
  const raw = (signal.message ?? '').trim()
  if (raw) {
    return raw
  }
  return fallbackText(signal)
}

export const showBusyNotice = (text: string, style: BusyNoticeStyle = {}): void => {
  useBusyNotice.setState({ notice: { text, at: Date.now(), ...style } })
}

export const clearBusyNotice = (): void => {
  if (useBusyNotice.getState().notice !== null) {
    useBusyNotice.setState({ notice: null })
  }
}

/** 错误入口统一调用：命中繁忙规则才显示浮层（其余错误保持消息内提示） */
export const notifyBusyError = (
  signal: {
    status?: number
    code?: string
    message?: string
  } & BusyNoticeStyle
): void => {
  if (isBusySignal(signal)) {
    showBusyNotice(busyNoticeText(signal), { color: signal.color, closePill: signal.closePill })
  }
}
