import clsx from 'clsx'
import { useEffect, useRef, useState, type ReactNode } from 'react'
import {
  IconDarkOutline16,
  IconDataOutline16,
  IconDownloadOutline16,
  IconFollowsystemOutline16,
  IconLightOutline16,
  IconSettingsOutline16,
  IconUploadOutline14,
} from '../base/icons.js'
import {
  BackupError,
  clearHistory,
  exportHistory,
  importHistoryMerged,
  importHistoryFromLink,
} from '../../services/chat/backup.js'
import { LinkImportError } from '../../services/chat/linkImport.js'
import { isSyncOriginAllowed } from '../../services/api/client.js'
import { isSyncV2 } from '../../services/chat/syncSignals.js'
import { useIsMobile } from '../../app/viewport.js'
import { useChatStore } from '../../services/chat/store.js'
import { regionCodes, getRegionName, provinces } from '../../services/location.js'
import {
  isChineseBrowser,
  setLocale,
  setLocation,
  setModel,
  setSafetyCheck,
  setThemePreference,
  setTtsVoice,
  setUserMeta,
  useSettings,
  type ThemePreference,
} from '../../services/settings.js'
import type { ChatModel } from '../../services/api/types.js'
import {
  formatPricePerK,
  getPublicModels,
  getSelectedPublicModel,
  setSelectedPublicModel,
  useMeta,
} from '../../services/family/meta.js'
import { useTranslate, type TranslationKey, type TranslationMessage } from '../../i18n/index.js'
import { Button } from '../base/Button.js'
import { Modal } from '../base/Modal.js'
import { Select } from '../base/Select.js'
import { showToast } from '../base/toastState.js'
import { ApiKeyConfirm, ApiKeyField, useApiKeyEditor } from './ApiKeyField.js'
import { closeSettings, closeUsageStats, useSettingsDialog, type SettingsSection } from './settingsDialogState.js'
import { AccountSection } from '../family/FamilyAccount.js'
import { UsageStatsPage } from '../family/UsageStats.js'
import styles from './Settings.module.css'

/**
 * 设置弹窗：分「通用设置」（主题、语言、朗读音色、位置）与「数据管理」（API Key、导入、导出、删除）。
 * 桌面端为居中弹窗、左侧导航；移动端为底部弹层、导航横排在内容上方
 */
export const SettingsDialog = () => {
  const open = useSettingsDialog((state) => state.open)
  return open ? <SettingsContent /> : null
}

const sections: { value: SettingsSection; label: TranslationKey; icon: ReactNode }[] = [
  {
    value: 'general',
    label: 'settingDialogAsideGeneralOptionLabel',
    icon: <IconSettingsOutline16 />,
  },
  { value: 'data', label: 'settingDialogAsideDataOptionLabel', icon: <IconDataOutline16 /> },
  // 家人版构建新增「账户」分组（CONTRACT.md v1）；main 构建该分支被常量折叠消除
  ...(__JINGLIAO_EDITION__ === 'family'
    ? [
        {
          value: 'account',
          label: 'settingDialogAsideAccountOptionLabel',
          icon: <IconDataOutline16 />,
        } as const,
      ]
    : []),
]

