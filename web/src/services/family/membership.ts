// 令 #183：会员展示（唯一会员，月付/年付；先展示不接支付）。
import { create } from 'zustand'
import { apiFetch, FamilyApiError } from './account.js'

export type MembershipPrice = { priceMicro: number; priceDisplay: string }
export type MembershipBenefit = { id: string; title: string; desc: string }
/** #197：gate #195 结构化计费项（plans.perks 仅返回 enabled 项） */
export type MembershipPerk = {
  item: string
  title: string
  normalDisplay: string
  memberDisplay: string
  /** #262 契约更正：price 模式行可能只下发 price_micro（无 display 串）——用于本地换算兜底 */
  priceMicro: number
  mode: string
}
export type MembershipPlans = {
  enabled: boolean
  name: string
  monthly: MembershipPrice
  annual: MembershipPrice & { monthlyEquivalentDisplay: string }
  benefits: MembershipBenefit[]
  perks: MembershipPerk[]
  /** false=旧 gate（无 perks 字段）→ 回退卡片；true=新 gate → 单表 */
  hasPerks: boolean
  notes: string
}
export type MembershipStatus = {
  active: boolean
  plan: string | null
  expiresAt: string | null
}

export const DEFAULT_MEMBERSHIP_PLANS: MembershipPlans = {
  enabled: true,
  name: 'Gravbit 会员',
  monthly: { priceMicro: 0, priceDisplay: '' },
  annual: {
    priceMicro: 0,
    priceDisplay: '',
    monthlyEquivalentDisplay: '',
  },
  benefits: [],
  perks: [],
  hasPerks: false,
  notes: '',
}

const readString = (value: unknown, fallback = ''): string =>
  typeof value === 'string' && value.trim() ? value.trim() : fallback
const readNumber = (value: unknown, fallback = 0): number => {
  const number = Number(value)
  return Number.isFinite(number) ? number : fallback
}

const parsePrice = (raw: unknown, fallback: MembershipPrice): MembershipPrice => {
  if (!raw || typeof raw !== 'object') {
    return fallback
  }
  const body = raw as { price_micro?: unknown; price_display?: unknown }
  return {
    priceMicro: readNumber(body.price_micro, fallback.priceMicro),
    priceDisplay: readString(body.price_display, fallback.priceDisplay),
  }
}

const parsePlans = (raw: unknown): MembershipPlans => {
  if (!raw || typeof raw !== 'object') {
    return DEFAULT_MEMBERSHIP_PLANS
  }
  const body = raw as {
    enabled?: unknown
    name?: unknown
    monthly?: unknown
    annual?: unknown
    benefits?: unknown
    perks?: unknown
    notes?: unknown
  }
  const annualRaw = (body.annual && typeof body.annual === 'object' ? body.annual : {}) as {
    monthly_equivalent_display?: unknown
  }
  return {
    enabled: body.enabled !== false,
    name: readString(body.name, DEFAULT_MEMBERSHIP_PLANS.name),
    monthly: parsePrice(body.monthly, DEFAULT_MEMBERSHIP_PLANS.monthly),
    annual: {
      ...parsePrice(body.annual, DEFAULT_MEMBERSHIP_PLANS.annual),
      monthlyEquivalentDisplay: readString(
        annualRaw.monthly_equivalent_display,
        DEFAULT_MEMBERSHIP_PLANS.annual.monthlyEquivalentDisplay
      ),
    },
    benefits: Array.isArray(body.benefits)
      ? body.benefits
          .filter((item): item is Record<string, unknown> => !!item && typeof item === 'object')
          .map((item) => ({
            id: readString(item.id),
            title: readString(item.title),
            desc: readString(item.desc),
          }))
          .filter((item) => item.title)
      : [],
    perks: Array.isArray(body.perks)
      ? body.perks
          .filter((item): item is Record<string, unknown> => !!item && typeof item === 'object')
          .filter((item) => item.item !== 'daily_grant' || (typeof item.grant_tokens === 'number' && Number.isSafeInteger(item.grant_tokens) && item.grant_tokens > 0))
          .map((item) => ({
            item: readString(item.item),
            title: readString(item.title),
            normalDisplay: readString(item.normal_display),
            memberDisplay: readString(item.member_display),
            priceMicro: Math.max(0, readNumber(item.price_micro, 0)),
            mode: readString(item.mode),
          }))
          .filter((item) => item.title)
      : [],
    hasPerks: Array.isArray(body.perks),
    notes: readString(body.notes),
  }
}

