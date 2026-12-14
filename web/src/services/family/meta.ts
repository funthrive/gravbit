// Gravbit meta 驱动（统括缺陷批 #5/#6/#7）：models/prices/config 从 /api/v1/meta、/api/v1/config 拉取；
// 模型下拉选项=公开 id（wire 平台模式只发公开 id，BYOK 映射回官方 id——服务端失配 fallback 会静默错计费）；
// 价格为契约扁平单值 {id: micro_yuan_per_1k}；meta 刷新=定时 60s+回前台（§7）。
import { create } from 'zustand'
import { apiFetch, isFamilyEdition } from './account.js'
import { getMode } from './byok.js'

const SELECTED_KEY = 'chat-demo:model-public-id'

export type PublicModel = { id: string; name: string; vision: boolean }
export type PeakWindow = [string, string]
export type PeakSchedule = {
  tz: string
  /** 0=周日，1=周一…6=周六，与 gate 一致 */
  days: number[]
  windows: PeakWindow[]
  display: string
}
export type PeakInfo = {
  display: string
  multiplier: number | null
  offpeakMultiplier: number | null
  memberPeakMultiplier: number | null
  memberOffpeakMultiplier: number | null
  schedule: PeakSchedule
}

type MetaState = {
  models: PublicModel[]
  /** 契约新形状：prices={公开id: micro_yuan_per_1k} 扁平单值 */
  prices: Record<string, number>
  config: Record<string, unknown> | null
  peak: PeakInfo
  /** #194：当前选中的公开模型 id；必须进 store，否则空 setState 不触发订阅组件重渲染 */
  selectedModel: string | null
}

export const DEFAULT_PEAK: PeakInfo = {
  display: '',
  multiplier: null,
  offpeakMultiplier: null,
  memberPeakMultiplier: null,
  memberOffpeakMultiplier: null,
  schedule: {
    tz: 'Asia/Shanghai',
    days: [1, 2, 3, 4, 5],
    windows: [
      ['09:00', '12:00'],
      ['14:00', '18:00'],
    ],
    display: '工作日 09:00–12:00、14:00–18:00（UTC+8）',
  },
}

/** 读取本机已选公开模型 id（存储不可用时视为未选） */
const readSelectedModel = (): string | null => {
  try {
    return localStorage.getItem(SELECTED_KEY)
  } catch {
    return null
  }
}

export const useMeta = create<MetaState>(() => ({
  models: [],
  prices: {},
  config: null,
  peak: DEFAULT_PEAK,
  selectedModel: readSelectedModel(),
}))

const DAY_INDEX: Record<string, number> = { Sun: 0, Mon: 1, Tue: 2, Wed: 3, Thu: 4, Fri: 5, Sat: 6 }
const TIME_RE = /^([01]\d|2[0-3]):([0-5]\d)$/

const toMinutes = (value: string): number => {
  const match = TIME_RE.exec(String(value || ''))
  return match ? Number(match[1]) * 60 + Number(match[2]) : -1
}

/** gate #165 peak.schedule 解析；字段缺失/非法时回退默认工作日口径。 */
const normalizeSchedule = (raw: unknown, fallbackDisplay: string): PeakSchedule => {
  const base = DEFAULT_PEAK.schedule
  const display =
    raw && typeof raw === 'object' && typeof (raw as { display?: unknown }).display === 'string'
      ? String((raw as { display: string }).display).trim() || fallbackDisplay
      : fallbackDisplay
  if (!raw || typeof raw !== 'object') {
    return { ...base, display }
  }
  const body = raw as { tz?: unknown; days?: unknown; windows?: unknown }
  let tz = base.tz
  if (typeof body.tz === 'string' && body.tz.trim()) {
    try {
      new Intl.DateTimeFormat('en-US', { timeZone: body.tz.trim() }).format(new Date())
      tz = body.tz.trim()
    } catch {
      tz = base.tz
    }
  }
  let days = base.days
  if (Array.isArray(body.days)) {
    days = [...new Set(body.days.map(Number).filter((d) => Number.isInteger(d) && d >= 0 && d <= 6))].sort(
      (a, b) => a - b
    )
  }
  let windows = base.windows
  if (Array.isArray(body.windows)) {
    windows = body.windows
      .filter((item): item is [unknown, unknown] => Array.isArray(item) && item.length === 2)
      .map((item) => [String(item[0]), String(item[1])] as PeakWindow)
      .filter(([start, end]) => toMinutes(start) >= 0 && toMinutes(end) >= 0 && toMinutes(start) < toMinutes(end))
      .sort((a, b) => toMinutes(a[0]) - toMinutes(b[0]))
  }
  return { tz, days, windows, display }
}

