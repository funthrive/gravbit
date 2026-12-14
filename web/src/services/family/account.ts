// 家人版账户服务（CONTRACT.md v1 补丁）：仅 family 构建引用，main 构建经常量折叠后零残留。
// 统一约定：X-Client 客户端标识；错误体 {error:{code,message}}；401 → 整页跳 /login（后端渲染页）；
// 金额一律微元整数（1e-6 元），wire 字段 *_micro；展示优先用服务端 *_display 字符串，不自作换算。
import { create } from 'zustand'
import type { HTMLAttributes } from 'react'
import type { TranslationKey } from '../../i18n/index.js'
import { postFormWithProgress, XhrNetworkError, type UploadProgress } from '../xhr.js'
import { ACCOUNT_DATA_EPOCH_KEY, getMode, invalidateAccountData, KEY_CLEAR_NOTIFIED, KEY_CLEAR_PENDING } from './byok.js'
import { getContinuationShareId } from './conversationShareLink.js'

/** 是否家人版构建（main 构建下恒为 false，相关代码被消除） */
export const isFamilyEdition = (): boolean => __JINGLIAO_EDITION__ === 'family'

export class FamilyApiError extends Error {
  constructor(
    readonly code: string,
    message: string,
    readonly status: number
  ) {
    super(message)
    this.name = 'FamilyApiError'
  }
}

let redirecting = false
/** 会话过期：整页跳转后端渲染的登录页；防循环（跳转中或已在登录页时跳过） */
export const redirectToLogin = (): void => {
  if (redirecting || window.location.pathname === '/login') {
    return
  }
  redirecting = true
  const shareId = isFamilyEdition() ? getContinuationShareId(new URL(window.location.href)) : null
  window.location.assign(shareId ? `/login?continueShare=${shareId}` : '/login')
}

const readError = async (response: Response): Promise<FamilyApiError> => {
  let code = 'UNKNOWN'
  let message = response.statusText
  try {
    const body = (await response.json()) as { error?: { code?: string; message?: string } }
    code = body.error?.code ?? code
    message = body.error?.message ?? message
  } catch {
    // 非 JSON 错误体保持状态文本
  }
  return new FamilyApiError(code, message, response.status)
}

// —— 联调前 UI 验收用 mock（默认关；family 构建下 localStorage 置 chat-demo:family-mock=1 才生效） ——

const MICRO_YUAN = 1_000_000
let mockBalanceMicro = 12_340_000

