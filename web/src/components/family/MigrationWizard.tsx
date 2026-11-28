// BYOK → 平台账号迁移向导（令 #063）：显式同意 → （登录）→ 统计与分片上传 → 合并不覆盖 → 成功清本地 / 失败续传。
// family 构建独占；平台模式启动时若有未完成意图则自动恢复向导并暂停周期同步。
import { useEffect, useState } from 'react'
import { useTranslate } from '../../i18n/index.js'
import { Button } from '../base/Button.js'
import { Modal } from '../base/Modal.js'
import { showToast } from '../base/toastState.js'
import { exitByok, getMode, hasSavedKey, markKeyClearToastPending } from '../../services/family/byok.js'
import { clearAllAccountData } from '../../services/family/account.js'
import {
  beginMigration,
  clearMigrationIntent,
  loginForMigration,
  collectMigrationStats,
  getMigrationProgress,
  hasPendingMigration,
  runMigration,
  type MigrationStats,
} from '../../services/family/migrate.js'
import { closeMigrationWizard, useMigrationWizard } from './migrationState.js'
import settingsStyles from '../settings/Settings.module.css'
import styles from './MigrationWizard.module.css'

const fmt = (value: number) => value.toLocaleString('zh-CN')

export const MigrationWizard = () => {
  const t = useTranslate()
  const open = useMigrationWizard((state) => state.open)
  const mode = getMode()
  const [stats, setStats] = useState<MigrationStats | null>(null)
  const [consented, setConsented] = useState(false)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [step, setStep] = useState<'consent' | 'login' | 'upload'>('upload')
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [loggingIn, setLoggingIn] = useState(false)
  const [progress, setProgress] = useState<{ done: number; total: number; current: string | null } | null>(null)
  const resumed = getMigrationProgress() !== null

  // 平台模式启动：存在未完成意图 → 暂停周期同步（防止 BYOK 数据未同意就被上传），并恢复向导
  useEffect(() => {
    if (mode !== 'platform' || !hasPendingMigration()) {
      return
    }
    void import('../../services/chat/syncRemote.js').then((sync) => sync.stopAutoSync())
    void collectMigrationStats().then(setStats)
    useMigrationWizard.setState({ open: true })
  }, [mode])

  useEffect(() => {
    if (open && stats === null) {
      void collectMigrationStats().then(setStats)
    }
  }, [open, stats])

  if (!open) {
    return null
  }

  // BYOK 模式：先同意，再用服务端登录接口（不走 /login 表单，避免 W-13 清本地）
  if (mode === 'byok' && step === 'upload') {
    setStep('consent')
  }

  const doLogin = async () => {
    if (!email.trim() || !password) {
      setError(t('migrateLoginRequired'))
      return
    }
    setLoggingIn(true)
    setError(null)
    try {
      await loginForMigration(email.trim(), password)
      exitByok()
      // #227：登录即删本地 Key；跳转后由 App 统一提示
      markKeyClearToastPending()
      location.assign('/')
    } catch (caught) {
      setError((caught as Error).message || t('migrateLoginFailed'))
    } finally {
      setLoggingIn(false)
    }
  }

  const start = async () => {
    setBusy(true)
    setError(null)
    try {
      const result = await runMigration((state) => setProgress(state))
      if (result.ok) {
        clearMigrationIntent()
        showToast({ key: 'migrateDone' })
        // 成功：清本地 BYOK 副本后整页刷新，平台模式按云端清单重新拉齐
        await clearAllAccountData()
        location.assign('/')
        return
      }
      setError(t('migrateFailed', { failed: result.failed.length }))
    } catch (caught) {
      setError((caught as Error).message || t('migrateFailedGeneric'))
    } finally {
      setBusy(false)
    }
  }

  const byokConsent = mode === 'byok'
  const total = stats?.sessions ?? 0
  const percent = progress && progress.total > 0 ? Math.round((progress.done / progress.total) * 100) : 0

  return (
    <Modal
      title={t('migrateTitle')}
      onClose={() => {
        if (!busy) {
          closeMigrationWizard()
        }
      }}
      footer={
        byokConsent && step === 'consent' ? (
          <div className={styles.actions}>
            <Button variant="outlined" size="m" disabled={busy} onClick={closeMigrationWizard}>
              {t('migrateCancel')}
            </Button>
            <Button
              variant="primary"
              size="m"
              disabled={!consented || stats === null}
              onClick={() => {
                beginMigration()
                setError(null)
                setStep('login')
              }}
            >
              {t('migrateStart')}
            </Button>
          </div>
        ) : byokConsent ? (
          <div className={styles.actions}>
            <Button variant="outlined" size="m" disabled={loggingIn} onClick={() => setStep('consent')}>
              {t('migrateBack')}
            </Button>
            <Button
              variant="primary"
              size="m"
              disabled={loggingIn || !email.trim() || !password}
              onClick={() => void doLogin()}
            >
              {loggingIn ? t('migrateLoggingIn') : t('migrateLoginButton')}
            </Button>
          </div>
        ) : (
          <div className={styles.actions}>
            <Button variant="outlined" size="m" disabled={busy} onClick={closeMigrationWizard}>
              {t('migrateLater')}
            </Button>
            <Button variant="primary" size="m" disabled={busy || total === 0} onClick={() => void start()}>
              {busy ? t('migrateRunning') : resumed ? t('migrateRetry') : t('migrateStartUpload')}
            </Button>
          </div>
        )
      }
    >
      {byokConsent && step === 'login' ? (
        <div className={styles.body}>
          <div className={settingsStyles.apiKeyInput}>
            <input
              type="email"
              placeholder={t('migrateLoginEmail')}
              autoComplete="email"
              value={email}
              disabled={loggingIn}
              onChange={(event) => setEmail(event.target.value)}
            />
          </div>
          <div className={settingsStyles.apiKeyInput}>
            <input
              type="password"
              placeholder={t('migrateLoginPassword')}
              autoComplete="current-password"
              value={password}
              disabled={loggingIn}
              onChange={(event) => setPassword(event.target.value)}
              onKeyDown={(event) => {
                if (event.key === 'Enter' && !event.nativeEvent.isComposing) {
                  void doLogin()
                }
              }}
            />
          </div>
          {hasSavedKey() ? <p className={styles.hint}>{t('loginWillClearKey')}</p> : null}
          {error ? <div className={styles.error}>{error}</div> : null}
        </div>
      ) : byokConsent ? (
        <div className={styles.body}>
          <div className={styles.stats}>
            {stats === null
              ? t('migrateStatLoading')
              : t('migrateStats', {
                  sessions: fmt(stats.sessions),
                  messages: fmt(stats.messages),
                  images: fmt(stats.images),
                })}
          </div>
          <label className={styles.consent}>
            <input
              type="checkbox"
              checked={consented}
              onChange={(event) => setConsented(event.target.checked)}
              disabled={busy}
            />
            <span>{t('migrateConsent')}</span>
          </label>
        </div>
      ) : (
        <div className={styles.body}>
          <div className={styles.stats}>
            {stats === null
              ? t('migrateStatLoading')
              : t('migrateStats', {
                  sessions: fmt(stats.sessions),
                  messages: fmt(stats.messages),
                  images: fmt(stats.images),
                })}
          </div>
          {progress ? (
            <div className={styles.progressBlock}>
              <div className={styles.progressText}>
                {t('migrateProgress', { done: progress.done, total: progress.total })}
                {progress.current ? ` · ${progress.current}` : ''}
              </div>
              <div className={styles.progressTrack}>
                <div className={styles.progressBar} style={{ width: `${percent}%` }} />
              </div>
            </div>
          ) : null}
          {error ? <div className={styles.error}>{error}</div> : null}
        </div>
      )}
    </Modal>
  )
}
