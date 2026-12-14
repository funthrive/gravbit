// 令 #090（W-29）：Composer 正上方的圆角横条；配色与关闭胶囊由提示发送方决定。
import clsx from 'clsx'
import { useEffect, useRef, useState } from 'react'
import { useTranslate } from '../../i18n/index.js'
import { useBusyNotice, type BusyNotice as BusyNoticeData } from '../../services/chat/busyNotice.js'
import styles from './BusyNotice.module.css'

const STATUS_URL = 'https://status.deepseek.com'

const InfoIcon = () => (
  <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.6" strokeLinecap="round" aria-hidden>
    <circle cx="12" cy="12" r="9" />
    <path d="M12 11v5" />
    <path d="M12 8v.5" />
  </svg>
)

const COLOR_CLASS = {
  gray: styles.gray,
  green: styles.green,
  red: styles.red,
  yellow: styles.yellow,
} as const

export const BusyNotice = () => {
  const t = useTranslate()
  const notice = useBusyNotice((state) => state.notice)
  const [dismissedAt, setDismissedAt] = useState<number | null>(null)
  const [online, setOnline] = useState(() => navigator.onLine)
  const [shown, setShown] = useState<BusyNoticeData | null>(null)
  const [leaving, setLeaving] = useState(false)
  const timer = useRef<number | undefined>(undefined)

  useEffect(() => {
    const update = () => setOnline(navigator.onLine)
    window.addEventListener('online', update)
    window.addEventListener('offline', update)
    return () => {
      window.removeEventListener('online', update)
      window.removeEventListener('offline', update)
    }
  }, [])

  // 胶囊关闭只屏蔽“这一条”：新错误时间戳不同会重新显示
  const active = notice && notice.at !== dismissedAt ? notice : null

  useEffect(() => {
    if (active) {
      if (timer.current !== undefined) {
        window.clearTimeout(timer.current)
        timer.current = undefined
      }
      setShown(active)
      setLeaving(false)
      return
    }
    if (shown) {
      setLeaving(true)
      timer.current = window.setTimeout(() => {
        setShown(null)
        setLeaving(false)
        timer.current = undefined
      }, 120)
    }
    return () => {
      if (timer.current !== undefined) {
        window.clearTimeout(timer.current)
        timer.current = undefined
      }
    }
  }, [active, shown])

  if (!shown) {
    return null
  }
  return (
    <div
      className={clsx(styles.notice, COLOR_CLASS[shown.color ?? 'gray'], leaving && styles.leaving)}
      role="status"
      aria-live="polite"
      title={shown.retry ? undefined : STATUS_URL}
      onClick={() => {
        if (!shown.retry) {
          window.open(STATUS_URL, '_blank', 'noopener,noreferrer')
        }
      }}
    >
      <span className={styles.icon}>
        <InfoIcon />
      </span>
      <span className={styles.text}>
        {shown.retry && online ? t('offlineRetryReady') : shown.text}
      </span>
      {shown.retry ? (
        <button
          type="button"
          className={styles.closePill}
          onClick={(event) => {
            event.stopPropagation()
            shown.retry?.()
          }}
        >
          {t('retry')}
        </button>
      ) : null}
      {shown.closePill ? (
        <button
          type="button"
          className={styles.closePill}
          onClick={(event) => {
            event.stopPropagation()
            setDismissedAt(shown.at)
          }}
        >
          {t('busyNoticeClose')}
        </button>
      ) : null}
    </div>
  )
}