const mock = async (path: string, init?: RequestInit): Promise<unknown> => {
  await new Promise((resolve) => setTimeout(resolve, 200))
  const yuan = (v: number) => (v / MICRO_YUAN).toFixed(2)
  if (path === 'me') {
    return {
      id: 'u_mock',
      email: 'demo@family.local',
      email_verified: true,
      phone: '13800138000',
      nickname: '13800138000',
      uid_no: null,
      role: 'member',
      balance_micro: mockBalanceMicro,
      created_at: '2026-11-20T00:00:00+08:00',
    }
  }
  if (path === 'me/nickname' && init?.method === 'POST') {
    const { nickname } = JSON.parse(String(init.body ?? '{}')) as { nickname?: string }
    if (!nickname || nickname.trim().length < 2 || nickname.trim().length > 20) {
      throw new FamilyApiError('INVALID_NICKNAME', 'mock', 400)
    }
    return { ok: true, nickname: nickname.trim() }
  }
  if (path === 'me/avatar' && init?.method === 'POST') {
    return { avatar_url: '/brand/gravbit-mark.svg' }
  }
  if (path === 'me/email/send-code' && init?.method === 'POST') {
    const { email } = JSON.parse(String(init.body ?? '{}')) as { email?: string }
    if (!email || !email.includes('@')) {
      throw new FamilyApiError('BAD_EMAIL', 'mock', 400)
    }
    if (email.includes('taken')) {
      throw new FamilyApiError('EMAIL_TAKEN', 'mock', 409)
    }
    return { ok: true, cooldown: 60 }
  }
  if (path === 'me/email/bind' && init?.method === 'POST') {
    const { email, code } = JSON.parse(String(init.body ?? '{}')) as { email?: string; code?: string }
    if (!email || !email.includes('@')) {
      throw new FamilyApiError('BAD_EMAIL', 'mock', 400)
    }
    if (email.includes('taken')) {
      throw new FamilyApiError('EMAIL_TAKEN', 'mock', 409)
    }
    if (code !== '123456') {
      throw new FamilyApiError('EMAIL_CODE_INVALID', '验证码不正确', 400)
    }
    return { ok: true, email }
  }
  if (path === 'me/balance') {
    const dayEnd = new Date()
    dayEnd.setHours(24, 0, 0, 0)
    return {
      balance_micro: mockBalanceMicro,
      today_cost_micro: 230_000,
      total_cost_micro: 1_567_800,
      balance_display: `¥${yuan(mockBalanceMicro)}`,
      tokens_today: 21_345,
      tokens_total: 458_100,
      temp_flash_tokens: 1_000_000,
      temp_expires_at: Math.floor(dayEnd.getTime() / 1000),
      currency: 'CNY',
      unit: 'micro_yuan',
    }
  }
  if (path === 'redeem' && init?.method === 'POST') {
    const { code } = JSON.parse(String(init.body ?? '{}')) as { code?: string }
    const upper = (code ?? '').toUpperCase()
    if (upper.startsWith('BAD')) throw new FamilyApiError('CODE_NOT_FOUND', 'mock', 400)
    if (upper.startsWith('USED')) throw new FamilyApiError('CODE_USED', 'mock', 409)
    if (upper.startsWith('OLD')) throw new FamilyApiError('CODE_EXPIRED', 'mock', 400)
    mockBalanceMicro += 50 * MICRO_YUAN
    return { amount_micro: 50 * MICRO_YUAN, balance_micro: mockBalanceMicro, balance_display: `¥${yuan(mockBalanceMicro)}` }
  }
  if (path === 'redeem/history') {
    return {
      items: [
        { amount_micro: 50 * MICRO_YUAN, amount_display: '¥50.00', note: '', created_at: '2026-11-20T09:00:00+08:00' },
        { amount_micro: 30 * MICRO_YUAN, amount_display: '¥30.00', note: '', created_at: '2026-11-19T21:30:00+08:00' },
      ],
    }
  }
  if (path === 'privacy/delete-my-data' && init?.method === 'POST') {
    return { ok: true }
  }
  if (path === 'privacy/delete-account-quote') {
    return {
      ok: true,
      blockers: [],
      gift_clear_micro: mockBalanceMicro,
      temp_clear_micro: 0,
      temp_clear_flash_tokens: 1_000_000,
      recharge_refund_micro: 0,
      membership_refund_micro: 0,
      membership_temp_deduct_micro: 0,
      total_refund_micro: 0,
      gift_clear_display: `¥${yuan(mockBalanceMicro)}`,
      temp_clear_display: '0.00',
      recharge_refund_display: '¥0.00',
      membership_refund_display: '¥0.00',
      membership_temp_deduct_display: '¥0.00',
      total_refund_display: '¥0.00',
    }
  }
  if (path === 'privacy/delete-my-account' && init?.method === 'POST') {
    return { ok: true }
  }
  throw new FamilyApiError('UNKNOWN', `mock 未覆盖 ${path}`, 404)
}

const mockEnabled = (): boolean =>
  isFamilyEdition() && localStorage.getItem('chat-demo:family-mock') === '1'

/** /api/v1/* 统一请求：X-Client 标识 + 平台模式会话过期整页跳登录 + 统一错误体解析。
 * silent=后台轮询：401 只抛错不跳转（公开入口欢迎页不因轮询被弹回登录，避免强制跳转循环）。
 * onUploadProgress 仅用于 FormData 上传（XHR），普通 JSON 请求仍走 fetch。 */
