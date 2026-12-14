// 令 #183/#197/#217：账户页会员门类（默认折叠）+ 会员页（月/年付、真实购买/续费、claim、权益单表）。
import { useEffect, useState } from 'react'
import { useTranslate } from '../../i18n/index.js'
import {
  createMembershipOrder,
  getMembershipPlans,
  getMembershipStatus,
  isMembershipPurchaseUnavailable,
  useMembershipStatus as useMembershipStatusStore,
  type MembershipPlans,
} from '../../services/family/membership.js'
import { alipayDevice } from '../../services/family/alipayRecharge.js'
import { formatMicro } from '../../services/family/account.js'
import { Button } from '../base/Button.js'
import { SettingCell } from '../settings/SettingsDialog.js'
import styles from './Membership.module.css'

const useMembershipStatus = () => {
  const status = useMembershipStatusStore((state) => state.status)
  useEffect(() => {
    void getMembershipStatus()
  }, [])
  return status
}

export const MembershipEntry = ({ onOpen }: { onOpen: () => void }) => {
  const t = useTranslate()
  const status = useMembershipStatus()
  // #268：平铺一行，去折叠——「会员：已开通/未开通（查看会员）」；状态源 me/membership 既有缓存与回退不变
  return (
    <SettingCell
      label={t('membership')}
      status={null}
      description={
        status === null
          ? t('membershipLoading')
          : status.active
            ? t('membershipActive')
            : t('membershipInactive')
      }
      action={
        <Button variant="outlined" size="m" className={styles.groupButton} onClick={onOpen}>
          {t('membershipView')}
        </Button>
      }
    />
  )
}

// 服务端折合价已带“/月”，去掉后再交给文案拼单位，避免出现“¥8.25/月/月”。
const trimMonthlyUnit = (value: string) => value.replace(/\s*\/\s*(月|month|mo)$/i, '').trim()

/** #182b：desc 为“普通用户：X；会员用户：Y”（也兼容单列/旧原文）。 */
const parseBenefitDesc = (desc: string) => {
  let normal = ''
  let member = ''
  for (const segment of desc.split(/[；;]/)) {
    const text = segment.trim()
    const normalMatch = /^普通用户\s*[：:]\s*(.*)$/.exec(text)
    if (normalMatch) {
      normal = normalMatch[1]!.trim()
      continue
    }
    const memberMatch = /^会员用户\s*[：:]\s*(.*)$/.exec(text)
    if (memberMatch) {
      member = memberMatch[1]!.trim()
    }
  }
  return { normal, member, comparison: Boolean(normal && member) }
}

type BenefitTableRow = { key: string; title: string; normal: string; member: string }

/** #232：金额统一带全角 ￥（服务端 price_display 无符号；已有 ¥/￥ 归一为 ￥） */
const withCurrency = (value: string): string => {
  const text = value.trim().replace(/^[¥￥]/, '')
  return text ? `￥${text}` : text
}

/** #197/#232：perks（结构化）+ benefits（自由文本）合并为单表；同标题去重，结构化行优先 */
const tableRowsOf = (
  plans: MembershipPlans
): BenefitTableRow[] => {
  const seen = new Set<string>()
  const rows: BenefitTableRow[] = []
  plans.perks.forEach((perk, index) => {
    const title = perk.title.trim()
    if (!title || seen.has(title)) return
    seen.add(title)
    const member =
      perk.memberDisplay || (perk.priceMicro > 0 ? `￥${formatMicro(perk.priceMicro)}` : '')
    rows.push({
      key: `perk-${perk.item || index}`,
      title,
      normal: perk.normalDisplay || '—',
      member: member || '—',
    })
  })
  plans.benefits.forEach((benefit, index) => {
    const title = benefit.title.trim()
    if (!title || seen.has(title)) return
    seen.add(title)
    const parsed = parseBenefitDesc(benefit.desc)
    const member = parsed.member || (!parsed.normal ? benefit.desc : '')
    rows.push({
      key: `benefit-${benefit.id || index}`,
      title,
      normal: parsed.normal || '—',
      member: member || '—',
    })
  })
  return rows
}

type PendingMembership = {
  orderId: string
  plan: 'monthly' | 'annual'
  payUrl: string
  createdAt: number
}

const PENDING_KEY = 'chat-demo:membership-pending'
const PENDING_MAX_AGE = 30 * 60 * 1000

const readPending = (): PendingMembership | null => {
  try {
    const raw = localStorage.getItem(PENDING_KEY)
    if (!raw) return null
    const parsed = JSON.parse(raw) as PendingMembership
    if (
      !parsed ||
      typeof parsed.orderId !== 'string' ||
      typeof parsed.payUrl !== 'string' ||
      typeof parsed.createdAt !== 'number' ||
      Date.now() - parsed.createdAt > PENDING_MAX_AGE
    ) {
      localStorage.removeItem(PENDING_KEY)
      return null
    }
    return parsed
  } catch {
    return null
  }
}
const savePending = (pending: PendingMembership) => {
  try {
    localStorage.setItem(PENDING_KEY, JSON.stringify(pending))
  } catch {
    // 存储不可用时只保留内存状态
  }
}
const clearPending = () => {
  try {
    localStorage.removeItem(PENDING_KEY)
  } catch {
    // ignore
  }
}