const SettingsContent = () => {
  const t = useTranslate()
  const isMobile = useIsMobile()
  // 打开时按调用方指定的分组选中，之后在弹窗内切换
  const [section, setSection] = useState(() => useSettingsDialog.getState().section)
  const statsOpen = useSettingsDialog((state) => state.statsOpen)
  const [statsClosing, setStatsClosing] = useState(false)
  const statsTimers = useRef<number[]>([])
  // 切换分组不丢失正在输入的 API Key 与导入状态
  const apiKeyEditor = useApiKeyEditor()
  const historyImport = useHistoryImport()
  const historyDelete = useHistoryDelete()
  const replacingHistory = useChatStore((state) => state.importingHistory)
  const historyBusy = historyImport.busy || historyDelete.busy || replacingHistory

  useEffect(
    () => () => {
      statsTimers.current.forEach((timer) => window.clearTimeout(timer))
    },
    []
  )

  const closeStats = () => {
    if (window.matchMedia('(prefers-reduced-motion: reduce)').matches) {
      closeUsageStats()
      return
    }
    setStatsClosing(true)
    statsTimers.current.push(
      window.setTimeout(() => {
        setStatsClosing(false)
        closeUsageStats()
      }, 220)
    )
  }

  return (
    <>
      <Modal
        title={statsOpen ? t('usageStats') : t('settings')}
        closable
        className={clsx(
          styles.dialog,
          statsOpen && styles.dialogStats,
          statsOpen && !statsClosing && styles.dialogStatsEnlarge,
          statsClosing && styles.dialogStatsClosing
        )}
        mainClassName={styles.dialogMain}
        onClose={() => {
          if (statsOpen) {
            closeStats()
            return
          }
          if (!historyDelete.busy) {
            closeSettings()
          }
        }}
      >
        {statsOpen ? (
          <UsageStatsPage onBack={closeStats} />
        ) : (
          <>
            <div role="tablist" className={styles.navigation}>
          {sections.map((item) => (
            <button
              key={item.value}
              type="button"
              role="tab"
              aria-selected={section === item.value}
              className={clsx(styles.navItem, section === item.value && styles.navItemActive)}
              onClick={() => setSection(item.value)}
            >
              {item.icon}
              {t(item.label)}
            </button>
          ))}
        </div>
        <div role="tabpanel" className={styles.content}>
          {section === 'general' ? (
            <>
              <ThemeSetting />
              <ModelSetting />
              <LocaleSetting />
              <TtsVoiceSetting />
              {/* Gravbit family：内容安全/元信息/地区按属主口径恒定，不暴露开关 */}
              {__JINGLIAO_EDITION__ === 'family' ? null : (
                <>
                  <LocationSetting />
                  <SafetyCheckSetting />
                  <UserMetaSetting />
                </>
              )}
            </>
          ) : section === 'account' ? (
            <AccountSection />
          ) : (
            <>
              {/* Gravbit family：Key 由服务器注入，无 API 配置入口（属主口径） */}
              {__JINGLIAO_EDITION__ === 'family' ? null : <ApiKeyField editor={apiKeyEditor} />}
              {/* P1-7（令 #054）：非自有同步域（官方域/未知域）隐藏同步入口，避免历史 POST 给官方 */}
              {isSyncOriginAllowed ? <SyncSetting /> : null}
              <ImportHistory historyImport={historyImport} disabled={historyBusy} />
              <ExportHistory disabled={historyBusy} />
              <SettingCell
                label={t('deleteAllSessions')}
                status={null}
                action={
                  <Button
                    variant="dangerOutlined"
                    size="m"
                    className={styles.cellButton}
                    disabled={historyBusy}
                    onClick={historyDelete.open}
                  >
                    {t('delete')}
                  </Button>
                }
              />
              {isMobile && __JINGLIAO_EDITION__ === 'main' ? (
                <ApiKeyConfirm editor={apiKeyEditor} />
              ) : null}
            </>
          )}
        </div>
          </>
        )}
      </Modal>
      {historyImport.file ? <ImportConfirm historyImport={historyImport} /> : null}
      {historyDelete.opened ? <DeleteAllConfirm historyDelete={historyDelete} /> : null}
    </>
  )
}

/** 删除确认保留在设置之上；失败可重试，成功只关闭确认弹窗。 */
const DeleteAllConfirm = ({
  historyDelete,
}: {
  historyDelete: ReturnType<typeof useHistoryDelete>
}) => {
  const t = useTranslate()
  return (
    <Modal
      title={t('deleteAllSessionsModalTitle')}
      className={styles.deleteConfirm}
      onClose={historyDelete.cancel}
      footer={
        <div className={styles.deleteActions} aria-busy={historyDelete.busy}>
          <Button
            variant="outlined"
            autoFocus
            disabled={historyDelete.busy}
            onClick={historyDelete.cancel}
          >
            {t('cancel')}
          </Button>
          <Button
            variant="danger"
            disabled={historyDelete.busy}
            onClick={() => void historyDelete.confirm()}
          >
            {t(historyDelete.busy ? 'historyDeleting' : 'deleteAllSessions')}
          </Button>
        </div>
      }
    >
      {t('deleteAllSessionsModalDescription')}
    </Modal>
  )
}

const useHistoryDelete = () => {
  const [opened, setOpened] = useState(false)
  const [busy, setBusy] = useState(false)
  const deleting = useRef(false)

  const confirm = async () => {
    if (deleting.current) {
      return
    }
    deleting.current = true
    setBusy(true)
    try {
      await clearHistory()
      setOpened(false)
      showToast({ key: 'historyDeleted' })
    } catch {
      showToast({ key: 'historyDeleteFailed', type: 'error' })
    } finally {
      deleting.current = false
      setBusy(false)
    }
  }

  return {
    opened,
    busy,
    open: () => setOpened(true),
    cancel: () => {
      if (!deleting.current) {
        setOpened(false)
      }
    },
    confirm,
  }
}

