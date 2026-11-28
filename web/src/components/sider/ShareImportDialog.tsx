import { useEffect, useRef, useState, type FormEvent } from 'react'
import { useTranslate, type TranslationKey } from '../../i18n/index.js'
import { importDeepSeekShare } from '../../services/chat/backup.js'
import { ShareImportError, type ShareImportErrorKind } from '../../services/chat/shareImport.js'
import { Button } from '../base/Button.js'
import { Modal } from '../base/Modal.js'
import styles from './ShareImportDialog.module.css'

const GUIDE_KEY = 'chat-demo:deepseek-share-guide-seen'

const guideSeen = () => {
  try {
    return localStorage.getItem(GUIDE_KEY) === '1'
  } catch {
    return false
  }
}

const markGuideSeen = () => {
  try {
    localStorage.setItem(GUIDE_KEY, '1')
  } catch {
    // 存储不可用时保留本次弹窗内的输入状态。
  }
}

const errorKeys: Record<ShareImportErrorKind, TranslationKey> = {
  invalid: 'shareImportInvalid',
  notFound: 'shareImportNotFound',
  unavailable: 'shareImportUnavailable',
  network: 'shareImportNetwork',
  timeout: 'shareImportTimeout',
  tooLarge: 'shareImportTooLarge',
  invalidData: 'shareImportInvalidData',
  login: 'shareImportLogin',
  retry: 'shareImportRetry',
  loadFailed: 'shareImportLoadFailed',
  scopeChanged: 'shareImportScopeChanged',
  importDeleted: 'shareImportDeleted',
  importReset: 'shareImportReset',
  upstreamBusy: 'shareImportUpstreamBusy',
  rateLimited: 'shareImportRateLimited',
}

let recentCooldown: ShareImportError | null = null

const activeCooldown = () => (recentCooldown?.retryAt ?? 0) > Date.now() ? recentCooldown : null

export const ShareImportDialog = ({ onClose }: { onClose: () => void }) => {
  const t = useTranslate()
  const [guide, setGuide] = useState(() => !guideSeen())
  const [url, setUrl] = useState('')
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<ShareImportError | null>(activeCooldown)
  const [now, setNow] = useState(Date.now)
  const input = useRef<HTMLInputElement>(null)
  const submitting = useRef(false)
  const retryAt = error?.retryAt ?? 0
  const retrySeconds = Math.max(0, Math.ceil((retryAt - now) / 1000))
  const scopeChanged = error?.kind === 'scopeChanged'

  useEffect(() => {
    if (retryAt <= now) {
      return
    }
    const timer = window.setTimeout(() => setNow(Date.now()), Math.min(1000, retryAt - now))
    return () => window.clearTimeout(timer)
  }, [now, retryAt])

  useEffect(() => {
    if (error && !busy && !scopeChanged) {
      input.current?.focus()
    }
  }, [busy, error, scopeChanged])

  const submit = async (event: FormEvent) => {
    event.preventDefault()
    if (submitting.current || activeCooldown() || scopeChanged || !url.trim()) {
      return
    }
    submitting.current = true
    setBusy(true)
    setError(null)
    try {
      const result = await importDeepSeekShare(url)
      onClose()
      const { showToast } = await import('../base/toastState.js')
      showToast({
        key: result.changed ? 'shareImportSuccess' : 'shareImportNoChanges',
      })
    } catch (cause) {
      const failure = cause instanceof ShareImportError ? cause : new ShareImportError('network')
      recentCooldown = failure.retryAt ? failure : null
      setNow(Date.now())
      setError(failure)
    } finally {
      submitting.current = false
      setBusy(false)
    }
  }

  if (guide) {
    return (
      <Modal
        title={t('shareImportGuideTitle')}
        onClose={onClose}
        footer={
          <Button
            variant="primary"
            size="m"
            autoFocus
            onClick={() => {
              markGuideSeen()
              setGuide(false)
            }}
          >
            {t('shareImportGuideContinue')}
          </Button>
        }
      >
        <p className={styles.guide}>{t('shareImportGuideBody')}</p>
      </Modal>
    )
  }

  return (
    <Modal
      title={t('shareImportTitle')}
      closable={!busy}
      onClose={() => {
        if (!submitting.current) {
          onClose()
        }
      }}
      footer={
        <Button
          variant="primary"
          size="m"
          type="submit"
          form="deepseek-share-import"
          disabled={busy || retrySeconds > 0 || scopeChanged || !url.trim()}
        >
          {retrySeconds > 0
            ? t('shareImportRetryIn', { seconds: retrySeconds })
            : t(busy ? 'shareImportLoading' : 'shareImportButton')}
        </Button>
      }
    >
      <form id="deepseek-share-import" className={styles.form} onSubmit={submit}>
        <input
          ref={input}
          className={styles.input}
          type="url"
          inputMode="url"
          autoCapitalize="none"
          autoCorrect="off"
          spellCheck={false}
          autoFocus
          placeholder={t('shareImportPlaceholder')}
          aria-label={t('shareImportPlaceholder')}
          value={url}
          disabled={busy || scopeChanged}
          onChange={(event) => setUrl(event.target.value)}
        />
        {error ? (
          <p className={styles.error} role="alert">
            {t(errorKeys[error.kind])}
          </p>
        ) : null}
      </form>
    </Modal>
  )
}
