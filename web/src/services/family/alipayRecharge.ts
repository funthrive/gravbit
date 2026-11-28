// W-18（令 #070）/ dual-ui-p1：支付宝在线支付（family 平台模式）。
// 可用性=服务端 config.alipay_page 或 alipay_wap；建单 POST recharge/alipay（X-Gravbit-Device 自动选 wap/page），
// 旧 gate 统一端点 404 时回退 recharge/alipay/page；返回后轮询本人订单，paid 刷新余额与今日消费。
import { translate } from '../../i18n/index.js'
import { getMode } from './byok.js'

const KEY_PENDING = 'chat-demo:alipay-pending'
const PENDING_MAX_AGE = 30 * 60 * 1000
const POLL_INTERVAL = 3000
const POLL_LIMIT = 40

export type AlipayPending = {
  orderId: string | null
  outTradeNo: string | null
  amountMicro: number
  createdAt: number
}

export type AlipayPageOrder = {
  pending: AlipayPending
  payUrl?: string
  form?: string
}

type RechargeOrder = {
  id?: string
  status?: string
  channel?: string
  external_id?: string | null
  created_at?: string
}

/** config 开关兼容布尔与 {enabled:true} 两种形态 */
const configEnabled = (config: Record<string, unknown> | null | undefined, key: string): boolean => {
  const flag = config?.[key]
  if (flag === true) {
    return true
  }
  if (flag && typeof flag === 'object' && (flag as { enabled?: unknown }).enabled === true) {
    return true
  }
  return false
}

export const alipayPageEnabled = (config: Record<string, unknown> | null | undefined): boolean =>
  configEnabled(config, 'alipay_page')

/** 手机网站支付（wap）可用性；与 page 分开下发，网页端自动按设备走统一端点 */
export const alipayWapEnabled = (config: Record<string, unknown> | null | undefined): boolean =>
  configEnabled(config, 'alipay_wap')

/** 在线支付总开关：page 或 wap 任一可用即展示；不在 UI 暴露设备/渠道选择 */
export const alipayOnlineEnabled = (config: Record<string, unknown> | null | undefined): boolean =>
  alipayPageEnabled(config) || alipayWapEnabled(config)

export type AlipayDevice = 'mobile' | 'desktop'

/** 端检测：移动 UA，或窄屏（<=768px）一律走 wap；其余 desktop */
export const alipayDevice = (): AlipayDevice => {
  const ua = typeof navigator === 'undefined' ? '' : navigator.userAgent
  if (/Mobile|Android|iPhone|iPod|Windows Phone/i.test(ua)) {
    return 'mobile'
  }
  try {
    if (typeof window !== 'undefined' && window.matchMedia('(max-width: 768px)').matches) {
      return 'mobile'
    }
  } catch {
    // matchMedia 不可用时按 UA 结果
  }
  return 'desktop'
}

export const getAlipayPending = (): AlipayPending | null => {
  try {
    const raw = localStorage.getItem(KEY_PENDING)
    if (!raw) {
      return null
    }
    const parsed = JSON.parse(raw) as AlipayPending
    if (!parsed || typeof parsed.createdAt !== 'number') {
      return null
    }
    if (Date.now() - parsed.createdAt > PENDING_MAX_AGE) {
      localStorage.removeItem(KEY_PENDING)
      return null
    }
    return parsed
  } catch {
    return null
  }
}

export const setAlipayPending = (pending: AlipayPending): void => {
  try {
    localStorage.setItem(KEY_PENDING, JSON.stringify(pending))
  } catch {
    // 存储不可用时本次页面仍可轮询（内存状态由调用方持有）
  }
}

export const clearAlipayPending = (): void => {
  try {
    localStorage.removeItem(KEY_PENDING)
  } catch {
    // 忽略
  }
}

const readString = (value: unknown): string | undefined =>
  typeof value === 'string' && value.trim() ? value : undefined

const createOrder = async (
  path: string,
  amountMicro: number,
  device: AlipayDevice
): Promise<Record<string, unknown>> => {
  const { apiFetch } = await import('./account.js')
  return (await apiFetch(path, {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      'X-Gravbit-Device': device,
    },
    body: JSON.stringify({ amount_micro: amountMicro }),
  })) as Record<string, unknown>
}

/** 统一端点尚未上线的旧 gate 返回 404 时回退旧 page 端点（仅此一种情况） */
const isNotFound = (error: unknown): boolean =>
  !!error && typeof error === 'object' && (error as { status?: unknown }).status === 404

/**
 * 创建在线支付订单（金额=微元整数）。
 * 新 gate：POST recharge/alipay + X-Gravbit-Device，服务端自动选 wap/page；
 * 旧 gate：统一端点 404 时回退 recharge/alipay/page。响应兼容 pay_url/payUrl/url 与 form/form_html。
 */
export const createAlipayPageOrder = async (amountMicro: number): Promise<AlipayPageOrder> => {
  const device = alipayDevice()
  let body: Record<string, unknown>
  try {
    body = await createOrder('recharge/alipay', amountMicro, device)
  } catch (error) {
    if (!isNotFound(error)) {
      throw error
    }
    body = await createOrder('recharge/alipay/page', amountMicro, device)
  }
  const order = (body.order ?? {}) as Record<string, unknown>
  const orderId =
    readString(order.id) ?? readString(body.order_id) ?? readString(body.orderId) ?? null
  const outTradeNo =
    readString(body.out_trade_no) ??
    readString(body.outTradeNo) ??
    readString(order.out_trade_no) ??
    readString(order.external_id) ??
    null
  const pending: AlipayPending = {
    orderId,
    outTradeNo,
    amountMicro,
    createdAt: Date.now(),
  }
  return {
    pending,
    payUrl: readString(body.pay_url) ?? readString(body.payUrl) ?? readString(body.url) ?? readString(body.redirect_url),
    form: readString(body.form) ?? readString(body.form_html),
  }
}

