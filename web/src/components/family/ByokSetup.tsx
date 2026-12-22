// Gravbit BYOK 配置页（/byok，family 构建独占）：用户自带 Key，明示仅存本设备不上传；
// 免责一句；进入后 SPA 根路径（BYOK 模式直连官方）。静态壳公开可访问（管理端 gate 白名单）。
import { asset } from '../../services/asset.js'
import { useTheme } from '../../app/theme.js'
import { useEffect, useState } from 'react'
import { useTranslate, type TranslationKey } from '../../i18n/index.js'
import { LanguagePicker } from '../settings/LanguagePicker.js'
import { BackupError } from '../../services/chat/history/errors.js'
import { Button } from '../base/Button.js'
import { clearPlatformSavedKey, enterByok, getMode } from '../../services/family/byok.js'
import { clearAllAccountData } from '../../services/family/account.js'
import styles from './ByokSetup.module.css'
import settingsStyles from '../settings/Settings.module.css'

export const ByokSetup = ({ onOpenHistory }: { onOpenHistory?: () => void }) => {
  const t = useTranslate()
  const theme = useTheme()
  const [key, setKey] = useState('')
  const [error, setError] = useState<TranslationKey | null>(null)
  // W-15 P1-9：进入 BYOK 会清空平台本地数据（不可逆），先二次确认并给导出入口
  const [confirming, setConfirming] = useState(false)
  const [exportState, setExportState] = useState<'idle' | 'busy' | 'done'>('idle')
  // #227：平台账号已登录时打开本页，同样不保留 gate 注入的 Key（登录与自带 Key 互斥）
  useEffect(() => {
    if (getMode() !== 'byok') {
      clearPlatformSavedKey()
    }
  }, [])
  const submit = () => {
    const trimmed = key.trim()
    if (!trimmed) {
      setError('byokKeyRequired')
      return
    }
    if (__GRAVBIT_STANDALONE__) {
      // No platform history exists on this deployment. Changing a key must not delete local chats.
      try {
        enterByok(trimmed)
        location.replace('/')
      } catch {
        setError('byokStorageUnavailable')
      }
      return
    }
    setConfirming(true)
  }
  // W-13（令 #040）：进入 BYOK 前清空平台模式本地数据（两种模式数据分开）
  const proceed = () => {
    if (exportState === 'busy') return
    void clearAllAccountData().then(() => {
      enterByok(key.trim())
      // #229：/byok/app 是 gate 公开 SPA 壳，免登录直入 BYOK
      location.assign('/byok/app')
    }).catch(() => setError('byokStorageUnavailable'))
  }
  const exportFirst = async () => {
    setError(null)
    setExportState('busy')
    try {
      const { exportHistory } = await import('../../services/chat/backup.js')
      const { name, blob } = await exportHistory()
      const url = URL.createObjectURL(blob)
      const link = document.createElement('a')
      link.href = url
      link.download = name
      link.click()
      setTimeout(() => URL.revokeObjectURL(url), 10_000)
      setExportState('done')
    } catch (err) {
      setError(err instanceof BackupError ? err.key : 'byokExportFailed')
      setExportState('idle')
    }
  }
  return (
    <div className={`${styles.byokPage} ${styles.byokPageWithFooter}`}>
      <main className={styles.byokContent}>
        <img src={asset(`/brand/gravbit-lockup-${theme}.svg`)} alt={t('appName')} className={styles.byokLockup} />
        <div className={styles.byokCard}>
          <div className={styles.byokLanguage}><LanguagePicker showLabel /></div>
          <h1 className={styles.byokTitle}>{t('byokTitle')}</h1>
          <div className={settingsStyles.apiKeyInput}>
            <input
              type="password"
              aria-label={t('byokKeyLabel')}
              placeholder={t('byokKeyPlaceholder')}
              autoComplete="off"
              spellCheck={false}
              value={key}
              disabled={exportState === 'busy'}
              onChange={(event) => {
                setKey(event.target.value)
                setError(null)
                setConfirming(false)
              }}
              onKeyDown={(event) => {
                if (event.key === 'Enter' && !event.nativeEvent.isComposing) {
                  submit()
                }
              }}
            />
          </div>
          {error ? <div role="alert" className={settingsStyles.error}>{t(error)}</div> : null}
          <div className={styles.byokPrivacy}>{t('byokPrivacyNote')}</div>
          <div className={styles.byokDisclaimer}>{t('byokDisclaimer')}</div>
          {confirming ? (
            <div className={styles.byokWarn}>
              <div>{t('byokClearWarn')}</div>
              <div className={styles.byokWarnActions}>
                <Button variant="outlined" size="m" disabled={exportState === 'busy'} onClick={() => void exportFirst()}>
                  {exportState === 'busy'
                    ? t('byokExporting')
                    : exportState === 'done'
                      ? t('byokExported')
                      : t('byokExportFirst')}
                </Button>
                <Button variant="primary" size="m" disabled={exportState === 'busy'} onClick={proceed}>
                  {t('byokClearEnter')}
                </Button>
              </div>
              <button type="button" className={styles.byokCancel} disabled={exportState === 'busy'} onClick={() => setConfirming(false)}>
                {t('byokCancel')}
              </button>
            </div>
          ) : (
            <Button variant="primary" size="m" disabled={!key.trim()} onClick={submit}>
              {t('byokEnter')}
            </Button>
          )}
          {onOpenHistory ? (
            <Button variant="outlined" size="m" onClick={onOpenHistory}>{t('byokOpenHistory')}</Button>
          ) : null}
          {!__GRAVBIT_STANDALONE__ ? (
            <>
              <a href="/login" className={styles.byokPlatformLink}>{t('byokPlatformHint')}</a>
              <div className={styles.byokPlatformNote}>
                <div>{t('loginWillClearKey')}</div>
                <div>{t('byokLoginSelfCheck')}</div>
              </div>
            </>
          ) : null}
        </div>
      </main>
    </div>
  )
}