const scheduleFormatter = (tz: string): Intl.DateTimeFormat => {
  const options: Intl.DateTimeFormatOptions = {
    timeZone: tz,
    weekday: 'short',
    hour: '2-digit',
    minute: '2-digit',
    hourCycle: 'h23',
  }
  try {
    return new Intl.DateTimeFormat('en-US', options)
  } catch {
    return new Intl.DateTimeFormat('en-US', { ...options, timeZone: DEFAULT_PEAK.schedule.tz })
  }
}

const isPeakWithFormatter = (
  schedule: PeakSchedule,
  formatter: Intl.DateTimeFormat,
  now: Date
): boolean => {
  if (!schedule.windows.length || !schedule.days.length) {
    return false
  }
  const parts = formatter.formatToParts(now)
  const get = (type: Intl.DateTimeFormatPartTypes) =>
    parts.find((part) => part.type === type)?.value ?? ''
  const day = DAY_INDEX[get('weekday')]
  if (day === undefined || !schedule.days.includes(day)) {
    return false
  }
  const mins = (Number(get('hour')) % 24) * 60 + Number(get('minute'))
  return schedule.windows.some(([start, end]) => mins >= toMinutes(start) && mins < toMinutes(end))
}

/** 按 meta schedule 判断当前是否峰时（tz/days/windows） */
export const isPeakAt = (schedule: PeakSchedule = DEFAULT_PEAK.schedule, now = new Date()): boolean =>
  isPeakWithFormatter(schedule, scheduleFormatter(schedule.tz), now)

/** 下一个峰谷切换分钟的时间戳（最多扫描 7 天）；无切换返回 null。 */
export const nextPeakBoundary = (
  schedule: PeakSchedule = DEFAULT_PEAK.schedule,
  now = new Date()
): number | null => {
  if (!schedule.days.length || !schedule.windows.length) return null
  const formatter = scheduleFormatter(schedule.tz)
  const current = isPeakWithFormatter(schedule, formatter, now)
  let at = Math.floor(now.getTime() / 60_000) * 60_000 + 60_000
  // 7 天覆盖跨周末/跨天；窗口为分钟精度。
  for (let i = 0; i < 7 * 24 * 60; i++, at += 60_000) {
    if (isPeakWithFormatter(schedule, formatter, new Date(at)) !== current) {
      return at
    }
  }
  return null
}

/**
 * 账户页价格展示（令 #105，仅显示）：micro_yuan_per_1k → `¥x.xxx/K`。
 * ≥0.005 按 0.005 步进四舍五入；<0.005 按 0.001 步进，最低 0.001。
 * 例：7046 → ¥0.005/K；26364 → ¥0.025/K；1000/5000/10000/15000/25000 → 0.001/0.005/0.010/0.015/0.025。
 */
export const formatPricePerK = (microYuanPer1k: number): string => {
  const micro = Number.isFinite(microYuanPer1k) ? Math.max(0, microYuanPer1k) : 0
  const rounded =
    micro >= 5000
      ? Math.round(micro / 5000) * 5000
      : Math.max(1000, Math.round(micro / 1000) * 1000)
  return `￥${(rounded / 1_000_000).toFixed(3)}/K`
}

/** meta 未返回时的公开 id 兜底（id 仍为 wire id；展示名去品牌前缀） */
export const FALLBACK_MODELS: PublicModel[] = [
  { id: 'DeepSeek-V4-Flash', name: 'V4-Flash', vision: true },
  { id: 'DeepSeek-V4-Pro', name: 'V4-Pro', vision: false },
]

/** 展示名去品牌前缀（wire id 不变）；服务端未更新时也保证 UI 合规 */
const displayModelName = (name: string): string => {
  const stripped = name.replace(/^\s*DeepSeek[- ]*/i, '').trim()
  return stripped || name
}

export const getPublicModels = (): PublicModel[] => {
  const { models } = useMeta.getState()
  return models.length > 0 ? models : FALLBACK_MODELS
}

