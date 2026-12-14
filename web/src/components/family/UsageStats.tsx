// #203：用量统计整窗放大页（数据全部来自现成 me/balance·me/usage·me/usage/sessions·redeem/history）
import { useEffect, useMemo, useState } from 'react'
import { useTranslate } from '../../i18n/index.js'
import {
  apiFetch,
  formatMicro,
  readFlashTokens,
  redeemHistory,
  refreshBalance,
  useFamilyAccount,
  type RedeemRecord,
} from '../../services/family/account.js'
import { Button } from '../base/Button.js'
import styles from './UsageStats.module.css'

type UsageRow = {
  at: string
  model: string
  tokensTotal: number
  tokensDisplay: string
  costMicro: number
  costDisplay: string
  peak: boolean
  client: string
  type: string
  grantTokens: number
}

type SessionRow = {
  id: string
  tokensTotal: number
  tokensDisplay: string
  costMicro: number
  costDisplay: string
  lastAt: string
}

type LedgerRow = { key: string; at: string; label: string; amount: string; kind: 'usage' | 'credit' }

const readNumber = (value: unknown): number => {
  const number = Number(value)
  return Number.isFinite(number) ? number : 0
}
const readString = (value: unknown): string => (typeof value === 'string' ? value : '')
const money = (value: string): string => (value ? (/^[¥￥]/.test(value) ? value : `￥${value}`) : '—')
const dayKey = (iso: string): string => (iso ? iso.slice(0, 10) : '')
const shortDate = (iso: string): string => (iso ? iso.slice(5, 10) : '—')

const parseUsage = (raw: unknown): UsageRow[] => {
  const rows = (raw && typeof raw === 'object' ? (raw as { rows?: unknown }).rows : null) ?? []
  if (!Array.isArray(rows)) {
    return []
  }
  return rows
    .filter((item): item is Record<string, unknown> => !!item && typeof item === 'object')
    .map((item) => ({
        at: readString(item.at),
        model: readString(item.model),
        tokensTotal: readNumber(item.tokens_total),
        tokensDisplay: readString(item.tokens_display) || String(readNumber(item.tokens_total)),
        costMicro: readNumber(item.cost_micro),
        costDisplay: readString(item.cost_display),
        peak: item.peak === true,
        client: readString(item.client),
        type: readString(item.type),
        grantTokens: readFlashTokens(item.grant_tokens),
    }))
}

const parseSessions = (raw: unknown): SessionRow[] => {
  const body = raw && typeof raw === 'object' ? (raw as { sessions?: unknown }).sessions : null
  if (!body || typeof body !== 'object') {
    return []
  }
  return Object.entries(body as Record<string, Record<string, unknown>>)
    .map(([id, item]) => ({
      id,
      tokensTotal: readNumber(item.tokens_total),
      tokensDisplay: readString(item.tokens_display),
      costMicro: readNumber(item.cost_micro),
      costDisplay: readString(item.cost_display),
      lastAt: readString(item.last_at),
    }))
    .sort((a, b) => b.costMicro - a.costMicro)
}

const shareRows = (items: { label: string; value: number; display?: string }[]) => {
  const total = items.reduce((sum, item) => sum + Math.max(0, item.value), 0)
  return items
    .filter((item) => item.value > 0)
    .sort((a, b) => b.value - a.value)
    .map((item) => ({
      ...item,
      percent: total > 0 ? Math.max(1, Math.round((item.value / total) * 100)) : 0,
    }))
}