/** 计划未配置/接口不可用时回退空档（#255：不编造价，价格区显示加载失败并禁购）。 */
export const getMembershipPlans = async (): Promise<MembershipPlans> => {
  try {
    const body = await apiFetch('membership/plans', undefined, { silent: true })
    return parsePlans(body)
  } catch {
    return DEFAULT_MEMBERSHIP_PLANS
  }
}

export const INACTIVE_MEMBERSHIP: MembershipStatus = { active: false, plan: null, expiresAt: null }

/** #232：会员状态共享缓存（顶栏胶囊/会员入口/会员页同一份；失败静默回退非会员） */
export const useMembershipStatus = create<{
  status: MembershipStatus | null
  loaded: boolean
}>(() => ({ status: null, loaded: false }))

let statusFetchedAt = 0
let statusInflight: Promise<MembershipStatus> | null = null
const STATUS_TTL = 60_000

export const getMembershipStatus = async (force = false): Promise<MembershipStatus> => {
  const cached = useMembershipStatus.getState().status
  if (!force && cached && Date.now() - statusFetchedAt < STATUS_TTL) {
    return cached
  }
  if (statusInflight) {
    return statusInflight
  }
  statusInflight = (async () => {
    try {
      const body = (await apiFetch('me/membership', undefined, { silent: true })) as {
        active?: unknown
        plan?: unknown
        expires_at?: unknown
      }
      const plan =
        typeof body.plan === 'string'
          ? body.plan
          : body.plan && typeof body.plan === 'object'
            ? readString((body.plan as { name?: unknown }).name) || null
            : null
      const next: MembershipStatus = {
        active: body.active === true,
        plan,
        expiresAt: readString(body.expires_at) || null,
      }
      useMembershipStatus.setState({ status: next, loaded: true })
      statusFetchedAt = Date.now()
      return next
    } catch {
      // 失败静默回退非会员（缓存不冒充有效会员）
      useMembershipStatus.setState({ status: INACTIVE_MEMBERSHIP, loaded: true })
      statusFetchedAt = Date.now()
      return INACTIVE_MEMBERSHIP
    } finally {
      statusInflight = null
    }
  })()
  return statusInflight
}


export type MembershipOrder = {
  orderId: string
  plan: 'monthly' | 'annual'
  amountMicro: number
  status: string
  createdAt: string
  payUrl: string
  reused: boolean
}

export type MembershipClaim = {
  active: boolean
  expiresAt: string | null
  plan: string | null
  idempotent: boolean
}

/** #217：下单；gate 未上线（404/501）或渠道未开通（503 ALIPAY_UNAVAILABLE）由 UI 回退“即将开放”。 */
export const createMembershipOrder = async (
  plan: 'monthly' | 'annual',
  channel: 'page' | 'wap'
): Promise<MembershipOrder> => {
  const body = (await apiFetch('membership/order', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ plan, channel }),
  })) as {
    order?: { id?: unknown; plan?: unknown; amount_micro?: unknown; status?: unknown; created_at?: unknown }
    pay_url?: unknown
    reused?: unknown
  }
  const order = body.order ?? {}
  const orderId = readString(order.id)
  const payUrl = readString(body.pay_url)
  if (!orderId || !payUrl) {
    throw new FamilyApiError('BAD_ORDER', '下单失败，请稍后重试', 500)
  }
  return {
    orderId,
    plan: readString(order.plan) === 'annual' ? 'annual' : 'monthly',
    amountMicro: readNumber(order.amount_micro),
    status: readString(order.status),
    createdAt: readString(order.created_at),
    payUrl,
    reused: body.reused === true,
  }
}

export const claimMembership = async (orderId: string, tradeNo: string): Promise<MembershipClaim> => {
  const body = (await apiFetch('membership/claim', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ order_id: orderId, trade_no: tradeNo }),
  })) as {
    active?: unknown
    expires_at?: unknown
    member_until?: unknown
    plan?: unknown
    idempotent?: unknown
  }
  return {
    active: body.active === true,
    expiresAt: readString(body.expires_at ?? body.member_until) || null,
    plan: readString(body.plan) || null,
    idempotent: body.idempotent === true,
  }
}

export const isMembershipPurchaseUnavailable = (error: unknown): boolean =>
  error instanceof FamilyApiError &&
  (error.status === 404 || error.status === 501 || (error.status === 503 && error.code === 'ALIPAY_UNAVAILABLE'))