/** 跳转收银台：优先 pay_url；仅有自提交表单时整页写入（表单自动提交） */
export const launchAlipayCheckout = (order: { payUrl?: string; form?: string }): void => {
  if (order.payUrl) {
    window.location.assign(order.payUrl)
    return
  }
  if (order.form) {
    document.open()
    document.write(order.form)
    document.close()
    return
  }
  throw new Error(translate('accountAlipayNoRedirect'))
}

const fetchOrders = async (): Promise<RechargeOrder[]> => {
  const { apiFetch } = await import('./account.js')
  const body = (await apiFetch('recharge/orders', undefined, { silent: true })) as {
    orders?: RechargeOrder[]
  }
  return Array.isArray(body.orders) ? body.orders : []
}

/** #133：手填支付宝账单里的“订单号”（trade_no），后端查询后入账。 */
export const claimAlipayTrade = async (tradeNo: string): Promise<Record<string, unknown>> => {
  const { apiFetch } = await import('./account.js')
  return (await apiFetch('recharge/alipay/claim', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ trade_no: tradeNo.trim() }),
  })) as Record<string, unknown>
}

/** 当前 pending 订单的最新状态；找不到时按创建时间兜底匹配最近的 alipay 订单 */
export const checkAlipayPending = async (): Promise<'pending' | 'paid' | 'failed' | 'none'> => {
  const pending = getAlipayPending()
  if (!pending) {
    return 'none'
  }
  let orders: RechargeOrder[]
  try {
    orders = await fetchOrders()
  } catch {
    return 'pending'
  }
  let matched = pending.orderId ? orders.find((order) => order.id === pending.orderId) : undefined
  if (!matched && pending.outTradeNo) {
    matched = orders.find((order) => order.external_id === pending.outTradeNo)
  }
  if (!matched) {
    matched = orders.find(
      (order) =>
        (order.channel === 'alipay_page' ||
          order.channel === 'alipay_wap' ||
          order.channel === 'alipay') &&
        (order.status === 'pending' || order.status === 'paid') &&
        (Date.parse(order.created_at ?? '') || 0) >= pending.createdAt - 60_000
    )
  }
  if (!matched) {
    return Date.now() - pending.createdAt > PENDING_MAX_AGE ? 'failed' : 'pending'
  }
  if (matched.status === 'paid') {
    return 'paid'
  }
  if (matched.status === 'cancelled' || matched.status === 'expired') {
    return 'failed'
  }
  return 'pending'
}

let watching = false

/**
 * 返回站点/启动时调用：解析支付返回参数（有则打开账户页），并对 pending 订单轮询。
 * paid → 刷新余额与今日消费并提示；cancelled/expired → 提示可重试。
 */
export const startAlipayRechargeWatcher = (): void => {
  // #229：BYOK 免登录零 gate 请求；即使有历史 pending 也不轮询
  if (__JINGLIAO_EDITION__ === 'family' && getMode() === 'byok') {
    return
  }
  if (watching) {
    return
  }
  watching = true
  let returnStatus: string | null = null
  try {
    const params = new URLSearchParams(window.location.search)
    // gate #069：支付宝返回 302 到 returnUrl，带 recharge_order / recharge_status
    const orderParam =
      params.get('recharge_order') ??
      params.get('order') ??
      params.get('order_id') ??
      params.get('out_trade_no')
    returnStatus = params.get('recharge_status')
    const returned =
      returnStatus !== null ||
      params.get('recharge') !== null ||
      orderParam !== null
    if (returned) {
      const current = getAlipayPending()
      if (orderParam && !current) {
        setAlipayPending({
          orderId: orderParam,
          outTradeNo: params.get('out_trade_no'),
          amountMicro: 0,
          createdAt: Date.now(),
        })
      }
      void import('../../components/settings/settingsDialogState.js').then((m) => m.openSettings('account'))
      // 返回即失败：不必轮询，直接提示可重试
      if (returnStatus && ['cancelled', 'invalid', 'not_found', 'refunded'].includes(returnStatus)) {
        clearAlipayPending()
        void import('../../components/base/toastState.js').then((m) =>
          m.showToast({ key: 'accountAlipayFailed', type: 'error' })
        )
        watching = false
        return
      }
    }
    if (!getAlipayPending()) {
      watching = false
      return
    }
  } catch {
    // URL 解析失败按无返回处理
  }

  void (async () => {
    try {
      for (let attempt = 0; attempt < POLL_LIMIT; attempt++) {
        if (!getAlipayPending()) {
          return
        }
        const status = await checkAlipayPending()
        if (status === 'paid') {
          clearAlipayPending()
          const { refreshBalance } = await import('./account.js')
          await refreshBalance()
          const { showToast } = await import('../../components/base/toastState.js')
          showToast({ key: 'accountAlipayPaid' })
          return
        }
        if (status === 'failed') {
          clearAlipayPending()
          const { showToast } = await import('../../components/base/toastState.js')
          showToast({ key: 'accountAlipayFailed', type: 'error' })
          return
        }
        if (status === 'none') {
          return
        }
        await new Promise((resolve) => setTimeout(resolve, POLL_INTERVAL))
      }
    } finally {
      watching = false
    }
  })()
}