export const apiFetch = async (
  path: string,
  init?: RequestInit,
  options?: {
    silent?: boolean
    onUploadProgress?: UploadProgress
    onUploadComplete?: () => void
  }
): Promise<unknown> => {
  if (mockEnabled()) {
    return mock(path, init)
  }
  // BYOK 模式与 gate 后端完全隔离：不发任何 /api/v1 请求（防会话 id/时间/IP 外泄），也不触发 401 跳登录
  if (getMode() === 'byok') {
    throw new FamilyApiError('BYOK_OFFLINE', 'BYOK 模式不调用服务器', 0)
  }
  const url = `/api/v1/${path.replace(/^\/+/, '')}`
  const headers = { 'X-Client': 'web', ...(init?.headers ?? {}) }
  let response: Response
  if (options?.onUploadProgress && init?.body instanceof FormData) {
    try {
      response = await postFormWithProgress(url, init.body, {
        headers,
        signal: init.signal ?? undefined,
        onProgress: options.onUploadProgress,
        onUploadComplete: options.onUploadComplete,
      })
    } catch (error) {
      if (error instanceof XhrNetworkError) {
        throw new FamilyApiError('NETWORK', error.message, 0)
      }
      throw error
    }
  } else {
    response = await fetch(url, { ...init, headers })
  }
  if (response.status === 401) {
    // BYOK 模式与静默轮询都不跳转（BYOK 无账号会话概念；轮询失败保持当前界面）
    if (!options?.silent && getMode() === 'platform') {
      redirectToLogin()
    }
    throw new FamilyApiError('UNAUTHORIZED', '', 401)
  }
  if (!response.ok) {
    throw await readError(response)
  }
  return response.json()
}

// —— 壳桥接挂钩（CONTRACT.md §9）：family 构建挂 data-shell，main 构建零影响 ——

export const shellAttr = (
  name: 'header' | 'sidebar-toggle' | 'composer' | 'settings' | 'avatar' | 'search'
): HTMLAttributes<HTMLElement> =>
  isFamilyEdition() ? ({ 'data-shell': name } as unknown as HTMLAttributes<HTMLElement>) : {}

/**
 * W-13（令 #040）：账号数据隔离——清空本机全部历史与设置（会话/图片缓存=IndexedDB，设置=chat-demo:* 键）。
 * 平台登出、BYOK 进入/退出时调用：切换账号不得看到上一账号的会话、设置、图片缓存；BYOK 与平台数据互不混入。
 * 登录后以服务器数据为准（清空后由同步拉取恢复当前账号历史）。
 */
export const clearAllAccountData = async (): Promise<void> => {
  invalidateAccountData()
  try {
    await new Promise<void>((resolve) => {
      const request = indexedDB.deleteDatabase('chat-demo')
      request.onsuccess = () => resolve()
      request.onerror = () => resolve()
      request.onblocked = () => resolve()
    })
  } catch {
    // 删除失败不阻塞登出（下次登录 pull 仍以服务器为准）
  }
  try {
    const keys: string[] = []
    for (let i = 0; i < localStorage.length; i++) {
      const key = localStorage.key(i)
      if (key && key.startsWith('chat-demo:') && key !== ACCOUNT_DATA_EPOCH_KEY) {
        keys.push(key)
      }
    }
    for (const key of keys) {
      localStorage.removeItem(key)
    }
  } catch {
    // 存储不可用：跳过
  }
  try {
    sessionStorage.removeItem(KEY_CLEAR_NOTIFIED)
    sessionStorage.removeItem(KEY_CLEAR_PENDING)
  } catch {
    // 存储不可用：跳过
  }
}

// —— 账户状态（角标与设置里的账户页共用一份轮询） ——

export type BalanceInfo = {
  balanceMicro: number
  todayCostMicro: number
  totalCostMicro: number
  balanceDisplay: string | null
  /** 属主定案：今日 token 总数聚合（后端 me/balance.tokens_today，缺省不显示） */
  tokensTodayDisplay: string | null
  /** 累计 token 总数（次级小字，tokens_total 缺省不显示） */
  tokensTotalDisplay: string | null
  /** 每日赠送的 Flash Token 余量。 */
  tempFlashTokens: number
  /** 赠送 Token 到期时间，以毫秒计。 */
  tempExpiresAt: number | null
}

export const useFamilyAccount = create<{
  balance: BalanceInfo | null
  email: string | null
  phone: string | null
  emailVerified: boolean
  uidNo: string | null
  payRef: string | null
  nickname: string | null
  avatarUrl: string | null
}>(() => ({ balance: null, email: null, phone: null, emailVerified: false, uidNo: null, payRef: null, nickname: null, avatarUrl: null }))

// BYOK 本地昵称/头像（仅存本设备）
const LOCAL_NICKNAME = 'chat-demo:nickname'
const LOCAL_AVATAR = 'chat-demo:avatar'