export const UsageStatsPage = ({ onBack }: { onBack: () => void }) => {
  const t = useTranslate()
  const balance = useFamilyAccount((state) => state.balance)
  const [usage, setUsage] = useState<UsageRow[] | null>(null)
  const [sessions, setSessions] = useState<SessionRow[]>([])
  const [records, setRecords] = useState<RedeemRecord[]>([])
  const [failed, setFailed] = useState(false)
  const [days, setDays] = useState<7 | 30>(7)
  const [page, setPage] = useState(1)

  useEffect(() => {
    let active = true
    void refreshBalance()
    if (records.length === 0) {
      void redeemHistory()
        .then((list) => active && setRecords(list))
        .catch(() => undefined)
    }
    return () => {
      active = false
    }
  }, [])

  useEffect(() => {
    let active = true
    // gate 以字符串比较 at<=to；to 取明日日期，避免今天 00:00 之后的记录被排除
    const to = new Date(Date.now() + 864e5).toISOString().slice(0, 10)
    const from = new Date(Date.now() - 29 * 864e5).toISOString().slice(0, 10)
    setUsage(null)
    setFailed(false)
    void Promise.all([
      apiFetch(`me/usage?from=${from}&to=${to}`, undefined, { silent: true }),
      apiFetch('me/usage/sessions', undefined, { silent: true }),
    ])
      .then(([usageBody, sessionBody]) => {
        if (!active) {
          return
        }
        setUsage(parseUsage(usageBody))
        setSessions(parseSessions(sessionBody))
      })
      .catch(() => {
        if (active) {
          setUsage([])
          setFailed(true)
        }
      })
    return () => {
      active = false
    }
  }, [])

  const visibleUsage = useMemo(() => {
    if (!usage) {
      return []
    }
    if (days === 30) {
      return usage
    }
    const cutoff = new Date(Date.now() - 6 * 864e5).toISOString().slice(0, 10)
    return usage.filter((row) => dayKey(row.at) >= cutoff)
  }, [usage, days])

  const modelShares = useMemo(() => {
    const map = new Map<string, { value: number; display: string }>()
    for (const row of visibleUsage) {
      const item = map.get(row.model) ?? { value: 0, display: '' }
      item.value += row.tokensTotal
      item.display = row.tokensDisplay || item.display
      map.set(row.model, item)
    }
    return shareRows([...map.entries()].map(([label, item]) => ({ label, value: item.value, display: item.display })))
  }, [visibleUsage])

  const trend = useMemo(() => {
    const map = new Map<string, number>()
    for (const row of visibleUsage) {
      const key = dayKey(row.at)
      map.set(key, (map.get(key) ?? 0) + row.costMicro)
    }
    const out: { key: string; value: number }[] = []
    for (let index = days - 1; index >= 0; index--) {
      const key = new Date(Date.now() - index * 864e5).toISOString().slice(0, 10)
      out.push({ key, value: map.get(key) ?? 0 })
    }
    return out
  }, [visibleUsage, days])

  const trendMax = Math.max(1, ...trend.map((item) => item.value))

  const peakShare = useMemo(() => {
    const peak = visibleUsage.filter((row) => row.peak).reduce((sum, row) => sum + row.costMicro, 0)
    const off = visibleUsage.filter((row) => !row.peak).reduce((sum, row) => sum + row.costMicro, 0)
    return shareRows([
      { label: t('usageStatsPeakLabel'), value: peak, display: t('usageStatsPeakLabel') },
      { label: t('usageStatsOffpeakLabel'), value: off, display: t('usageStatsOffpeakLabel') },
    ])
  }, [visibleUsage, t])

  const clientShare = useMemo(() => {
    const map = new Map<string, number>()
    for (const row of visibleUsage) {
      const label =
        row.client === 'android'
          ? t('usageStatsClientAndroid')
          : row.client === 'web'
            ? t('usageStatsClientWeb')
            : t('usageStatsClientOther')
      map.set(label, (map.get(label) ?? 0) + row.costMicro)
    }
    return shareRows([...map.entries()].map(([label, value]) => ({ label, value })))
  }, [visibleUsage, t])

  const ledger = useMemo(() => {
    const creditGrantTimes = new Set(records.filter((row) => row.kind === 'daily_grant').map((row) => row.createdAt))
    const usageRows: LedgerRow[] = []
    visibleUsage.forEach((row, index) => {
      if (row.type === 'daily_grant' || row.model === 'daily_grant') {
        if (creditGrantTimes.has(row.at)) {
          return
        }
        usageRows.push({
          key: `u-${row.at}-grant-${index}`,
          at: row.at,
          label: t('ledgerDailyGrant'),
          amount: row.grantTokens ? `+${row.grantTokens.toLocaleString()} Flash Token` : '',
          kind: 'credit',
        })
        return
      }
      usageRows.push({
        key: `u-${row.at}-${index}`,
        at: row.at,
        label: `${row.model || '—'} · ${row.tokensDisplay}`,
        amount: `-${money(row.costDisplay)}`,
        kind: 'usage',
      })
    })
    const rows: LedgerRow[] = [
      ...usageRows,
      ...records.map((row, index) => ({
        key: `r-${row.createdAt ?? ''}-${index}`,
        at: row.createdAt ?? '',
        label: row.kind === 'daily_grant' ? t('ledgerDailyGrant') : row.note || t('usageStatsCredit'),
        amount: row.kind === 'daily_grant'
          ? (row.grantTokens ? `+${row.grantTokens.toLocaleString()} Flash Token` : '')
          : `+${money(row.amountDisplay)}`,
        kind: 'credit' as const,
      })),
    ]
    return rows.sort((a, b) => b.at.localeCompare(a.at))
  }, [visibleUsage, records, t])

  const visibleLedger = ledger.slice(0, page * 20)

  const overview = [
    { label: t('usageStatsBalance'), value: balance?.balanceDisplay ?? (balance ? `￥${formatMicro(balance.balanceMicro)}` : '—') },
    { label: t('usageStatsTodayCost'), value: balance ? `￥${formatMicro(balance.todayCostMicro)}` : '—' },
    { label: t('usageStatsTotalCost'), value: balance ? `￥${formatMicro(balance.totalCostMicro)}` : '—' },
    { label: t('usageStatsTokensToday'), value: balance?.tokensTodayDisplay ?? '—' },
    { label: t('usageStatsTokensTotal'), value: balance?.tokensTotalDisplay ?? '—' },
  ]

  return (
    <div className={styles.page}>
      <div className={styles.header}>
        <Button variant="outlined" size="s" onClick={onBack}>
          {t('usageStatsBack')}
        </Button>
        <span className={styles.title}>{t('usageStats')}</span>
      </div>
      <div className={styles.rangeRow} role="group" aria-label={t('usageStatsTrend')}>
        <button
          type="button"
          className={days === 7 ? `${styles.rangeButton} ${styles.rangeActive}` : styles.rangeButton}
          aria-pressed={days === 7}
          onClick={() => {
            setDays(7)
            setPage(1)
          }}
        >
          {t('usageStatsDays7')}
        </button>
        <button
          type="button"
          className={days === 30 ? `${styles.rangeButton} ${styles.rangeActive}` : styles.rangeButton}
          aria-pressed={days === 30}
          onClick={() => {
            setDays(30)
            setPage(1)
          }}
        >
          {t('usageStatsDays30')}
        </button>
      </div>
      <div className={styles.overview}>
        {overview.map((item) => (
          <div key={item.label} className={styles.overviewCard}>
            <div className={styles.overviewLabel}>{item.label}</div>
            <div className={styles.overviewValue}>{item.value}</div>
          </div>
        ))}
      </div>
      {failed ? <div className={styles.notice}>{t('usageStatsFailed')}</div> : null}
      {usage === null ? (
        <div className={styles.notice}>{t('usageStatsLoading')}</div>
      ) : visibleUsage.length === 0 ? (
        <div className={styles.notice}>{t('usageStatsEmpty')}</div>
      ) : (
        <>
          <section className={styles.section}>
            <div className={styles.sectionTitle}>{t('usageStatsTrend')}</div>
            <div className={styles.trend}>
              {trend.map((item) => (
                <div key={item.key} className={styles.trendItem} title={`${shortDate(item.key)} ￥${formatMicro(item.value)}`}>
                  <div className={styles.trendBarTrack}>
                    <div className={styles.trendBar} style={{ height: `${Math.max(2, (item.value / trendMax) * 100)}%` }} />
                  </div>
                  <div className={styles.trendLabel}>{shortDate(item.key).slice(3)}</div>
                </div>
              ))}
            </div>
          </section>
          <section className={styles.section}>
            <div className={styles.sectionTitle}>{t('usageStatsByModel')}</div>
            <div className={styles.bars}>
              {modelShares.map((item) => (
                <div key={item.label} className={styles.barRow}>
                  <span className={styles.barLabel}>{item.label}</span>
                  <div className={styles.barTrack}>
                    <div className={styles.barFill} style={{ width: `${item.percent}%` }} />
                  </div>
                  <span className={styles.barValue}>{item.display || item.percent + '%'}</span>
                </div>
              ))}
            </div>
          </section>
          <div className={styles.splitSections}>
            <section className={styles.section}>
              <div className={styles.sectionTitle}>{t('usageStatsPeak')}</div>
              <div className={styles.bars}>
                {peakShare.map((item) => (
                  <div key={item.label} className={styles.barRow}>
                    <span className={styles.barLabel}>{item.label}</span>
                    <div className={styles.barTrack}>
                      <div className={styles.barFill} style={{ width: `${item.percent}%` }} />
                    </div>
                    <span className={styles.barValue}>{item.percent}%</span>
                  </div>
                ))}
              </div>
            </section>
            <section className={styles.section}>
              <div className={styles.sectionTitle}>{t('usageStatsClients')}</div>
              <div className={styles.bars}>
                {clientShare.map((item) => (
                  <div key={item.label} className={styles.barRow}>
                    <span className={styles.barLabel}>{item.label}</span>
                    <div className={styles.barTrack}>
                      <div className={styles.barFill} style={{ width: `${item.percent}%` }} />
                    </div>
                    <span className={styles.barValue}>{item.percent}%</span>
                  </div>
                ))}
              </div>
            </section>
          </div>
          {sessions.length > 0 ? (
            <section className={styles.section}>
              <div className={styles.sectionTitle}>{t('usageStatsTopSessions')}</div>
              <div className={styles.list}>
                {sessions.slice(0, 5).map((item) => (
                  <div key={item.id} className={styles.listRow}>
                    <span className={styles.listLabel}>{item.id.slice(0, 8)}</span>
                    <span className={styles.listValue}>
                      {item.costDisplay || `￥${formatMicro(item.costMicro)}`} · {item.tokensDisplay || item.tokensTotal}
                    </span>
                  </div>
                ))}
              </div>
            </section>
          ) : null}
        </>
      )}
      <section className={styles.section}>
        <div className={styles.sectionTitle}>{t('usageStatsLedger')}</div>
        {visibleLedger.length === 0 ? (
          <div className={styles.notice}>{t('usageStatsEmpty')}</div>
        ) : (
          <div className={styles.ledger}>
            {visibleLedger.map((row) => (
              <div key={row.key} className={styles.ledgerRow}>
                <span className={styles.ledgerTime}>{row.at ? row.at.slice(5, 16).replace('T', ' ') : '—'}</span>
                <span className={styles.ledgerLabel}>{row.label}</span>
                <span className={row.kind === 'credit' ? styles.credit : styles.cost}>{row.amount}</span>
              </div>
            ))}
          </div>
        )}
        {visibleLedger.length < ledger.length ? (
          <Button variant="outlined" size="s" onClick={() => setPage((value) => value + 1)}>
            {t('usageStatsLoadMore')}
          </Button>
        ) : null}
      </section>
    </div>
  )
}
