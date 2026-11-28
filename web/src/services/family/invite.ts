// 邀请好友：服务端只返回链接/邀请数/奖励展示串；网页不本地算钱。
import { apiFetch } from './account.js'

export type InviteInfo = {
  url: string
  invitedCount: number
  /** v2.4：有效邀请 / 待有效 / 已上限 / 上限（缺失 null，不写死 10） */
  validCount: number
  pendingCount: number
  cappedCount: number
  maxInvites: number | null
  rewardMicro: number
  rewardDisplay: string | null
  signupBonusDisplay: string | null
  inviterRewardDisplay: string | null
  /** 旧形状兼容；v2.4 恒为 false */
  unlimited: boolean
  /** POST 建链时服务端复用旧链 */
  reused: boolean
}

const readString = (value: unknown): string | null =>
  typeof value === 'string' && value.trim() ? value.trim() : null
const readNumber = (value: unknown, fallback = 0): number => {
  const number = Number(value)
  return Number.isFinite(number) ? number : fallback
}

const parseInvite = (raw: unknown): InviteInfo | null => {
  if (!raw || typeof raw !== 'object') {
    return null
  }
  const body = raw as Record<string, unknown>
  // gate 实际形状：{link:{url,...}} / {invite:{...}} / 顶层字段；兼容 link 直接为 URL 串
  const link = body.link
  const nested = link && typeof link === 'object' ? link : body.invite
  const item =
    nested && typeof nested === 'object' ? (nested as Record<string, unknown>) : body
  const url =
    readString(item.url) ??
    readString(item.invite_url) ??
    readString(item.link) ??
    readString(link) ??
    null
  if (!url) {
    return null
  }
  return {
    url,
    // 新形状 invited_count 优先；旧 {link:{used_count}} 仅作兼容回退
    invitedCount: readNumber(item.invited_count ?? item.invitedCount ?? item.used_count ?? item.usedCount),
    validCount: readNumber(item.valid_count ?? item.validCount),
    pendingCount: readNumber(item.pending_count ?? item.pendingCount),
    cappedCount: readNumber(item.capped_count ?? item.cappedCount),
    maxInvites: (() => {
      const raw = item.max_invites ?? item.maxInvites
      if (raw === undefined || raw === null || raw === '') {
        return null
      }
      const value = Number(raw)
      return Number.isSafeInteger(value) && value >= 0 ? value : null
    })(),
    rewardMicro: readNumber(item.reward_micro ?? item.rewardMicro),
    rewardDisplay: readString(item.reward_display ?? item.rewardDisplay),
    signupBonusDisplay: readString(item.signup_bonus_display ?? item.signupBonusDisplay),
    inviterRewardDisplay: readString(item.inviter_reward_display ?? item.inviterRewardDisplay),
    unlimited: item.unlimited === true,
    reused: item.reused === true || body.reused === true,
  }
}

const isNotFound = (error: unknown): boolean =>
  !!error && typeof error === 'object' && (error as { status?: unknown }).status === 404

/** 读取当前邀请链接；没有链接（或旧 gate 无此路由）返回 null，由 UI 显示“生成” */
export const getInvite = async (): Promise<InviteInfo | null> => {
  try {
    const body = await apiFetch('me/invite', undefined, { silent: true })
    return parseInvite(body)
  } catch (error) {
    if (isNotFound(error)) {
      return null
    }
    throw error
  }
}

/** 生成/复用邀请链接；已有链接时服务端返回 reused:true 的同一链接 */
export const createInvite = async (): Promise<InviteInfo> => {
  const body = await apiFetch('me/invite', { method: 'POST' })
  const invite = parseInvite(body)
  if (!invite) {
    throw new Error('INVITE_URL_MISSING')
  }
  return invite
}