/** token 数友好显示：≥1000 用 K（1 位小数） */
export const formatTokens = (count: number): string =>
  count >= 1000 ? (count / 1000).toFixed(1) + 'K' : String(count)

/** 微元整数 → 元字符串。仅用于服务端未给 *_display 的字段（如今日/累计花费）兜底 */
export const formatMicro = (micro: number): string => (micro / MICRO_YUAN).toFixed(2)

/** #262：temp_expires_at epoch 秒/毫秒兼容归一（毫秒） */
const toEpochMs = (value: unknown): number | null => {
  const number = Number(value)
  if (!Number.isFinite(number) || number <= 0) {
    return null
  }
  return number > 1e12 ? number : number * 1000
}

export const refreshBalance = async (): Promise<void> => {
  try {
    const body = (await apiFetch('me/balance', undefined, { silent: true })) as {
      balance_micro?: number
      today_cost_micro?: number
      total_cost_micro?: number
      balance_display?: string
      tokens_today?: number
      tokens_today_display?: string
      tokens_total?: number
      tokens_total_display?: string
      temp_flash_tokens?: number
      temp_expires_at?: number | string | null
    }
    useFamilyAccount.setState({
      balance: {
        balanceMicro: body.balance_micro ?? 0,
        todayCostMicro: body.today_cost_micro ?? 0,
        totalCostMicro: body.total_cost_micro ?? 0,
        balanceDisplay: typeof body.balance_display === 'string' ? body.balance_display : null,
        tokensTodayDisplay:
          typeof body.tokens_today_display === 'string'
            ? body.tokens_today_display
            : typeof body.tokens_today === 'number'
              ? formatTokens(body.tokens_today)
              : null,
        tokensTotalDisplay:
          typeof body.tokens_total_display === 'string'
            ? body.tokens_total_display
            : typeof body.tokens_total === 'number'
              ? formatTokens(body.tokens_total)
              : null,
        tempFlashTokens: readFlashTokens(body.temp_flash_tokens),
        tempExpiresAt: toEpochMs(body.temp_expires_at),
      },
    })
  } catch {
    // 失败保留上次数据；401 已整页跳登录
  }
}

const refreshMe = async (): Promise<void> => {
  try {
    const body = (await apiFetch('me', undefined, { silent: true })) as {
      email?: string | null
      phone?: string | null
      email_verified?: boolean
      uid_no?: string | null
      pay_ref?: string
      nickname?: string
      avatar_url?: string
    }
    useFamilyAccount.setState({
      email: body.email ?? null,
      phone: body.phone ?? null,
      emailVerified: body.email_verified === true || !!body.email,
      uidNo: typeof body.uid_no === 'string' && body.uid_no ? body.uid_no : null,
      payRef: body.pay_ref ?? null,
      nickname: body.nickname ?? localStorage.getItem(LOCAL_NICKNAME) ?? null,
      avatarUrl: body.avatar_url ?? localStorage.getItem(LOCAL_AVATAR) ?? null,
    })
  } catch {
    // 邮箱/充值编号/资料非关键信息，失败静默
  }
}

/** 已登录用户绑定/更换邮箱：发码（purpose=bind）→ 校验绑定；不刷新页面、不丢会话。 */
export const sendBindEmailCode = async (email: string): Promise<{ cooldown?: number }> => {
  const body = (await apiFetch('me/email/send-code', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ email: email.trim() }),
  })) as { cooldown?: number }
  return body
}

export const bindEmail = async (email: string, code: string): Promise<string> => {
  const body = (await apiFetch('me/email/bind', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ email: email.trim(), code: code.trim() }),
  })) as { email?: string }
  const bound = body.email ?? email.trim()
  useFamilyAccount.setState({ email: bound, emailVerified: true })
  return bound
}

/** 保存昵称：平台=PUT /api/v1/me；BYOK=仅本地。NICKNAME_RESERVED 的 message 透传给 UI。 */
export const saveNickname = async (
  nickname: string
): Promise<{ ok: true } | { ok: false; message?: string }> => {
  const trimmed = nickname.trim()
  if (trimmed.length < 2 || trimmed.length > 20) {
    return { ok: false }
  }
  if (mockEnabled()) {
    useFamilyAccount.setState({ nickname: trimmed })
    localStorage.setItem(LOCAL_NICKNAME, trimmed)
    return { ok: true }
  }
  try {
    await apiFetch('me/nickname', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ nickname: trimmed }),
    })
    useFamilyAccount.setState({ nickname: trimmed })
    localStorage.setItem(LOCAL_NICKNAME, trimmed)
    return { ok: true }
  } catch (error) {
    if (error instanceof FamilyApiError && error.code === 'NICKNAME_RESERVED') {
      return { ok: false, message: error.message || '该昵称被系统占用' }
    }
    return { ok: false }
  }
}