const LocationSetting = () => {
  const t = useTranslate()
  const locale = useSettings((state) => state.locale)
  const location = useSettings((state) => state.location)
  const province =
    location?.region === 'CN'
      ? provinces.find((item) => item.code === location.province)
      : undefined

  return (
    <SettingCell
      label={t('settingsLocation')}
      status={null}
      className={styles.locationCell}
      action={
        <div className={styles.locationSelectors}>
          {isChineseBrowser() ? (
            <>
              <Select
                ariaLabel={t('settingsLocationProvince')}
                className={styles.provinceSelect}
                value={province?.code ?? ''}
                placeholder={t('settingsLocationProvince')}
                options={provinces.map((item) => ({ value: item.code, label: item.name }))}
                onChange={(value) => {
                  if (value !== province?.code) {
                    setLocation({ region: 'CN', province: value })
                  }
                }}
              />
              <Select
                ariaLabel={t('settingsLocationCity')}
                className={styles.citySelect}
                value={province ? (location?.city ?? '') : ''}
                disabled={!province?.cities.length}
                placeholder={t('settingsLocationCity')}
                options={
                  province?.cities.map((item) => ({ value: item.code, label: item.name })) ?? []
                }
                onChange={(value) => {
                  if (province) {
                    setLocation({ region: 'CN', province: province.code, city: value })
                  }
                }}
              />
            </>
          ) : (
            <Select
              ariaLabel={t('settingsLocationRegion')}
              className={styles.regionSelect}
              value={location?.region ?? ''}
              placeholder={t('settingsLocationRegion')}
              options={regionCodes
                .map((code) => ({ value: code, label: getRegionName(code, locale) }))
                .sort((a, b) => a.label.localeCompare(b.label, locale))}
              onChange={(value) => setLocation({ region: value })}
            />
          )}
        </div>
      }
    />
  )
}

/** 模型内容安全：safety_check 输入输出审核开关 */
const SafetyCheckSetting = () => {
  const t = useTranslate()
  const safetyCheck = useSettings((state) => state.safetyCheck)
  return (
    <SettingCell
      label={t('settingsSafetyCheck')}
      status={null}
      action={
        <Select
          ariaLabel={t('settingsSafetyCheck')}
          value={safetyCheck ? 'on' : 'off'}
          options={[
            { value: 'on', label: t('settingsOn') },
            { value: 'off', label: t('settingsOff') },
          ]}
          onChange={(value) => setSafetyCheck(value === 'on')}
        />
      }
    />
  )
}

/** 用户元信息标记：日期/所在地/语言提醒开关 */
const UserMetaSetting = () => {
  const t = useTranslate()
  const userMeta = useSettings((state) => state.userMeta)
  return (
    <SettingCell
      label={t('settingsUserMeta')}
      status={null}
      action={
        <Select
          ariaLabel={t('settingsUserMeta')}
          value={userMeta ? 'on' : 'off'}
          options={[
            { value: 'on', label: t('settingsOn') },
            { value: 'off', label: t('settingsOff') },
          ]}
          onChange={(value) => setUserMeta(value === 'on')}
        />
      }
    />
  )
}

/** 三端共享历史：账号模式自动同步恒开，仅提供「立即同步」 */
const SyncSetting = () => {
  const t = useTranslate()
  const [syncBusy, setSyncBusy] = useState(false)
  const runNow = async () => {
    if (syncBusy) return
    setSyncBusy(true)
    try {
      const m = await import('../../services/chat/syncRemote.js')
      const result = await m.syncNow()
      showToast(result === 'failed' ? t('syncFailed') : result === 'skipped' ? t('syncNowSkipped') : t('syncNowDone'))
    } catch (error) {
      showToast(t('syncFailed') + '：' + (error instanceof Error ? error.message : ''))
    } finally {
      setSyncBusy(false)
    }
  }
  return (
    <SettingCell
      label={t('settingsSyncAlwaysOn')}
      status={null}
      action={
        <Button variant="outlined" size="m" className={styles.cellButton} disabled={syncBusy} onClick={() => void runNow()}>
          {t('settingsSyncNow')}
        </Button>
      }
    />
  )
}

/** 对话模型：Gravbit family 构建由 meta 公开 id 驱动（选项/存储/wire 全走公开 id，
 * 服务端失配 fallback 会导致静默错计费，禁止硬编码上游 id）；官方构建维持原标签 */