type Notice = { kind: 'info' | 'error' | 'success'; text: string; payUrl?: string }

export const MembershipPage = ({ onBack }: { onBack: () => void }) => {
  const t = useTranslate()
  const [plans, setPlans] = useState<MembershipPlans | null>(null)
  const status = useMembershipStatus()
  const [purchaseUnavailable, setPurchaseUnavailable] = useState(false)
  const [busyPlan, setBusyPlan] = useState<'monthly' | 'annual' | null>(null)
  const [pending, setPending] = useState<PendingMembership | null>(() => readPending())
  const [notice, setNotice] = useState<Notice | null>(null)

  useEffect(() => {
    let active = true
    void getMembershipPlans().then((next) => {
      if (active) {
        setPlans(next)
      }
    })
    return () => {
      active = false
    }
  }, [])

  const hasPrice = (plan: 'monthly' | 'annual') =>
    Boolean(plans?.enabled && plans[plan].priceDisplay && plans[plan].priceMicro > 0)
  const purchaseEnabled = (plan: 'monthly' | 'annual') =>
    !purchaseUnavailable && hasPrice(plan)
  const unavailablePrice = t(plans?.enabled ? 'membershipPriceUnconfigured' : 'membershipUnavailable')
  const active = status?.active === true
  const tableRows = plans ? tableRowsOf(plans) : []

  const purchase = async (plan: 'monthly' | 'annual') => {
    if (busyPlan || !purchaseEnabled(plan)) {
      return
    }
    setBusyPlan(plan)
    setNotice(null)
    try {
      const order = await createMembershipOrder(plan, alipayDevice() === 'mobile' ? 'wap' : 'page')
      const next: PendingMembership = {
        orderId: order.orderId,
        plan,
        payUrl: order.payUrl,
        createdAt: Date.now(),
      }
      setPending(next)
      savePending(next)
      setNotice({ kind: 'info', text: t('membershipOrderOpened'), payUrl: order.payUrl })
      window.open(order.payUrl, '_blank', 'noopener,noreferrer')
    } catch (error) {
      if (isMembershipPurchaseUnavailable(error)) {
        setPurchaseUnavailable(true)
        setPending(null)
        clearPending()
        setNotice(null)
      } else {
        setNotice({
          kind: 'error',
          text: error instanceof Error && error.message ? error.message : t('membershipOrderFailed'),
        })
      }
    } finally {
      setBusyPlan(null)
    }
  }

  const refreshStatus = async (silent = false): Promise<boolean> => {
    const next = await getMembershipStatus(true)
    if (next.active) {
      setPending(null)
      clearPending()
      setNotice({
        kind: 'success',
        text: t('membershipActivatedUntil', { date: (next.expiresAt ?? '').slice(0, 10) }),
      })
      return true
    }
    if (!silent) {
      setNotice({ kind: 'info', text: t('membershipStillPending') })
    }
    return false
  }

  // #232：网站支付自动开通——下单后 15s×4 轮询 me/membership，激活即收尾；失败保持待确认
  useEffect(() => {
    if (!pending) {
      return
    }
    let cancelled = false
    let timer: number | undefined
    let attempt = 0
    const tick = async () => {
      if (cancelled) {
        return
      }
      const next = await getMembershipStatus(true)
      if (cancelled) {
        return
      }
      if (next.active) {
        setPending(null)
        clearPending()
        setNotice({
          kind: 'success',
          text: t('membershipActivatedUntil', { date: (next.expiresAt ?? '').slice(0, 10) }),
        })
        return
      }
      attempt += 1
      if (attempt < 4) {
        timer = window.setTimeout(tick, 15_000)
      }
    }
    timer = window.setTimeout(tick, 15_000)
    return () => {
      cancelled = true
      if (timer !== undefined) {
        window.clearTimeout(timer)
      }
    }
  }, [pending, t])

  const priceButton = (plan: 'monthly' | 'annual') => {
    if (!purchaseEnabled(plan)) {
      return t('membershipComingSoon')
    }
    if (busyPlan === plan) {
      return t('membershipOrderBusy')
    }
    if (active) {
      return plan === 'monthly' ? t('membershipRenewMonthly') : t('membershipRenewAnnual')
    }
    return plan === 'monthly' ? t('membershipOpenMonthly') : t('membershipOpenAnnual')
  }

  return (
    <div className={styles.page}>
      <div className={styles.pageHeader}>
        <Button variant="outlined" size="s" onClick={onBack}>
          {t('membershipBack')}
        </Button>
        <span className={styles.pageTitle}>{plans?.name ?? t('membership')}</span>
      </div>
      <div className={styles.statusLine}>
        <span className={styles.statusLabel}>{t('membershipStatus')}</span>
        <span>
          {status?.active
            ? status.expiresAt
              ? t('membershipActiveUntil', { date: status.expiresAt.slice(0, 10) })
              : t('membershipActive')
            : t('membershipInactive')}
        </span>
      </div>
      {plans ? (
        <>
          <div className={styles.cards}>
            <div className={styles.card}>
              <div className={styles.cardPeriod}>{t('membershipMonthly')}</div>
              <div className={styles.cardPrice}>{hasPrice('monthly') ? withCurrency(plans.monthly.priceDisplay) : unavailablePrice}</div>
              <div className={styles.cardUnit}>{hasPrice('monthly') ? t('membershipPerMonth') : ''}</div>
              <Button
                variant="primary"
                size="m"
                block
                disabled={!purchaseEnabled('monthly') || busyPlan !== null}
                onClick={() => void purchase('monthly')}
              >
                {priceButton('monthly')}
              </Button>
            </div>
            <div className={styles.card}>
              <div className={styles.cardPeriod}>{t('membershipAnnual')}</div>
              <div className={styles.cardPrice}>{hasPrice('annual') ? withCurrency(plans.annual.priceDisplay) : unavailablePrice}</div>
              <div className={styles.cardUnit}>
                {hasPrice('annual') && plans.annual.monthlyEquivalentDisplay ? t('membershipAnnualEquivalent', {
                  price: withCurrency(trimMonthlyUnit(plans.annual.monthlyEquivalentDisplay)),
                }) : ''}
              </div>
              <Button
                variant="primary"
                size="m"
                block
                disabled={!purchaseEnabled('annual') || busyPlan !== null}
                onClick={() => void purchase('annual')}
              >
                {priceButton('annual')}
              </Button>
            </div>
          </div>
          {notice ? (
            <div
              className={
                notice.kind === 'error'
                  ? styles.noticeError
                  : notice.kind === 'success'
                    ? styles.noticeSuccess
                    : styles.noticeInfo
              }
            >
              {notice.text}
              {notice.payUrl ? (
                <>
                  {' '}
                  <a href={notice.payUrl} target="_blank" rel="noopener noreferrer">
                    {t('membershipOpenPayPage')}
                  </a>
                </>
              ) : null}
            </div>
          ) : null}
          {pending ? (
            <div className={styles.claimBox}>
              <div className={styles.claimLabel}>{t('membershipOrderOpened')}</div>
              <div className={styles.claimRow}>
                <Button variant="outlined" size="m" onClick={() => void refreshStatus()}>
                  {t('membershipRefreshStatus')}
                </Button>
              </div>
            </div>
          ) : null}
          <div className={styles.sectionTitle}>{t('membershipBenefits')}</div>
          {plans.hasPerks ? (
            tableRows.length ? (
              <div className={styles.tableWrap}>
                <table className={styles.benefitTable}>
                  <thead>
                    <tr>
                      <th scope="col">{t('membershipPerkItem')}</th>
                      <th scope="col">{t('membershipNormalUser')}</th>
                      <th scope="col">{t('membershipMemberUser')}</th>
                    </tr>
                  </thead>
                  <tbody>
                    {tableRows.map((row) => (
                      <tr key={row.key}>
                        <td>{row.title}</td>
                        <td>{row.normal}</td>
                        <td>{row.member}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            ) : (
              <div className={styles.benefitsEmpty}>{t('membershipBenefitsEmpty')}</div>
            )
          ) : plans.benefits.length ? (
            <div className={styles.benefits}>
              {plans.benefits.map((benefit) => {
                const parsed = parseBenefitDesc(benefit.desc)
                // 单列：会员列有值且普通列为空时只显示会员值，其余保留原文。
                const single = parsed.member && !parsed.normal ? parsed.member : benefit.desc
                return (
                  <div key={benefit.id} className={styles.benefit}>
                    <div className={styles.benefitTitle}>{benefit.title}</div>
                    {parsed.comparison ? (
                      <table className={styles.compare}>
                        <thead>
                          <tr>
                            <th scope="col">{t('membershipNormalUser')}</th>
                            <th scope="col">{t('membershipMemberUser')}</th>
                          </tr>
                        </thead>
                        <tbody>
                          <tr>
                            <td>{parsed.normal}</td>
                            <td>{parsed.member}</td>
                          </tr>
                        </tbody>
                      </table>
                    ) : single ? (
                      <div className={styles.benefitDesc}>{single}</div>
                    ) : null}
                  </div>
                )
              })}
            </div>
          ) : (
            <div className={styles.benefitsEmpty}>{t('membershipBenefitsEmpty')}</div>
          )}
          {plans.notes ? <div className={styles.notes}>{plans.notes}</div> : null}
          {purchaseEnabled('monthly') || purchaseEnabled('annual') ? (
            <div className={styles.comingSoonHint}>{t('membershipOneTimeNote')}</div>
          ) : null}
        </>
      ) : (
        <div className={styles.notes}>{t('membershipLoading')}</div>
      )}
    </div>
  )
}