/** 本地居中裁方+缩至 512（JPEG q0.9）——上传前预处理，服务端二次压缩 */
export const cropSquare = async (file: File, size = 256): Promise<Blob> => {
  const bitmap = await createImageBitmap(file)
  try {
    const side = Math.min(bitmap.width, bitmap.height)
    const sx = (bitmap.width - side) / 2
    const sy = (bitmap.height - side) / 2
    const canvas = document.createElement('canvas')
    canvas.width = size
    canvas.height = size
    const context = canvas.getContext('2d')
    if (!context) {
      throw new Error('no 2d context')
    }
    context.imageSmoothingQuality = 'high'
    context.drawImage(bitmap, sx, sy, side, side, 0, 0, size, size)
    const blob = await new Promise<Blob | null>((resolve) =>
      canvas.toBlob(resolve, 'image/jpeg', 0.9)
    )
    if (!blob) {
      throw new Error('toBlob failed')
    }
    return blob
  } finally {
    bitmap.close()
  }
}

/** 保存头像（平台=POST /api/v1/me/avatar multipart；BYOK=本地 dataURL）。返回 avatar 展示 URL */
export const saveAvatar = async (file: File): Promise<string> => {
  const square = await cropSquare(file)
  if (mockEnabled()) {
    const dataUrl = await new Promise<string>((resolve) => {
      const reader = new FileReader()
      reader.onload = () => resolve(String(reader.result))
      reader.readAsDataURL(square)
    })
    localStorage.setItem(LOCAL_AVATAR, dataUrl)
    useFamilyAccount.setState({ avatarUrl: dataUrl })
    return dataUrl
  }
  const response = await apiFetch('me/avatar', {
    method: 'POST',
    headers: { 'Content-Type': 'application/octet-stream' },
    // 服务端验裸字节魔数：raw body 即裁方后的图片字节
    body: square,
  })
  const body = response as { avatar_url?: string }
  const url =
    typeof body.avatar_url === 'string' && body.avatar_url
      ? new URL(body.avatar_url, location.origin).href
      : null
  if (!url) {
    throw new FamilyApiError('UNKNOWN', 'avatar_url missing', 500)
  }
  useFamilyAccount.setState({ avatarUrl: url })
  return url
}

let started = false
/** 家人版账户轮询：启动即刷 + 60s + 回前台；由 AccountBadge 挂载时启动（BYOK 免登录不跑） */
export const startAccountPolling = (): void => {
  if (started || (isFamilyEdition() && getMode() === 'byok')) {
    return
  }
  started = true
  void refreshBalance()
  void refreshMe()
  setInterval(() => void refreshBalance(), 60_000)
  document.addEventListener('visibilitychange', () => {
    if (document.visibilityState === 'visible') {
      void refreshBalance()
    }
  })
}

/** 兑换充值码（幂等，契约 §4）。展示一律用服务端 display 串；本地余额状态即时跟随 */
export const redeemCode = async (
  code: string
): Promise<{ amountDisplay: string | null; balanceDisplay: string | null }> => {
  const body = (await apiFetch('redeem', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ code }),
  })) as { amount_micro?: number; balance_micro?: number; balance_display?: string }
  const previous = useFamilyAccount.getState().balance
  if (previous && body.balance_micro !== undefined) {
    useFamilyAccount.setState({
      balance: { ...previous, balanceMicro: body.balance_micro, balanceDisplay: body.balance_display ?? previous.balanceDisplay },
    })
  }
  return {
    amountDisplay: typeof body.amount_micro === 'number' ? `￥${formatMicro(body.amount_micro)}` : null,
    balanceDisplay: typeof body.balance_display === 'string' ? body.balance_display : null,
  }
}

