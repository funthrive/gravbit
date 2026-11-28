// 本机用量台账：按会话/按日累计 token 与费用（存 localStorage，不跨设备同步）
import type { MessageUsage } from '../api/types.js'

/** 每百万 token 高峰价（元）；错峰=一半。官方价格表 2026-11。 */
const PRICES: Record<string, { hit: number; miss: number; out: number }> = {
  'deepseek-flash': { hit: 0.02, miss: 2, out: 8 },
  'deepseek-v4-pro': { hit: 0.3, miss: 9, out: 27 },
}
const OFF_PEAK_FACTOR = 0.5

/** 北京时间工作日 9:00-12:00、14:00-18:00 为高峰（法定节假日未纳入，按周一至周五近似） */
export const isPeakNow = (now = new Date()): boolean => {
  const bj = new Date(now.getTime() + (now.getTimezoneOffset() + 480) * 60000)
  const day = bj.getDay()
  const mins = bj.getHours() * 60 + bj.getMinutes()
  const weekday = day >= 1 && day <= 5
  const inWindow = (mins >= 540 && mins < 720) || (mins >= 840 && mins < 1080)
  return weekday && inWindow
}

export const currentPricePerM = (model: string): { hit: number; miss: number; out: number } => {
  const base = PRICES[model] ?? { hit: 0, miss: 0, out: 0 }
  const f = isPeakNow() ? 1 : OFF_PEAK_FACTOR
  return { hit: base.hit * f, miss: base.miss * f, out: base.out * f }
}

export type SessionUsage = { ti: number; to: number; cr: number; cc: number; cost: number }
type Ledger = { sessions: Record<string, SessionUsage>; days: Record<string, SessionUsage>; totalCost: number }
const KEY = 'chat-demo:usage-ledger'
const KEY_BALANCE = 'chat-demo:balance-base'
const emptyU = (): SessionUsage => ({ ti: 0, to: 0, cr: 0, cc: 0, cost: 0 })
const readLedger = (): Ledger => {
  try {
    const l = JSON.parse(localStorage.getItem(KEY) ?? 'null')
    if (l && l.sessions && l.days) return l
  } catch {}
  return { sessions: {}, days: {}, totalCost: 0 }
}
const writeLedger = (l: Ledger) => {
  try {
    localStorage.setItem(KEY, JSON.stringify(l))
  } catch {
    // 隐私模式/配额满：台账写失败不能影响本轮回答完成
  }
}
const dayKey = (now = new Date()) => {
  const bj = new Date(now.getTime() + (now.getTimezoneOffset() + 480) * 60000)
  return bj.toISOString().slice(0, 10)
}

export function addUsage(sessionId: string, model: string, u: MessageUsage): SessionUsage {
  const perM = currentPricePerM(model)
  const ti = u.input_tokens ?? 0
  const cc = u.cache_creation_input_tokens ?? 0
  const cr = u.cache_read_input_tokens ?? 0
  const to = u.output_tokens ?? 0
  const cost = ((ti + cc) * perM.miss + cr * perM.hit + to * perM.out) / 1e6
  const l = readLedger()
  const s = l.sessions[sessionId] ?? emptyU()
  s.ti += ti; s.to += to; s.cr += cr; s.cc += cc; s.cost += cost
  l.sessions[sessionId] = s
  const d = dayKey()
  const dd = l.days[d] ?? emptyU()
  dd.ti += ti; dd.to += to; dd.cr += cr; dd.cc += cc; dd.cost += cost
  l.days[d] = dd
  l.totalCost += cost
  writeLedger(l)
  return s
}

export const sessionUsage = (sessionId: string): SessionUsage | null => readLedger().sessions[sessionId] ?? null
export const todayUsage = (): SessionUsage => readLedger().days[dayKey()] ?? emptyU()
export const totalCost = (): number => readLedger().totalCost
export const balanceBaseline = (): number => Number(localStorage.getItem(KEY_BALANCE) ?? 0) || 0
export const setBalanceBaseline = (v: number) => localStorage.setItem(KEY_BALANCE, String(v))
/** 估算余额 = 基线 − 累计花费；未设基线返回 null */
export const estimatedBalance = (): number | null => {
  const b = balanceBaseline()
  return b > 0 ? b - totalCost() : null
}
