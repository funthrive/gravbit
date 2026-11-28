// W-10（令 #026）：自用线峰谷/今日/余额胶囊——从 fixed 浮层改为标题行内联（SessionView 挂载）。
// 高峰/错峰计费状态 + 今日花费 + 余额（优先官方 /user/balance，失败回落估算）。
import { useEffect, useRef, useState } from 'react'
import { API_ORIGIN } from '../../services/api/client.js'
import { useSettings } from '../../services/settings.js'
import {
  isPeakNow,
  todayUsage,
  estimatedBalance,
  setBalanceBaseline,
  balanceBaseline,
} from '../../services/chat/usageLedger.js'

export const SpendBadge = () => {
  // W-15 P1-8：家人版由 AccountBadge 展示，本组件防御性早退（构建常量，钩子数量恒定），
  // 避免任何路径把用户 Key 发往官方域。
  if (__JINGLIAO_EDITION__ === 'family') {
    return null
  }
  const apiKey = useSettings((state) => state.apiKey)
  const [, force] = useState(0)
  const realRef = useRef<{ value: number; at: number } | null>(null)
  const busyRef = useRef(false)
  useEffect(() => {
    const t = setInterval(() => {
      force((v) => v + 1)
      void probe()
    }, 60000)
    const h = () => { force((v) => v + 1); void probe() }
    document.addEventListener('visibilitychange', h)
    void probe()
    return () => { clearInterval(t); document.removeEventListener('visibilitychange', h) }
    async function probe() {
      if (busyRef.current || !apiKey) return
      const last = realRef.current
      if (last && Date.now() - last.at < 300000) return
      busyRef.current = true
      try {
        const r = await fetch(`${API_ORIGIN}/user/balance`, {
          headers: { Authorization: `Bearer ${apiKey}` },
        })
        if (!r.ok) return
        const j = await r.json()
        let raw = NaN
        if (typeof j.balance === 'string') raw = parseFloat(j.balance)
        else if (Array.isArray(j.balance_infos)) {
          const cny = j.balance_infos.find((b: { currency: string }) => b.currency === 'CNY')
          if (cny) raw = parseFloat(cny.total_balance)
        }
        if (Number.isFinite(raw)) {
          realRef.current = { value: raw, at: Date.now() }
          force((v) => v + 1)
        }
      } catch {}
      finally { busyRef.current = false }
    }
  }, [apiKey])
  const peak = isPeakNow()
  const day = todayUsage()
  const est = estimatedBalance()
  const real = realRef.current && Date.now() - realRef.current.at < 600000 ? realRef.current : null
  const open = () => {
    const v = prompt('输入当前余额（元），用于估算剩余：', String(balanceBaseline() || ''))
    if (v !== null) {
      const n = Number(v)
      if (Number.isFinite(n) && n >= 0) { setBalanceBaseline(n); force((x) => x + 1) }
    }
  }
  return (
    <div onClick={open} title={peak ? '高峰计费时段：高峰×2、闲时×1' : '闲时时段：×1'}
      style={{ display: 'flex', gap: 6, alignItems: 'center', flexShrink: 0, whiteSpace: 'nowrap', cursor: 'pointer', fontSize: 11 }}>
      <span style={{ background: peak ? '#FFE9A8' : '#E7F5EC', color: peak ? '#8a6d00' : '#1A7F37', borderRadius: 999, padding: '2px 8px', fontWeight: 600 }}>
        {peak ? '高峰' : '闲时'}
      </span>
      <span style={{ background: 'var(--dsw-alias-bg-skeleton)', borderRadius: 999, padding: '2px 8px', color: 'var(--dsw-alias-label-secondary, #555)' }}>
        今日 ≈￥{day.cost.toFixed(4)}
      </span>
      {real ? (
        <span style={{ background: 'var(--dsw-alias-bg-skeleton)', borderRadius: 999, padding: '2px 8px', color: real.value < 10 ? 'var(--dsw-alias-state-error-primary, #c0392b)' : 'var(--dsw-alias-label-secondary, #555)' }}>
          余额 ￥{real.value.toFixed(2)}
        </span>
      ) : est !== null && (
        <span style={{ background: 'var(--dsw-alias-bg-skeleton)', borderRadius: 999, padding: '2px 8px', color: est < 10 ? 'var(--dsw-alias-state-error-primary, #c0392b)' : 'var(--dsw-alias-label-secondary, #555)' }}>
          余额 ≈￥{est.toFixed(2)}
        </span>
      )}
    </div>
  )
}