const ModelSetting = () => {
  const t = useTranslate()
  const model = useSettings((state) => state.model)
  const family = __JINGLIAO_EDITION__ === 'family'
  const prices = useMeta((state) => state.prices)
  const peak = useMeta((state) => state.peak)
  // #194：订阅 selectedModel；选择后必须重渲染，勾选才会即时移动
  const selectedModel = useMeta((state) => state.selectedModel)
  const familyModels = getPublicModels()
  const familySelected = familyModels.some((item) => item.id === selectedModel)
    ? (selectedModel as string)
    : getSelectedPublicModel()
  return (
    <>
      <SettingCell
        className={styles.modelCell}
        label={t('settingsModel')}
        status={null}
        description={family ? undefined : t('settingsModelHint')}
        action={
          <Select
            ariaLabel={t('settingsModel')}
            value={family ? familySelected : model}
            options={
              family
                ? familyModels.map((item) => {
                    const price = prices[item.id]
                    return {
                      value: item.id,
                      label:
                        typeof price === 'number'
                          ? `${item.name} · ${formatPricePerK(price)}`
                          : item.name,
                    }
                  })
                : [
                    { value: 'deepseek-flash', label: t('settingsModelFlash') },
                    { value: 'deepseek-v4-pro', label: t('settingsModelPro') },
                  ]
            }
            onChange={(value) => {
              if (family) {
                setSelectedPublicModel(value)
              } else {
                setModel(value as ChatModel)
              }
            }}
          />
        }
      />
      {family ? (
        <div className={styles.modelPeak}>
          {peak.display && t('peakScheduleNotice', { display: peak.display })}
          {peak.multiplier !== null && peak.offpeakMultiplier !== null &&
            peak.memberPeakMultiplier !== null && peak.memberOffpeakMultiplier !== null && (
              <div>{t('peakRateComparison', {
                peak: peak.multiplier, offpeak: peak.offpeakMultiplier,
                memberPeak: peak.memberPeakMultiplier, memberOffpeak: peak.memberOffpeakMultiplier,
              })}</div>
          )}
        </div>
      ) : null}
    </>
  )
}

/** JSON 输出开关：模型以 JSON 格式回答 */
const LocaleSetting = () => {
  const t = useTranslate()
  const locale = useSettings((state) => state.locale)
  return (
    <SettingCell
      label={t('settingsLocalePreference')}
      status={null}
      action={
        <Select
          ariaLabel={t('settingsLocalePreference')}
          value={locale}
          options={[
            { value: 'zh-CN', label: t('settingsLocaleZhCN'), lang: 'zh-CN' },
            { value: 'en-US', label: t('settingsLocaleEnUS'), lang: 'en' },
          ]}
          onChange={setLocale}
        />
      }
    />
  )
}

/** 朗读音色：stella（海星，女声）/ tide（暗潮，男声） */
const TtsVoiceSetting = () => {
  const t = useTranslate()
  const ttsVoice = useSettings((state) => state.ttsVoice)
  return (
    <SettingCell
      label={t('settingsTtsVoice')}
      status={null}
      action={
        <Select
          ariaLabel={t('settingsTtsVoice')}
          value={ttsVoice}
          options={[
            { value: 'stella', label: t('settingsTtsVoiceStella') },
            { value: 'tide', label: t('settingsTtsVoiceTide') },
          ]}
          onChange={setTtsVoice}
        />
      }
    />
  )
}

/** 覆盖导入的二次确认，叠在设置弹窗上 */
const ImportConfirm = ({
  historyImport,
}: {
  historyImport: ReturnType<typeof useHistoryImport>
}) => {
  const t = useTranslate()
  return (
    <Modal
      title={t('historyImportConfirmTitle')}
      className={styles.importConfirm}
      onClose={historyImport.cancel}
      footer={
        <>
          <Button variant="outlined" size="m" autoFocus onClick={historyImport.cancel}>
            {t('cancel')}
          </Button>
          <Button variant="dangerOutlined" size="m" onClick={() => void historyImport.confirm()}>
            {t('historyImportConfirm')}
          </Button>
        </>
      }
    >
      <div className={styles.importConfirmText}>{t('historyImportConfirmDescription')}</div>
    </Modal>
  )
}