/** 当前选中的公开模型 id；无效/未选回落首源（Flash） */
export const getSelectedPublicModel = (): string => {
  const saved = useMeta.getState().selectedModel ?? readSelectedModel()
  const models = getPublicModels()
  return saved && models.some((m) => m.id === saved) ? saved : models[0].id
}

/** #194：写 localStorage（键名不变）+ store selectedModel，订阅组件才会即时重渲染 */
export const setSelectedPublicModel = (id: string): void => {
  try {
    localStorage.setItem(SELECTED_KEY, id)
  } catch {
    // 存储不可用时仍更新内存状态
  }
  useMeta.setState({ selectedModel: id })
}

/** 公开 id → 官方 wire id（BYOK 直连官方时使用；服务端平台模式直接收公开 id） */
export const publicToWireModel = (publicId: string): string =>
  /pro/i.test(publicId) ? 'deepseek-v4-pro' : 'deepseek-flash'

/** 发送请求的模型 id：平台=公开 id；BYOK=官方 wire id（按公开 id 映射） */
export const resolveRequestModel = (fallback: string): string => {
  if (__JINGLIAO_EDITION__ !== 'family') {
    return fallback
  }
  const selected = getSelectedPublicModel()
  return getMode() === 'byok' ? publicToWireModel(selected) : selected
}

export const refreshMeta = async (): Promise<void> => {
  try {
    const body = (await apiFetch('meta', undefined, { silent: true })) as {
      models?: { id?: string; name?: string; vision?: boolean }[]
      prices?: Record<string, unknown>
      peak?: {
        display?: unknown
        multiplier?: unknown
        peak_multiplier?: unknown
        offpeakMultiplier?: unknown
        memberPeakMultiplier?: unknown
        memberOffpeakMultiplier?: unknown
        schedule?: unknown
      }
      peakMultiplier?: unknown
      recharge?: { alipay_max_micro?: unknown; alipay_max_display?: unknown }
    }
    const models: PublicModel[] = (body.models ?? [])
      .filter((m) => typeof m?.id === 'string' && typeof m?.name === 'string')
      .map((m) => ({ id: m.id as string, name: displayModelName(m.name as string), vision: !!m.vision }))
    const prices: Record<string, number> = {}
    for (const [id, value] of Object.entries(body.prices ?? {})) {
      if (typeof value === 'number' && Number.isFinite(value)) {
        prices[id] = value
      }
    }
    const rawMultiplier =
      body.peak?.multiplier ?? body.peak?.peak_multiplier ?? body.peakMultiplier
    const factor = (value: unknown): number | null => {
      const n = Number(value)
      return Number.isFinite(n) && n > 0 ? Number(n.toPrecision(10)) : null
    }
    const display =
      typeof body.peak?.display === 'string' && body.peak.display.trim()
        ? body.peak.display.trim()
        : DEFAULT_PEAK.display
    useMeta.setState({
      models,
      prices,
      peak: {
        display,
        multiplier: factor(rawMultiplier),
        offpeakMultiplier: factor(body.peak?.offpeakMultiplier),
        memberPeakMultiplier: factor(body.peak?.memberPeakMultiplier),
        memberOffpeakMultiplier: factor(body.peak?.memberOffpeakMultiplier),
        schedule: normalizeSchedule(body.peak?.schedule, display),
      },
    })
  } catch {
    // 拉取失败保留上次（首次失败由 FALLBACK 兜底）
  }
}

export const refreshConfig = async (): Promise<void> => {
  try {
    const body = (await apiFetch('config', undefined, { silent: true })) as Record<string, unknown>
    useMeta.setState({ config: body })
  } catch {
    // 失败静默
  }
}

let started = false
/** meta/config 刷新：60 秒定时+回前台（§7）；BYOK/非 family 不跑 */
export const startMetaPolling = (): void => {
  if (!isFamilyEdition() || getMode() === 'byok' || started) {
    return
  }
  started = true
  void refreshMeta()
  void refreshConfig()
  setInterval(() => {
    void refreshMeta()
    void refreshConfig()
  }, 60_000)
  document.addEventListener('visibilitychange', () => {
    if (document.visibilityState === 'visible') {
      void refreshMeta()
      void refreshConfig()
    }
  })
}