export const readFlashTokens = (value: unknown): number =>
  typeof value === 'number' && Number.isSafeInteger(value) && value > 0 ? value : 0

export type RedeemRecord = {
  amountDisplay: string
  note: string
  createdAt: string | null
  /** #262：topup_ledger kind（'redeem'/'signup_bonus'/'invite_bonus'/'daily_grant'…；旧 gate 无此字段=null） */
  kind: string | null
  grantTokens: number
}

/** 兑换记录（契约定稿 {items:[{amount_micro,amount_display,note,created_at}]}，倒序） */
export const redeemHistory = async (): Promise<RedeemRecord[]> => {
  const body = (await apiFetch('redeem/history', undefined, { silent: true })) as {
    items?: {
      amount_micro?: number
      amount_display?: string
      note?: string
      created_at?: string
      kind?: string
      grant_tokens?: number
    }[]
  }
  return (body.items ?? []).map((item) => ({
    amountDisplay:
      item.amount_display ??
      (typeof item.amount_micro === 'number' ? `￥${formatMicro(item.amount_micro)}` : '—'),
    note: item.note ?? '',
    createdAt: item.created_at ?? null,
    kind: typeof item.kind === 'string' && item.kind ? item.kind : null,
    grantTokens: readFlashTokens(item.grant_tokens),
  }))
}

/** 删除本人会话/同步/设置数据（契约 §10：始终允许，需 confirm 体）。
 *  W-14（令 #052）：成功后清本地并停用自动同步——否则 30s tick 会把本地会话推回服务器=删除被撤销。 */
export const deleteMyData = async (): Promise<void> => {
  const { stopAutoSync } = await import('../chat/syncRemote.js')
  // 先停自动同步并禁止后续 apply，避免删除后仍有拉取/回写把数据带回
  stopAutoSync()
  await apiFetch('privacy/delete-my-data', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ confirm: 'DELETE' }),
  })
  await clearAllAccountData()
}

export type AccountDeleteQuote = {
  ok: boolean
  blockers: string[]
  gift_clear_micro: number
  temp_clear_micro: number
  temp_clear_flash_tokens?: number
  recharge_refund_micro: number
  membership_refund_micro: number
  membership_temp_deduct_micro: number
  total_refund_micro: number
  gift_clear_display: string
  temp_clear_display: string
  recharge_refund_display: string
  membership_refund_display: string
  membership_temp_deduct_display: string
  total_refund_display: string
}

export const getAccountDeleteQuote = async (): Promise<AccountDeleteQuote> =>
  (await apiFetch('privacy/delete-account-quote')) as AccountDeleteQuote

/** 注销账户；成功后清本地并停用自动同步（防删除被 30s 同步撤销）。 */
export const deleteMyAccount = async (): Promise<void> => {
  await apiFetch('privacy/delete-my-account', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ confirm: 'DELETE' }),
  })
  const { stopAutoSync } = await import('../chat/syncRemote.js')
  stopAutoSync()
  await clearAllAccountData()
}

/** 退出登录：POST /logout（契约表单式，WebView 可用）→ **清空本地全部数据**（W-14 令 #052：
 *  AccountBadge 与 Settings 账户页两入口统一走本函数，下一账号不得看到上一账号会话/设置/图片缓存）→ 回登录页。 */
export const logout = async (): Promise<void> => {
  invalidateAccountData()
  const response = await fetch('/logout', { method: 'POST', headers: { 'X-Client': 'web' } })
  if (response.ok || response.status === 401) {
    const { stopAutoSync } = await import('../chat/syncRemote.js')
    stopAutoSync()
    await clearAllAccountData()
    window.location.assign('/login')
    return
  }
  throw await readError(response)
}

const REDEEM_ERROR_KEYS: Record<string, TranslationKey> = {
  CODE_NOT_FOUND: 'accountRedeemCodeNotFound',
  CODE_USED: 'accountRedeemCodeUsed',
  CODE_DISABLED: 'accountRedeemCodeDisabled',
  CODE_EXPIRED: 'accountRedeemCodeExpired',
}

/** 兑换错误码 → 本地化文案 key；契约外错误码返回 null（调用方回退服务端 message） */
export const redeemErrorKey = (error: unknown): TranslationKey | null =>
  error instanceof FamilyApiError ? (REDEEM_ERROR_KEYS[error.code] ?? null) : null