const themeOptions: { value: ThemePreference; label: TranslationKey; icon: ReactNode }[] = [
  {
    value: 'light',
    label: 'avatarMenuSettingsDialogThemeSelectLightOption',
    icon: <IconLightOutline16 />,
  },
  {
    value: 'dark',
    label: 'avatarMenuSettingsDialogThemeSelectDarkOption',
    icon: <IconDarkOutline16 />,
  },
  {
    value: 'system',
    label: 'avatarMenuSettingsDialogThemeSelectSystemOption',
    icon: <IconFollowsystemOutline16 />,
  },
]

/**
 * 主题项：标题下方浅色 / 深色 / 跟随系统三个选块。
 * 与下方语言选项连续排列。
 */
const ThemeSetting = () => {
  const t = useTranslate()
  const themePreference = useSettings((state) => state.themePreference)
  const label = t('avatarMenuSettingsDialogThemeItemLabel')
  return (
    <div className={styles.theme}>
      {label}
      <div role="radiogroup" aria-label={label} className={styles.themeOptions}>
        {themeOptions.map((option) => (
          <button
            key={option.value}
            type="button"
            role="radio"
            aria-checked={themePreference === option.value}
            className={clsx(
              styles.themeOption,
              themePreference === option.value && styles.themeOptionSelected
            )}
            onClick={() => setThemePreference(option.value)}
          >
            {option.icon}
            {t(option.label)}
          </button>
        ))}
      </div>
    </div>
  )
}

/** `reason` 为失败原因的文案 key，展示时按当前语言翻译后填入 `message` 参数。 */
type Status = (TranslationMessage & { error?: boolean; reason?: TranslationKey }) | null

/** 导出失败附带原因：预期的错误用对应文案作原因，其他错误用错误信息。 */
const errorStatus = (key: TranslationKey, error: unknown): Status => ({
  key,
  ...(error instanceof BackupError
    ? { reason: error.key }
    : { params: { message: error instanceof Error ? error.message : String(error) } }),
  error: true,
})

/** 设置行的通用骨架（家人版账户页复用） */
export const SettingCell = ({
  label,
  description,
  status,
  action,
  className,
}: {
  label: string
  description?: string
  status: Status
  action: ReactNode
  className?: string
}) => {
  const t = useTranslate()
  return (
    <div className={clsx(styles.cell, styles.row, className)}>
      <div className={styles.text}>
        <div className={styles.label}>{label}</div>
        {status || description ? (
          <div className={clsx(styles.description, status?.error && styles.error)}>
            {status
              ? t(status.key, status.reason ? { message: t(status.reason) } : status.params)
              : description}
          </div>
        ) : null}
      </div>
      {action}
    </div>
  )
}

/**
 * 链接导入 Web 入口：令 #063（同步 v2）改由服务端拉取（/api/v1/import/link + 轮询），
 * 不再受 OBS 无 CORS 限制——探测到服务端 v2 即显示；v1 服务端仍隐藏并按 W-3 裁决 C 给引导文案。
 */
const HISTORY_LINK_IMPORT_WEB = false

/** W-3（令 #006）：导入=按时间合并（merge 非覆盖）；支持上传 zip 与官方下载链接两条路。 */
const LINK_ERROR_KEYS: Record<LinkImportError['kind'], TranslationKey> = {
  invalid: 'historyLinkInvalid',
  expired: 'historyLinkExpired',
  forbidden: 'historyImportFailed',
  cors: 'historyLinkCors',
  tooLarge: 'historyLinkTooLarge',
  network: 'historyLinkNetwork',
}

const useHistoryImport = () => {
  const [file, setFile] = useState<File | null>(null)
  const [busy, setBusy] = useState(false)
  const [status, setStatus] = useState<Status>(null)
  const [link, setLink] = useState('')
  const importing = useRef(false)

  const run = async (
    task: () => Promise<{ newSessions: number; mergedMessages: number }>,
    kind: 'file' | 'link'
  ) => {
    if (importing.current) {
      return
    }
    importing.current = true
    setBusy(true)
    setStatus(null)
    try {
      const result = await task()
      if (result.newSessions === 0 && result.mergedMessages === 0) {
        // 合法 ZIP 只是没有新增 → 已是最新；链接 0/0 仍可能是无法识别的导出内容
        setStatus(
          kind === 'file'
            ? { key: 'historyImportNoChanges' }
            : { key: 'historyImportEmpty', error: true }
        )
        return
      }
      setStatus({
        key: 'historyMergedSummary',
        params: { sessions: result.newSessions, messages: result.mergedMessages },
      })
    } catch (error) {
      if (error instanceof LinkImportError) {
        setStatus({ key: LINK_ERROR_KEYS[error.kind], error: true })
      } else if (error instanceof BackupError) {
        setStatus({ key: error.key, error: true })
      } else {
        setStatus({ key: 'historyImportFailed', error: true })
      }
    } finally {
      importing.current = false
      setBusy(false)
    }
  }

  const confirm = async () => {
    if (!file) {
      return
    }
    setFile(null)
    await run(() => importHistoryMerged(file), 'file')
  }

  const importLink = async () => {
    const url = link.trim()
    if (!url) {
      return
    }
    await run(() => importHistoryFromLink(url), 'link')
  }

  return { file, busy, status, link, setLink, importLink, select: setFile, cancel: () => setFile(null), confirm }
}

/** 导入 = 按时间合并：上传 zip 或粘贴官方下载链接（两条路同管道）。 */
const ImportHistory = ({
  historyImport,
  disabled,
}: {
  historyImport: ReturnType<typeof useHistoryImport>
  disabled: boolean
}) => {
  const t = useTranslate()
  const inputRef = useRef<HTMLInputElement>(null)

  return (
    <>
      <SettingCell
        label={t('historyImport')}
        status={historyImport.status}
        action={
          <>
            <Button
              variant="outlined"
              size="m"
              className={clsx(styles.cellButton, styles.uploadButton)}
              disabled={disabled}
              onClick={() => inputRef.current?.click()}
            >
              <IconUploadOutline14 />
              {t('upload')}
            </Button>
            <input
              ref={inputRef}
              type="file"
              accept=".zip,application/zip,application/x-zip-compressed"
              hidden
              onChange={(event) => {
                const file = event.target.files?.[0]
                event.target.value = ''
                if (file) {
                  historyImport.select(file)
                }
              }}
            />
          </>
        }
      />
      {/* 令 #063：服务端 v2 可用时显示链接导入（服务端下载+合并，客户端只轮询）；
          v1 服务端沿用 W-3 裁决 C 的 App 引导文案 */}
      {HISTORY_LINK_IMPORT_WEB || isSyncV2() ? (
        <div className={styles.cell} style={{ display: 'flex', gap: 8, alignItems: 'center' }}>
          <input
            id="history-import-link"
            name="history-import-link"
            type="url"
            className={styles.linkInput}
            placeholder={t('historyLinkPlaceholder')}
            value={historyImport.link}
            disabled={disabled}
            onChange={(event) => historyImport.setLink(event.target.value)}
            onKeyDown={(event) => {
              if (event.key === 'Enter' && !event.nativeEvent.isComposing) {
                event.preventDefault()
                void historyImport.importLink()
              }
            }}
          />
          <Button
            variant="outlined"
            size="m"
            className={styles.cellButton}
            disabled={disabled || !historyImport.link.trim()}
            onClick={() => void historyImport.importLink()}
          >
            {t('historyLinkButton')}
          </Button>
        </div>
      ) : (
        <div className={styles.cell} style={{ paddingTop: 8, paddingBottom: 8 }}>
          <div style={{ fontSize: 13, lineHeight: '20px', color: 'var(--dsw-alias-label-secondary, #81858c)' }}>
            {t('historyLinkAppGuide')}
          </div>
        </div>
      )}
    </>
  )
}

/** 将全部会话及图片导出为 ZIP 文件并下载 */
const ExportHistory = ({ disabled }: { disabled: boolean }) => {
  const t = useTranslate()
  const empty = useChatStore((state) => state.sessions.length === 0)
  const [busy, setBusy] = useState(false)
  const [status, setStatus] = useState<Status>(null)

  const onExport = async () => {
    setBusy(true)
    setStatus(null)
    try {
      const { name, blob } = await exportHistory()
      const url = URL.createObjectURL(blob)
      const link = document.createElement('a')
      link.href = url
      link.download = name
      link.click()
      setTimeout(() => URL.revokeObjectURL(url), 10_000)
    } catch (error) {
      setStatus(errorStatus('historyExportFailed', error))
    } finally {
      setBusy(false)
    }
  }

  return (
    <SettingCell
      label={t('exportAllLabel')}
      status={status}
      action={
        <Button
          variant="outlined"
          size="m"
          className={styles.cellButton}
          disabled={disabled || busy || empty}
          onClick={() => void onExport()}
        >
          <IconDownloadOutline16 />
          {t('exportAllDownload')}
        </Button>
      }
    />
  )
}
