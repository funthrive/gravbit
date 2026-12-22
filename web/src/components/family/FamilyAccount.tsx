// 家人版账户 UI（family 构建独占，main 构建不引用）：右下角余额角标 + 设置里的账户页。
// 余额语义=后端账户余额（/api/v1/me/balance），展示一律用服务端 *_display 串；
// 计费展示不出现官方价目/上游品牌（统括定价口径）。
import { useEffect, useRef, useState } from 'react'
import { useTranslate, type TranslationKey } from '../../i18n/index.js'
import { useSettings } from '../../services/settings.js'
import { copyText } from '../../utils/clipboard.js'
import { exitByok, getMode, setByokKey } from '../../services/family/byok.js'
import { isPeakAt, nextPeakBoundary, useMeta } from '../../services/family/meta.js'
import {
  getMembershipStatus,
  useMembershipStatus as useMembershipStatusStore,
} from '../../services/family/membership.js'
import { Button } from '../base/Button.js'
import { Modal } from '../base/Modal.js'
import { ByokExitConfirm } from './ByokExitConfirm.js'
import { showToast } from '../base/toastState.js'
import { openSettings, openUsageStats } from '../settings/settingsDialogState.js'
import { openMigrationWizard } from './migrationState.js'
import { qqEnabled, startQqBinding } from '../../services/family/qqAuth.js'
import { createInvite, getInvite, type InviteInfo } from '../../services/family/invite.js'
import { MembershipEntry, MembershipPage } from './Membership.js'
import {
  alipayOnlineEnabled,
  checkAlipayPending,
  claimAlipayTrade,
  clearAlipayPending,
  createAlipayPageOrder,
  getAlipayPending,
  launchAlipayCheckout,
  setAlipayPending,
  type AlipayPending,
} from '../../services/family/alipayRecharge.js'
import { SettingCell } from '../settings/SettingsDialog.js'
import {
  applyUpdate,
  shellOpenUpdateDialog,
  skipThisVersion,
  startUpdatePolling,
  updateNoticed,
  useUpdateCheck,
} from '../../services/family/update.js'
import {
  bindEmail,
  cropSquare,
  deleteMyAccount,
  deleteMyData,
  FamilyApiError,
  formatMicro,
  getAccountDeleteQuote,
  logout,
  saveAvatar,
  saveNickname,
  redeemCode,
  redeemErrorKey,
  redeemHistory,
  refreshBalance,
  sendBindEmailCode,
  startAccountPolling,
  useFamilyAccount,
  type AccountDeleteQuote,
  type RedeemRecord,
} from '../../services/family/account.js'
import styles from '../settings/Settings.module.css'

/** 服务端金额 *_display 串可能不带符号；统一补 ￥，避免“余额 0.85” */
const moneyText = (value: string | null | undefined, fallback = '—'): string => {
  const text = (value ?? '').trim()
  if (!text) {
    return fallback
  }
  return /^[¥￥]/.test(text) ? text : `￥${text}`
}

const inviteCreditText = (value: string | null | undefined): string | null => {
  const amount = value?.replace(/^[¥￥]/, '').trim()
  if (!amount || !/^\d+(?:\.\d+)?$/.test(amount) || !(Number(amount) > 0)) {
    return null
  }
  return moneyText(amount.replace(/\.00$/, ''))
}

const DELETE_BLOCKER_KEYS: Record<string, TranslationKey> = {
  REQUEST_IN_PROGRESS: 'accountDeleteBlockerRequest',
  REFUND_UNSUPPORTED: 'accountDeleteBlockerRefund',
  ALIPAY_UNAVAILABLE: 'accountDeleteBlockerAlipay',
  BALANCE_NEGATIVE: 'accountDeleteBlockerBalance',
}

/** 手机号日常展示：前三后四，中间 ****（+86 前缀不计入） */
const maskPhone = (value: string | null | undefined): string => {
  const s = (value ?? '').trim().replace(/^\+?86/, '')
  if (!s) return ''
  if (s.length <= 7) return `${s.slice(0, 1)}****${s.slice(-2)}`
  return `${s.slice(0, 3)}****${s.slice(-4)}`
}

/** 绑定邮箱：客户端只做格式预检，最终以服务端 EMAIL_RE 为准 */
const EMAIL_RE = /^[^\s@]+@[^\s@]+\.[^\s@]+$/

/** 右下角：峰谷状态 + 账户余额 + 今日花费（全部来自后端；点击进设置里的账户页） */
export const AccountBadge = () => {
  const t = useTranslate()
  const balance = useFamilyAccount((state) => state.balance)
  const peakInfo = useMeta((state) => state.peak)
  const schedule = peakInfo.schedule
  const member = useMembershipStatusStore((state) => state.status?.active === true)
  const [peak, setPeak] = useState(() => isPeakAt(schedule))
  useEffect(startAccountPolling, [])
  useEffect(() => {
    if (__JINGLIAO_EDITION__ === 'family' && getMode() === 'platform') {
      void getMembershipStatus()
    }
  }, [])
  useEffect(() => {
    let timer: number | undefined
    const update = () => setPeak(isPeakAt(schedule))
    const scheduleNext = () => {
      if (timer !== undefined) {
        window.clearTimeout(timer)
      }
      update()
      const boundary = nextPeakBoundary(schedule)
      // 边界后多等 1 秒，避开本机时钟/定时器提前触发；无边界时每分钟兜底。
      const delay = boundary ? Math.max(1000, boundary - Date.now() + 1000) : 60_000
      timer = window.setTimeout(scheduleNext, delay)
    }
    scheduleNext()
    const onVisibility = () => {
      if (document.visibilityState === 'visible') {
        scheduleNext()
      }
    }
    document.addEventListener('visibilitychange', onVisibility)
    return () => {
      if (timer !== undefined) {
        window.clearTimeout(timer)
      }
      document.removeEventListener('visibilitychange', onVisibility)
    }
  }, [schedule])
  if (!balance && !peak) {
    return null
  }
  const empty = !!balance && balance.balanceMicro <= 0 &&
    (balance.tempFlashTokens === 0 || (balance.tempExpiresAt ?? 0) <= Date.now())
  const badgeKind = member && peak ? 'member' : peak ? 'peak' : 'offpeak'
  const badgeLabel =
    badgeKind === 'member' ? t('badgeMember') : badgeKind === 'peak' ? t('badgePeak') : t('badgeOffpeak')
  const multiplier = peak
    ? member ? peakInfo.memberPeakMultiplier : peakInfo.multiplier
    : member ? peakInfo.memberOffpeakMultiplier : peakInfo.offpeakMultiplier
  const badgeTitle = multiplier === null ? badgeLabel : t('badgeTitleRate', { label: badgeLabel, multiplier })
  const badgeBackground = badgeKind === 'member' ? '#D6F2EA' : badgeKind === 'peak' ? '#FFE9A8' : '#E7F5EC'
  const badgeColor = badgeKind === 'member' ? '#0B6B55' : badgeKind === 'peak' ? '#8a6d00' : '#1A7F37'
  // W-10（令 #026）：胶囊改为标题行内联（SessionView 挂载），不再 fixed 浮层挡正文
  return (
    <div
      onClick={() => openSettings('account')}
      style={{
        display: 'flex',
        gap: 6,
        alignItems: 'center',
        flexShrink: 0,
        whiteSpace: 'nowrap',
        cursor: 'pointer',
        fontSize: 11,
      }}
      title={badgeTitle}
    >
      <span
        data-badge={badgeKind}
        style={{
          background: badgeBackground,
          color: badgeColor,
          borderRadius: 999,
          padding: '2px 8px',
          fontWeight: 600,
          display: 'inline-flex',
          alignItems: 'center',
          gap: 3,
        }}
      >
        {badgeKind === 'member' ? (
          <span aria-hidden style={{ fontSize: 9, lineHeight: 1 }}>
            ◆
          </span>
        ) : null}
        {badgeLabel}
      </span>
      {balance ? (
        <span style={{ background: 'var(--dsw-alias-bg-skeleton)', borderRadius: 999, padding: '2px 8px', color: 'var(--dsw-alias-label-secondary, #555)' }}>
          今日 ￥{formatMicro(balance.todayCostMicro)}
        </span>
      ) : null}
      {balance ? (
        <span
          style={{
            background: 'var(--dsw-alias-bg-skeleton)',
            borderRadius: 999,
            padding: '2px 8px',
            color: empty ? 'var(--dsw-alias-state-error-primary, #c0392b)' : 'var(--dsw-alias-label-secondary, #555)',
          }}
        >
          {`余额 ${moneyText(balance.balanceDisplay ?? formatMicro(balance.balanceMicro))}`}
        </span>
      ) : null}
    </div>
  )
}

/** 账户页底部举报入口（令 #124 P0）：帮助弹层之外再固定一行，文案按法务 P0-5。 */
const ReportAbuseLine = () => {
  const t = useTranslate()
  return (
    <div className={styles.reportAbuse}>
      {t('accountReportAbuseBefore')}
      <a href="/privacy">{t('menuHostedContact')}</a>
      {t('accountReportAbuseAfter')}
    </div>
  )
}

/** 设置里的账户页：BYOK 模式=仅密钥管理+切换平台；平台模式=余额概览+兑值码+记录+充值+价格+隐私+版本+退出 */
const ByokSection = () => {
  const t = useTranslate()
  const [confirmSwitch, setConfirmSwitch] = useState(false)
  const [draftKey, setDraftKey] = useState('')
  const [editingKey, setEditingKey] = useState(false)
  const [keyError, setKeyError] = useState(false)
  const switchButton = useRef<HTMLButtonElement | null>(null)
  const apiKey = useSettings((state) => state.apiKey)
  return (
    <>
      <SettingCell
        label={t('byokTitle')}
        status={null}
        description={t('byokPrivacyNote')}
        action={null}
      />
      <div className={styles.cell}>
        <div className={styles.apiKey}>
          {editingKey || !apiKey ? (
            <form
              className={styles.apiKeyInput}
              onSubmit={(event) => {
                event.preventDefault()
                const next = draftKey.trim()
                if (!next) return
                try {
                  setByokKey(next)
                  useSettings.setState({ apiKey: next })
                  setDraftKey('')
                  setKeyError(false)
                  setEditingKey(false)
                } catch {
                  setKeyError(true)
                }
              }}
            >
              <input
                type="password"
                autoComplete="off"
                aria-label={t('byokKeyLabel')}
                placeholder={t('byokKeyPlaceholder')}
                value={draftKey}
                onChange={(event) => setDraftKey(event.target.value)}
              />
              <button type="submit" className={styles.confirm} disabled={!draftKey.trim()}>{t('confirm')}</button>
              {apiKey ? (
                <button type="button" className={styles.confirm} onClick={() => {
                  setEditingKey(false)
                  setDraftKey('')
                  setKeyError(false)
                }}>{t('cancel')}</button>
              ) : null}
            </form>
          ) : (
            <div className={styles.apiKeySaved}>
              <span className={styles.apiKeyMask}>••••••••</span>
              <button type="button" className={styles.confirm} onClick={() => setEditingKey(true)}>
                {t('byokChangeKey')}
              </button>
            </div>
          )}
          {keyError ? <div role="alert" className={styles.error}>{t('byokStorageUnavailable')}</div> : null}
        </div>
      </div>
      {!__GRAVBIT_STANDALONE__ ? (
        <>
          <SettingCell
            label={t('migrateEntry')}
            status={null}
            action={
              <Button
                variant="outlined"
                size="m"
                className={styles.cellButton}
                onClick={() => openMigrationWizard()}
              >
                {t('migrateEntry')}
              </Button>
            }
          />
          <SettingCell
            label={t('byokSwitchPlatform')}
            status={null}
            description={t('loginWillClearKey')}
            action={
              <Button
                variant="outlined"
                size="m"
                className={styles.cellButton}
                onClick={(event) => {
                  switchButton.current = event.currentTarget
                  setConfirmSwitch(true)
                }}
              >
                {t('byokSwitchPlatform')}
              </Button>
            }
          />
          {confirmSwitch ? (
            <ByokExitConfirm
              kind="switch-account"
              onCancel={() => {
                setConfirmSwitch(false)
                switchButton.current?.focus()
              }}
              onConfirm={() => {
                exitByok()
                location.assign('/login')
              }}
            />
          ) : null}
          <ReportAbuseLine />
        </>
      ) : null}
    </>
  )
}

export const AccountSection = () => {
  if (getMode() === 'byok') {
    return <ByokSection />
  }
  return <PlatformAccountSection />
}

const PlatformAccountSection = () => {
  const [membershipOpen, setMembershipOpen] = useState(false)
  return (
    <>
      <div style={{ display: membershipOpen ? 'none' : undefined }}>
        <PlatformSection onOpenMembership={() => setMembershipOpen(true)} />
      </div>
      {membershipOpen ? <MembershipPage onBack={() => setMembershipOpen(false)} /> : null}
    </>
  )
}

const PlatformSection = ({ onOpenMembership }: { onOpenMembership: () => void }) => {
  const t = useTranslate()
  const email = useFamilyAccount((state) => state.email)
  const phone = useFamilyAccount((state) => state.phone)
  const uidNo = useFamilyAccount((state) => state.uidNo)
  const balance = useFamilyAccount((state) => state.balance)
  const [records, setRecords] = useState<RedeemRecord[] | null>(null)
  const [historyFailed, setHistoryFailed] = useState(false)
  const [code, setCode] = useState('')
  const [redeeming, setRedeeming] = useState(false)
  const [loggingOut, setLoggingOut] = useState(false)
  const [redeemError, setRedeemError] = useState<string | null>(null)
  const [deleteDataOpened, setDeleteDataOpened] = useState(false)
  const [deleteDataBusy, setDeleteDataBusy] = useState(false)
  const [deleteAccountOpened, setDeleteAccountOpened] = useState(false)
  const [deleteAccountBusy, setDeleteAccountBusy] = useState(false)
  const [deleteAccountQuote, setDeleteAccountQuote] = useState<AccountDeleteQuote | null>(null)
  const [deleteAccountQuoteLoading, setDeleteAccountQuoteLoading] = useState(false)
  const [deleteAccountQuoteError, setDeleteAccountQuoteError] = useState<string | null>(null)
  const deleteAccountQuoteSeq = useRef(0)
  const [avatarSaving, setAvatarSaving] = useState(false)
  const [deleteAccountError, setDeleteAccountError] = useState<string | null>(null)
  const [updateDialogOpen, setUpdateDialogOpen] = useState(false)
  const [statusOpen, setStatusOpen] = useState(false)
  const [highlightRecharge, setHighlightRecharge] = useState(false)
  const [backupOpen, setBackupOpen] = useState(false)
  const [payRefCopied, setPayRefCopied] = useState(false)
  const [claimTradeNo, setClaimTradeNo] = useState('')
  const [claimBusy, setClaimBusy] = useState(false)
  const [claimMsg, setClaimMsg] = useState<string | null>(null)
  const [claimOk, setClaimOk] = useState(false)
  const payRef = useFamilyAccount((state) => state.payRef)
  const [skipNever, setSkipNever] = useState(true)
  const [versionName, setVersionName] = useState<string | null>(null)
  const [hasUpdate, setHasUpdate] = useState(false)
  const [invite, setInvite] = useState<InviteInfo | null>(null)
  const [inviteLoading, setInviteLoading] = useState(true)
  const [inviteLoadError, setInviteLoadError] = useState<string | null>(null)
  const [inviteCreateError, setInviteCreateError] = useState<string | null>(null)
  const [inviteCreating, setInviteCreating] = useState(false)
  // W-18：支付宝在线支付（page 或 wap 任一可用即展示；具体通道由 gate 按设备自动选，不给用户选项）
  const onlineConfig = useMeta((state) => state.config)
  const minMicro = Number(onlineConfig?.alipay_page_min_micro ?? 0)
  const maxMicro = Number(onlineConfig?.alipay_page_max_micro ?? 0)
  const alipayOnline = alipayOnlineEnabled(onlineConfig) && Number.isSafeInteger(minMicro) &&
    Number.isSafeInteger(maxMicro) && minMicro > 0 && maxMicro >= minMicro
  // W-19：QQ 登录/绑定入口（config.qq 驱动；未配置隐藏）
  const qqAvailable = qqEnabled(onlineConfig)
  const validAmount = (amount: number) => alipayOnline && Number.isSafeInteger(amount) &&
    amount >= minMicro && amount <= maxMicro && amount % 10_000 === 0
  const presets = (Array.isArray(onlineConfig?.presets_micro) ? onlineConfig.presets_micro : [])
    .filter((amount): amount is number => typeof amount === 'number' && validAmount(amount))
  const backupUrl = typeof onlineConfig?.alipay_backup_url === 'string' &&
    /^https:\/\/qr\.alipay\.com\//.test(onlineConfig.alipay_backup_url) ? onlineConfig.alipay_backup_url : ''
  const [backupQr, setBackupQr] = useState<{ url: string; data: string } | null>(null)
  const [selectedMicro, setSelectedMicro] = useState(0)
  const [customYuan, setCustomYuan] = useState('')
  const chosenMicro = presets.includes(selectedMicro) ? selectedMicro : presets[0] ?? minMicro
  const customText = customYuan.trim()
  const effectiveMicro = customText
    ? /^\d+(?:\.\d{1,2})?$/.test(customText) ? Math.round(Number(customText) * 1_000_000) : NaN
    : chosenMicro
  const amountValid = validAmount(effectiveMicro)
  const range = { min: minMicro / 1_000_000, max: maxMicro / 1_000_000 }
  const [paying, setPaying] = useState(false)
  const [payError, setPayError] = useState<string | null>(null)
  const [pendingPay, setPendingPay] = useState<AlipayPending | null>(() => getAlipayPending())
  useEffect(() => {
    if (!backupUrl) return
    let canceled = false
    void import('qrcode').then((qr) => qr.toDataURL(backupUrl, { width: 352, margin: 4 }))
      .then((data) => { if (!canceled) setBackupQr({ url: backupUrl, data }) })
      .catch(() => {})
    return () => { canceled = true }
  }, [backupUrl])
  const [avatarPreview, setAvatarPreview] = useState<File | null>(null)
  const avatarInputRef = useRef<HTMLInputElement>(null)
  const [nickname, setNickname] = useState<string | null>(null)
  const [avatarUrl, setAvatarUrl] = useState<string | null>(null)
  // 令 #121：绑定/更换邮箱对话框（不刷新页面、不改会话）
  const [emailDialogOpen, setEmailDialogOpen] = useState(false)
  const [bindEmailValue, setBindEmailValue] = useState('')
  const [bindCode, setBindCode] = useState('')
  const [bindSending, setBindSending] = useState(false)
  const [bindBusy, setBindBusy] = useState(false)
  const [bindError, setBindError] = useState<string | null>(null)
  const [bindCooldown, setBindCooldown] = useState(0)
  const loadingHistory = useRef(false)
  const autoOpened = useRef(false)

  const inviteErrorText = (error: unknown, fallback: string): string => {
    const message = error instanceof Error ? error.message : ''
    return message && !message.startsWith('HTTP') && message !== 'INVITE_URL_MISSING'
      ? message
      : fallback
  }

  const loadInvite = async () => {
    setInviteLoading(true)
    setInviteLoadError(null)
    try {
      setInvite(await getInvite())
    } catch (error) {
      setInviteLoadError(inviteErrorText(error, t('inviteLoadFailed')))
    } finally {
      setInviteLoading(false)
    }
  }

  useEffect(() => {
    void loadInvite()
    // 只在账户页挂载/刷新时拉取；失败可手动重试，不阻塞其余数据
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [])

  const generateInvite = async () => {
    if (inviteCreating) {
      return
    }
    setInviteCreating(true)
    setInviteCreateError(null)
    try {
      setInvite(await createInvite())
    } catch (error) {
      setInviteCreateError(inviteErrorText(error, t('inviteCreateFailed')))
    } finally {
      setInviteCreating(false)
    }
  }

  const signupCredit = inviteCreditText(invite?.signupBonusDisplay)
  const inviterCredit = inviteCreditText(invite?.inviterRewardDisplay)
  const inviteShareMessage = signupCredit
    ? `${t('inviteShareShort')}\n${t('inviteShareBonus', { signup: signupCredit })}`
    : t('inviteShareShort')

  const copyInviteLink = async () => {
    if (!invite) {
      return
    }
    // #267：复制=话术+链接整段进剪贴板；https+clipboard 受限环境降级仅链接（保底可达）
    const full = `${inviteShareMessage}\n${invite.url}`
    if (await copyText(full)) {
      showToast({ key: 'copied' })
    } else if (await copyText(invite.url)) {
      showToast({ key: 'copied' })
    } else {
      showToast({ key: 'inviteCopyFailed', type: 'error' })
    }
  }

  const shareInvite = async () => {
    if (!invite) {
      return
    }
    try {
      if (typeof navigator.share === 'function') {
        await navigator.share({ title: t('inviteShareTitle'), text: inviteShareMessage, url: invite.url })
        return
      }
    } catch (error) {
      if (error instanceof DOMException && error.name === 'AbortError') {
        return
      }
    }
    if (await copyText(`${inviteShareMessage}\n${invite.url}`)) {
      showToast({ key: 'copied' })
    } else {
      showToast({ key: 'inviteCopyFailed', type: 'error' })
    }
  }

  // 令 #121：绑定/更换邮箱。错误只映射已知 code，未知保留兜底文案。
  const emailErrorText = (error: unknown): string => {
    if (error instanceof FamilyApiError) {
      if (error.code === 'EMAIL_TAKEN') {
        return t('accountEmailTaken')
      }
      if (error.code === 'BAD_EMAIL') {
        return t('accountEmailInvalid')
      }
      if (error.code === 'RATE_LIMITED') {
        return t('accountCodeRateLimited')
      }
      if (error.code === 'EMAIL_CODE_INVALID') {
        if (error.message.includes('过期')) {
          return t('accountCodeExpired')
        }
        if (error.message.includes('锁定')) {
          return t('accountCodeLocked')
        }
        if (error.message.includes('先获取')) {
          return t('accountCodeRequired')
        }
        return t('accountCodeInvalid')
      }
    }
    return t('accountBindFailed')
  }

  const openEmailDialog = () => {
    setBindEmailValue(email ?? '')
    setBindCode('')
    setBindError(null)
    setBindCooldown(0)
    setEmailDialogOpen(true)
  }

  const sendEmailCode = async () => {
    if (bindSending || bindCooldown > 0) {
      return
    }
    const target = bindEmailValue.trim()
    if (!EMAIL_RE.test(target)) {
      setBindError(t('accountEmailInvalid'))
      return
    }
    setBindSending(true)
    setBindError(null)
    try {
      const result = await sendBindEmailCode(target)
      setBindCooldown(result.cooldown && result.cooldown > 0 ? result.cooldown : 60)
      showToast({ key: 'accountCodeSent' })
    } catch (error) {
      setBindError(emailErrorText(error))
    } finally {
      setBindSending(false)
    }
  }

  const confirmBindEmail = async () => {
    if (bindBusy) {
      return
    }
    const target = bindEmailValue.trim()
    const codeValue = bindCode.trim()
    if (!EMAIL_RE.test(target)) {
      setBindError(t('accountEmailInvalid'))
      return
    }
    if (!codeValue) {
      setBindError(t('accountCodeRequired'))
      return
    }
    setBindBusy(true)
    setBindError(null)
    try {
      await bindEmail(target, codeValue)
      setEmailDialogOpen(false)
      showToast({ key: 'accountEmailBound' })
    } catch (error) {
      setBindError(emailErrorText(error))
    } finally {
      setBindBusy(false)
    }
  }

  // 用户页打开时标记壳状态（UPDATE-UX §5：documentElement.dataset.shellPage="account"）
  useEffect(() => {
    document.documentElement.dataset.shellPage = 'account'
    return () => {
      delete document.documentElement.dataset.shellPage
    }
  }, [])

  // 进入用户页自动弹更新对话框（每次进入都弹，除非被抑制）；有原生壳弹窗则委托
  useEffect(() => {
    if (autoOpened.current) {
      return
    }
    autoOpened.current = true
    startUpdatePolling()
    const state = useUpdateCheck.getState()
    setVersionName(state.versionName)
    setHasUpdate(state.available)
    if (state.versionName && updateNoticed(state)) {
      if (!shellOpenUpdateDialog()) {
        setUpdateDialogOpen(true)
      }
    }
  }, [])

  // 发码倒计时：只在对话框打开期间递减，关闭/成功不阻塞后续
  useEffect(() => {
    if (bindCooldown <= 0) {
      return
    }
    const timer = window.setTimeout(() => setBindCooldown((value) => Math.max(0, value - 1)), 1000)
    return () => window.clearTimeout(timer)
  }, [bindCooldown])

  // 轮询结果回来时同步版本行与红点状态
  useEffect(
    () =>
      useUpdateCheck.subscribe((state) => {
        setVersionName(state.versionName)
        setHasUpdate(state.available)
      }),
    []
  )

  const loadHistory = () => {
    if (loadingHistory.current) {
      return
    }
    loadingHistory.current = true
    redeemHistory()
      .then((list) => {
        setRecords(list)
        setHistoryFailed(false)
      })
      .catch(() => {
        // 401 已整页跳登录；其余失败不打断页面，描述行给出失败文案
        setRecords([])
        setHistoryFailed(true)
      })
      .finally(() => {
        loadingHistory.current = false
      })
  }

  useEffect(() => {
    void refreshBalance()
    loadHistory()
    // 昵称/头像：账户 store 与本地缓存回退
    const account = useFamilyAccount.getState()
    setNickname(account.nickname)
    setAvatarUrl(account.avatarUrl)
    const unsub = useFamilyAccount.subscribe((state) => {
      setNickname(state.nickname)
      setAvatarUrl(state.avatarUrl)
    })
    return unsub
  }, [])

  const submit = async () => {
    const trimmed = code.trim()
    if (!trimmed || redeeming) {
      return
    }
    setRedeeming(true)
    setRedeemError(null)
    try {
      const { amountDisplay, balanceDisplay } = await redeemCode(trimmed)
      setCode('')
      showToast({
        key: 'accountRedeemSuccess',
        params: {
          amount: moneyText(amountDisplay),
          balance: moneyText(balanceDisplay),
        },
      })
      loadHistory()
    } catch (error) {
      const key = redeemErrorKey(error)
      setRedeemError(
        key ? t(key) : error instanceof Error && error.message ? error.message : t('accountRedeemFailed')
      )
    } finally {
      setRedeeming(false)
    }
  }

  // 令 #124：账户页隐私入口直接打开 gate 的完整 v2.2 法务页（含 Dypns/手机号/邮箱/AI 标识），
  // 不再展示服务端 notices 里可能滞后的账户页摘要。
  const openPrivacyPolicy = () => {
    window.open('/privacy', '_blank', 'noopener')
  }

  const signOut = async () => {
    if (loggingOut) {
      return
    }
    setLoggingOut(true)
    try {
      await logout()
    } catch {
      setLoggingOut(false)
      showToast({ key: 'accountLogoutFailed', type: 'error' })
    }
  }

  const confirmDeleteData = async () => {
    if (deleteDataBusy) {
      return
    }
    setDeleteDataBusy(true)
    try {
      await deleteMyData()
      setDeleteDataOpened(false)
      // W-14（令 #052）：本地已清空+同步已停用——整页刷新清内存态（服务器侧也已删除，刷新后为空）
      window.location.assign('/')
    } catch {
      showToast({ key: 'accountDeleteDataFailed', type: 'error' })
    } finally {
      setDeleteDataBusy(false)
    }
  }

  const loadDeleteAccountQuote = async () => {
    const seq = ++deleteAccountQuoteSeq.current
    setDeleteAccountQuoteLoading(true)
    setDeleteAccountQuoteError(null)
    try {
      const quote = await getAccountDeleteQuote()
      if (seq === deleteAccountQuoteSeq.current) {
        setDeleteAccountQuote(quote)
      }
    } catch (error) {
      if (seq === deleteAccountQuoteSeq.current) {
        const message = error instanceof Error && error.message ? error.message : ''
        setDeleteAccountQuoteError(
          message && !message.startsWith('HTTP') && message !== 'mock'
            ? message
            : t('accountDeleteAccountQuoteFailed')
        )
      }
    } finally {
      if (seq === deleteAccountQuoteSeq.current) {
        setDeleteAccountQuoteLoading(false)
      }
    }
  }

  const openDeleteAccount = () => {
    setDeleteAccountError(null)
    setDeleteAccountQuote(null)
    setDeleteAccountOpened(true)
    void loadDeleteAccountQuote()
  }

  const closeDeleteAccount = () => {
    if (deleteAccountBusy) {
      return
    }
    deleteAccountQuoteSeq.current += 1
    setDeleteAccountOpened(false)
  }

  const confirmDeleteAccount = async () => {
    if (deleteAccountBusy || deleteAccountQuoteLoading || !deleteAccountQuote?.ok) {
      return
    }
    setDeleteAccountBusy(true)
    setDeleteAccountError(null)
    try {
      await deleteMyAccount()
      setDeleteAccountOpened(false)
      // 删号成功：后端清除会话，整页回登录页
      window.location.assign('/login')
    } catch (error) {
      const message = error instanceof Error && error.message ? error.message : ''
      setDeleteAccountError(
        message && !message.startsWith('HTTP') && message !== 'mock'
          ? message
          : t('accountDeleteAccountFailed')
      )
      void loadDeleteAccountQuote()
    } finally {
      setDeleteAccountBusy(false)
    }
  }

  // W-18：进入账户页时若存在未完成订单，先查一次状态（返回站点后的轮询由 App 全局 watcher 负责）
  useEffect(() => {
    if (!pendingPay) {
      return
    }
    let alive = true
    void checkAlipayPending().then(async (status) => {
      if (!alive) {
        return
      }
      if (status === 'paid') {
        clearAlipayPending()
        setPendingPay(null)
        await refreshBalance()
        showToast({ key: 'accountAlipayPaid' })
      } else if (status === 'failed') {
        clearAlipayPending()
        setPendingPay(null)
        setPayError(t('accountAlipayFailed'))
      }
    })
    return () => {
      alive = false
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [])

  const payOnline = async () => {
    if (paying) {
      return
    }
    if (!amountValid) {
      setPayError(t('accountAlipayAmountInvalid', range))
      return
    }
    setPaying(true)
    setPayError(null)
    try {
      const order = await createAlipayPageOrder(effectiveMicro)
      setAlipayPending(order.pending)
      setPendingPay(order.pending)
      launchAlipayCheckout(order)
    } catch (error) {
      setPayError(
        error instanceof Error && error.message && !error.message.startsWith('HTTP')
          ? error.message
          : t('accountAlipayCreateFailed')
      )
    } finally {
      setPaying(false)
    }
  }

  const refreshPending = async () => {
    const status = await checkAlipayPending()
    if (status === 'paid') {
      clearAlipayPending()
      setPendingPay(null)
      await refreshBalance()
      showToast({ key: 'accountAlipayPaid' })
    } else if (status === 'failed') {
      clearAlipayPending()
      setPendingPay(null)
      setPayError(t('accountAlipayFailed'))
    } else {
      showToast({ key: 'accountAlipayStillPending' })
    }
  }

  const scrollToRecharge = () => {
    const section = document.getElementById('recharge-section')
    if (!section) {
      return
    }
    section.scrollIntoView({ behavior: 'smooth', block: 'start' })
    setHighlightRecharge(true)
    window.setTimeout(() => setHighlightRecharge(false), 1400)
  }

  const copyPayRef = async () => {
    if (!payRef) {
      return
    }
    const ok = await copyText(payRef)
    if (ok) {
      setPayRefCopied(true)
      showToast({ key: 'accountPayRefCopiedToast' })
      window.setTimeout(() => setPayRefCopied(false), 2000)
    }
  }

  const claimTransfer = async () => {
    const tradeNo = claimTradeNo.trim()
    if (!/^\d{16,40}$/.test(tradeNo)) {
      setClaimOk(false)
      setClaimMsg('请填写支付宝账单里的“订单号”（16-40 位数字）')
      return
    }
    setClaimBusy(true)
    setClaimMsg(null)
    try {
      const result = await claimAlipayTrade(tradeNo)
      const amount = typeof result.amount_display === 'string' ? result.amount_display : ''
      setClaimOk(true)
      setClaimMsg(amount ? `已到账 ${moneyText(amount)}` : '已到账')
      setClaimTradeNo('')
      await refreshBalance()
    } catch (error) {
      setClaimOk(false)
      setClaimMsg(error instanceof Error && error.message ? error.message : '入账失败，请稍后重试')
    } finally {
      setClaimBusy(false)
    }
  }

  // 主值恒显服务端数值（含 0）；余额不足只做次级提示
  const balanceText = balance
    ? moneyText(balance.balanceDisplay ?? formatMicro(balance.balanceMicro))
    : '…'
  const tempVisible =
    !!balance &&
    balance.tempFlashTokens > 0 &&
    balance.tempExpiresAt !== null && balance.tempExpiresAt > Date.now()
  const tempBalanceText = (balance?.tempFlashTokens ?? 0).toLocaleString()

  return (
    <>
      <SettingCell
        label={t('accountPhone')}
        status={null}
        description={phone?.trim() ? maskPhone(phone) : t('accountPhoneUnbound')}
        action={null}
      />
      <SettingCell
        label={t('accountEmail')}
        status={null}
        description={email?.trim() ? email : t('accountEmailUnbound')}
        action={
          <Button
            variant="outlined"
            size="m"
            className={styles.cellButton}
            onClick={openEmailDialog}
          >
            {email ? t('accountChangeEmail') : t('accountBindEmail')}
          </Button>
        }
      />
      <SettingCell
        label={t('accountNickname')}
        status={null}
        description={nickname ?? t('accountNicknameUnset')}
        action={
          <Button
            variant="outlined"
            size="m"
            className={styles.cellButton}
            onClick={() => {
              const value = prompt(t('accountNicknamePrompt'), nickname ?? '')
              if (value === null) {
                return
              }
              void saveNickname(value).then((result) => {
                if (result.ok) {
                  showToast({ key: 'accountNicknameSaved' })
                } else if (result.message) {
                  showToast(result.message)
                } else {
                  showToast({ key: 'accountNicknameFailed', type: 'error' })
                }
              })
            }}
          >
            {t('accountEdit')}
          </Button>
        }
      />
      <SettingCell
        label={t('accountUid')}
        status={null}
        description={uidNo || '—'}
        action={null}
      />
      <SettingCell
        label={t('accountAvatar')}
        status={null}
        description={t('accountAvatarHint')}
        action={
          <>
            {avatarUrl ? (
              <img src={avatarUrl} alt="" className={styles.avatarPreviewRound} />
            ) : null}
            <Button
              variant="outlined"
              size="m"
              className={styles.cellButton}
              onClick={() => avatarInputRef.current?.click()}
            >
              {t('accountChangeAvatar')}
            </Button>
            <input
              id="avatar-file"
              name="avatar-file"
              ref={avatarInputRef}
              type="file"
              accept="image/png,image/jpeg,image/webp"
              hidden
              onChange={(event) => {
                const picked = event.target.files?.[0]
                event.target.value = ''
                if (!picked) {
                  return
                }
                if (picked.size > 5 * 1024 * 1024) {
                  showToast({ key: 'accountAvatarTooLarge', type: 'error' })
                  return
                }
                void cropSquare(picked)
                  .then((square) => {
                    setAvatarPreview(new File([square], 'avatar.jpg', { type: 'image/jpeg' }))
                  })
                  .catch(() => showToast({ key: 'accountAvatarReadFailed', type: 'error' }))
              }}
            />
          </>
        }
      />
      <MembershipEntry onOpen={onOpenMembership} />
      {/* 令 #084：层级=余额主（22px/650）→ 今日次（14px）→ 累计辅助（12-13px 次要色） */}
      <div className={styles.balanceBlock}>
        <div className={styles.balanceHead}>
          <span className={styles.balanceLabel}>{t('accountBalance')}</span>
          <span className={styles.balanceValue}>{balance ? balanceText : '…'}</span>
          <Button
            variant="outlined"
            size="m"
            className={styles.cellButton}
            onClick={scrollToRecharge}
          >
            {t('accountRechargeAction')}
          </Button>
        </div>
        {tempVisible ? (
          <div className={styles.balanceTemp}>
            <span>{t('accountTempBalance', { amount: tempBalanceText })}</span>
            <span className={styles.balanceTempNote}>{t('accountTempBalanceNote')}</span>
          </div>
        ) : null}
        {balance ? (
          <div className={styles.balanceStats}>
            <div className={styles.balanceToday}>
              <span>{t('accountTodayUsage', { tokens: balance.tokensTodayDisplay ?? '—' })}</span>
              <span>￥{formatMicro(balance.todayCostMicro)}</span>
            </div>
            {balance.tokensTotalDisplay ? (
              <div className={styles.balanceTotal}>
                {t('accountTotalUsage', { tokens: balance.tokensTotalDisplay })} · {t('accountTotalCost')} ￥{formatMicro(balance.totalCostMicro)}
              </div>
            ) : null}
          </div>
        ) : null}
        {balance && balance.balanceMicro <= 0 && !tempVisible ? (
          <button type="button" className={styles.balanceNotice} onClick={scrollToRecharge}>
            {t('accountBalanceEmpty')}
          </button>
        ) : null}
      </div>
      {/* 令 #080：充值双通道移到余额之后、兑换码之前（首屏可见），余额行“充值”可定位高亮 */}
      <div
        id="recharge-section"
        className={highlightRecharge ? `${styles.rechargeSection} ${styles.rechargeHighlight}` : styles.rechargeSection}
      >
      {/* W-18（令 #070）：在线支付可用时优先展示；未配置时本块不渲染，保留下方收款码 */}
      {alipayOnline ? (
        <>
          <SettingCell
            label={t('accountAlipayOnline')}
            status={null}
            description={t('accountAlipayOnlineHint')}
            action={null}
          />
          <div className={styles.topUpBlock}>
            <div className={styles.amountGrid}>
              {presets.map((value) => (
                <button
                  key={value}
                  type="button"
                  className={`${styles.amountChip} ${!customYuan.trim() && chosenMicro === value ? styles.amountChipActive : ''}`}
                  onClick={() => {
                    setSelectedMicro(value)
                    setCustomYuan('')
                    setPayError(null)
                  }}
                >
                  ￥{value / 1_000_000}
                </button>
              ))}
            </div>
            <div className={styles.amountCustomRow}>
              <span>￥</span>
              <input
                className={styles.amountInput}
                type="text"
                inputMode="decimal"
                maxLength={10}
                placeholder={t('accountAlipayCustomAmount')}
                value={customYuan}
                onChange={(event) => {
                  setCustomYuan(event.target.value)
                  setPayError(null)
                }}
              />
            </div>
            <div className={customText && !amountValid ? styles.amountHintError : styles.amountHint}>
              {t('accountAlipayMaxHint', range)}
            </div>
            <div className={styles.payRefRow}>
              <span>{t('accountAlipayPayable')}</span>
              <strong>￥{amountValid ? effectiveMicro / 1_000_000 : '—'}</strong>
            </div>
            <Button
              variant="primary"
              size="m"
              className={styles.payButton}
              disabled={paying || !amountValid}
              onClick={() => void payOnline()}
            >
              {paying ? t('accountAlipayPaying') : pendingPay ? t('accountAlipayRetry') : t('accountAlipayPayNow')}
            </Button>
            {payError ? <div className={styles.error}>{payError}</div> : null}
            {pendingPay ? (
              <div className={styles.topUpNotice}>
                {pendingPay.amountMicro > 0
                  ? t('accountAlipayWaiting', {
                      amount: (pendingPay.amountMicro / 1_000_000).toFixed(2),
                    })
                  : t('accountAlipayWaitingGeneric')}
                <button type="button" className={styles.confirm} onClick={() => void refreshPending()}>
                  {t('accountAlipayCheck')}
                </button>
              </div>
            ) : null}
          </div>
        </>
      ) : (
        <SettingCell
          label={t('accountAlipayOnline')}
          status={null}
          description={t('accountAlipayNotReady')}
          action={null}
        />
      )}
      {/* 令 #091：备用支付（默认收起，在线支付 true/false 两态都保留） */}
      <div className={styles.backupRow}>
        <div className={styles.backupInfo}>
          <div className={styles.backupTitle}>{t('backupPay')}</div>
          <div className={styles.backupHint}>{t('backupPayHint')}</div>
        </div>
        <button
          type="button"
          className={styles.backupToggle}
          aria-expanded={backupOpen}
          onClick={() => setBackupOpen((open) => !open)}
        >
          {backupUrl ? t('backupScanPay') : t('backupClaimOnly')}
        </button>
      </div>
      {backupOpen ? (
        <div className={styles.backupPanel}>
          {backupUrl && (
            <>
              <div className={styles.backupPayLine}>
                <a
                  className={styles.backupPayLink}
                  href={backupUrl}
                  target="_blank"
                  rel="noopener noreferrer"
                >
                  {t('accountAlipayPayOpen')}
                </a>
                {t('backupPayLineRest')}
              </div>
              {backupQr && backupQr.url === backupUrl && (
                <img src={backupQr.data} alt={t('accountAlipayQrAlt')} className={styles.backupQr} />
              )}
              <div className={styles.payModalRefRow}>
                <div className={styles.payModalRefLabel}>{t('accountPayRef')}</div>
                <div className={styles.payModalRefValueWrap}>
                  <strong className={styles.payModalRefValue}>
                    {payRef || t('accountPayRefLoadFailed')}
                  </strong>
                  <Button
                    variant="outlined"
                    size="m"
                    disabled={!payRef}
                    onClick={() => void copyPayRef()}
                  >
                    {payRefCopied ? t('accountPayRefCopyDone') : t('accountPayRefCopy')}
                  </Button>
                </div>
              </div>
              <div className={styles.backupWarn}>{t('accountPayRefWarn')}</div>
            </>
          )}
          <div className={styles.claimBox}>
            <div className={styles.claimLabel}>{t('claimAlreadyTransferred')}</div>
            <div className={styles.claimRow}>
              <input
                className={styles.claimInput}
                inputMode="numeric"
                maxLength={40}
                placeholder={t('claimOrderPlaceholder')}
                value={claimTradeNo}
                onChange={(event) => {
                  setClaimTradeNo(event.target.value.replace(/\s+/g, ''))
                  setClaimMsg(null)
                }}
              />
              <Button variant="outlined" size="m" disabled={claimBusy} onClick={() => void claimTransfer()}>
                {claimBusy ? '查询中…' : '查询入账'}
              </Button>
            </div>
            <div className={styles.claimHints}>
              <div>{t('claimOrderFieldHint')}</div>
            </div>
            {claimMsg ? (
              <div className={claimOk ? styles.confirm : styles.error}>
                {claimMsg}
              </div>
            ) : null}
          </div>
          <div className={styles.backupHint}>{t('backupContactAdmin')}</div>
          <div className={styles.backupHint}>{t('accountTopUpNotice')}</div>
        </div>
      ) : null}
      </div>
      {/* 邀请好友（平台模式）：#267 话术不展示，复制/分享时才进剪贴板 */}
      <SettingCell
        className={styles.inviteCell}
        label={t('inviteFriends')}
        status={null}
        action={null}
      />
      {inviteLoading ? (
        <div className={styles.topUpNotice}>{t('inviteLoading')}</div>
      ) : invite ? (
        <div className={styles.inviteBlock}>
          <div className={styles.inviteLinkRow}>
            <input
              className={styles.inviteInput}
              value={invite.url}
              readOnly
              aria-label={t('inviteLink')}
              onFocus={(event) => event.currentTarget.select()}
            />
            <Button variant="outlined" size="m" onClick={() => void copyInviteLink()}>
              {t('inviteCopyLink')}
            </Button>
          </div>
          <div className={styles.inviteActions}>
            <Button variant="outlined" size="m" onClick={() => void shareInvite()}>
              {t('share')}
            </Button>
          </div>
          <div className={styles.inviteStats}>
            <span>
              {t('inviteCounts', {
                valid: invite.validCount,
                pending: invite.pendingCount,
                max: invite.maxInvites ?? '—',
              })}
            </span>
            {invite.rewardDisplay ? (
              <span>{t('inviteReward', { reward: moneyText(invite.rewardDisplay) })}</span>
            ) : null}
          </div>
          <details className={styles.inviteRules}>
            <summary className={styles.inviteRulesSummary}>{t('inviteRulesTitle')}</summary>
            <ol className={styles.inviteRulesList}>
              <li>
                {signupCredit ? t('inviteRuleSignup', { signup: signupCredit }) : null}
                {inviterCredit
                  ? t('inviteRuleInviter', { reward: inviterCredit })
                  : t('inviteRuleAmountsFallback')}
              </li>
              <li>{t('inviteRule2')}</li>
              {invite.maxInvites != null ? <li>{t('inviteRule3', { n: invite.maxInvites })}</li> : null}
              <li>{t('inviteRule4')}</li>
              <li>{t('inviteRule5')}</li>
              <li>{t('inviteRule6')}</li>
            </ol>
          </details>
        </div>
      ) : inviteLoadError ? (
        <div className={styles.inviteBlock}>
          <div className={styles.inviteError}>{inviteLoadError}</div>
          <Button variant="outlined" size="m" onClick={() => void loadInvite()}>
            {t('retry')}
          </Button>
        </div>
      ) : (
        <div className={styles.inviteBlock}>
          {inviteCreateError ? <div className={styles.inviteError}>{inviteCreateError}</div> : null}
          <Button
            variant="primary"
            size="m"
            disabled={inviteCreating}
            onClick={() => void generateInvite()}
          >
            {inviteCreating
              ? t('inviteGenerating')
              : inviteCreateError
                ? t('retry')
                : t('inviteGenerate')}
          </Button>
        </div>
      )}
      {/* 兑换码（令 #081/#082：保持独立，位于充值块之后） */}
      <div className={styles.cell}>
        <div className={styles.apiKey}>
          <div className={styles.label}>{t('accountRedeem')}</div>
          <div className={styles.apiKeyInput}>
            <input
              id="redeem-code"
              name="redeem-code"
              type="text"
              placeholder={t('accountRedeemPlaceholder')}
              autoComplete="off"
              spellCheck={false}
              value={code}
              onChange={(event) => setCode(event.target.value)}
              onKeyDown={(event) => {
                if (event.key === 'Enter' && !event.nativeEvent.isComposing) {
                  void submit()
                }
              }}
            />
            <button
              type="button"
              className={styles.confirm}
              disabled={redeeming}
              onMouseDown={(event) => event.preventDefault()}
              onClick={() => void submit()}
            >
              {redeeming ? t('accountRedeeming') : t('accountRedeemButton')}
            </button>
          </div>
          {redeemError ? <div className={styles.error}>{redeemError}</div> : null}
        </div>
      </div>
      <SettingCell label={t('accountRedeemHistory')} status={null} description={undefined} action={null} />
      {records === null ? (
        <div className={styles.topUpNotice}>…</div>
      ) : historyFailed ? (
        <div className={styles.topUpNotice}>{t('accountRedeemHistoryFailed')}</div>
      ) : records.length === 0 ? (
        <div className={styles.topUpNotice}>{t('accountRedeemHistoryEmpty')}</div>
      ) : (
        <div className={styles.priceRows}>
          {records.slice(0, 5).map((record, index) => (
            <div key={`${record.createdAt ?? ''}-${index}`} className={styles.priceRow}>
              <span>
                {record.kind === 'daily_grant'
                  ? `${t('ledgerDailyGrant')}${record.grantTokens ? ` · +${record.grantTokens.toLocaleString()} Flash Token` : ''}`
                  : `+${moneyText(record.amountDisplay, '')}${record.note ? ` · ${record.note}` : ''}`}
              </span>
              <span>{record.createdAt ? record.createdAt.slice(0, 10) : ''}</span>
            </div>
          ))}
        </div>
      )}
      {/* #203：用量统计=默认折叠门类；点击不内联展开，而是把整个设置窗放大为统计页 */}
      <details className={styles.statsGroup}>
        <summary
          className={styles.statsSummary}
          onClick={(event) => {
            event.preventDefault()
            openUsageStats()
          }}
        >
          <span>{t('usageStats')}</span>
          <span className={styles.statsState}>{t('usageStatsView')}</span>
        </summary>
      </details>
      {avatarPreview ? (
        <Modal
          title={t('accountAvatarPreviewTitle')}
          className={styles.importConfirm}
          onClose={() => setAvatarPreview(null)}
          footer={
            <div className={styles.deleteActions}>
              <Button variant="outlined" size="m" onClick={() => setAvatarPreview(null)}>
                {t('accountCancel')}
              </Button>
              <Button
                variant="primary"
                size="m"
                onClick={() => {
                  if (avatarSaving) {
                    return
                  }
                  setAvatarSaving(true)
                  void saveAvatar(avatarPreview)
                    .then(() => {
                      setAvatarPreview(null)
                      showToast({ key: 'accountAvatarSaved' })
                    })
                    .catch(() => showToast({ key: 'accountAvatarSaveFailed', type: 'error' }))
                    .finally(() => setAvatarSaving(false))
                }}
              >
                {avatarSaving ? t('accountWorking') : t('accountAvatarSave')}
              </Button>
            </div>
          }
        >
          <img
            src={URL.createObjectURL(avatarPreview)}
            alt={t('accountAvatar')}
            className={styles.avatarPreviewRound}
          />
        </Modal>
      ) : null}
      <SettingCell
        label={t('accountPrivacyNotice')}
        status={null}
        description={t('accountPrivacyNoticeHint')}
        action={
          <Button
            variant="outlined"
            size="m"
            className={styles.cellButton}
            onClick={openPrivacyPolicy}
          >
            {t('accountView')}
          </Button>
        }
      />
      <SettingCell
        label={t('accountDeleteData')}
        status={null}
        description={t('accountDeleteDataHint')}
        action={
          <Button
            variant="dangerOutlined"
            size="m"
            className={styles.cellButton}
            onClick={() => setDeleteDataOpened(true)}
          >
            {t('accountDeleteData')}
          </Button>
        }
      />
      <SettingCell
        label={t('accountDeleteAccount')}
        status={null}
        description={t('accountDeleteAccountHint')}
        action={
          <Button
            variant="dangerOutlined"
            size="m"
            className={styles.cellButton}
            onClick={openDeleteAccount}
          >
            {t('accountDeleteAccount')}
          </Button>
        }
      />
      <SettingCell
        label={t('accountVersion')}
        status={null}
        description={versionName ? (hasUpdate ? t('updateAvailableShort', { version: versionName }) : `v${versionName}`) : t('updateUpToDate')}
        action={
          hasUpdate ? (
            <Button
              variant="outlined"
              size="m"
              className={styles.cellButton}
              onClick={() => {
                if (!shellOpenUpdateDialog()) {
                  setSkipNever(true)
                  setUpdateDialogOpen(true)
                }
              }}
            >
              {t('updateInstallNow')}
            </Button>
          ) : null
        }
      />
      <SettingCell
        label={t('accountServiceStatus')}
        status={null}
        action={
          <Button
            variant="outlined"
            size="m"
            className={styles.cellButton}
            onClick={() => setStatusOpen(true)}
          >
            {t('accountServiceStatusOpen')}
          </Button>
        }
      />
      {qqAvailable ? (
        <SettingCell
          label={t('accountQqBind')}
          status={null}
          action={
            <Button
              variant="outlined"
              size="m"
              className={styles.cellButton}
              onClick={() => startQqBinding()}
            >
              {t('accountQqBindAction')}
            </Button>
          }
        />
      ) : null}
      <SettingCell
        label={t('accountLogout')}
        status={null}
        description={email ?? ''}
        action={
          <Button
            variant="dangerOutlined"
            size="m"
            className={styles.cellButton}
            disabled={loggingOut}
            onClick={() => void signOut()}
          >
            {t('accountLogout')}
          </Button>
        }
      />
      <ReportAbuseLine />
      {emailDialogOpen ? (
        <Modal
          title={email ? t('accountChangeEmail') : t('accountBindEmail')}
          className={styles.importConfirm}
          onClose={() => {
            if (!bindBusy) {
              setEmailDialogOpen(false)
            }
          }}
          footer={
            <div className={styles.deleteActions} aria-busy={bindBusy}>
              <Button variant="outlined" disabled={bindBusy} onClick={() => setEmailDialogOpen(false)}>
                {t('accountCancel')}
              </Button>
              <Button
                variant="primary"
                disabled={bindBusy || !bindEmailValue.trim() || !bindCode.trim()}
                onClick={() => void confirmBindEmail()}
              >
                {bindBusy ? t('accountWorking') : t('accountBindConfirm')}
              </Button>
            </div>
          }
        >
          <div className={styles.bindForm}>
            <div className={styles.apiKeyInput}>
              <input
                id="bind-email"
                name="bind-email"
                type="email"
                inputMode="email"
                autoComplete="email"
                spellCheck={false}
                placeholder={t('accountEmailPlaceholder')}
                value={bindEmailValue}
                disabled={bindBusy}
                onChange={(event) => setBindEmailValue(event.target.value)}
              />
              <button
                type="button"
                className={styles.confirm}
                disabled={bindSending || bindBusy || bindCooldown > 0 || !bindEmailValue.trim()}
                onClick={() => void sendEmailCode()}
              >
                {bindSending
                  ? t('accountCodeSending')
                  : bindCooldown > 0
                    ? t('accountCodeCooldown', { seconds: bindCooldown })
                    : t('accountSendCode')}
              </button>
            </div>
            <div className={styles.apiKeyInput}>
              <input
                id="bind-code"
                name="bind-code"
                type="text"
                inputMode="numeric"
                autoComplete="one-time-code"
                maxLength={6}
                placeholder={t('accountCodePlaceholder')}
                value={bindCode}
                disabled={bindBusy}
                onChange={(event) => setBindCode(event.target.value.replace(/\D/g, ''))}
                onKeyDown={(event) => {
                  if (event.key === 'Enter' && !event.nativeEvent.isComposing) {
                    void confirmBindEmail()
                  }
                }}
              />
            </div>
            {bindError ? <div className={styles.error}>{bindError}</div> : null}
          </div>
        </Modal>
      ) : null}
      {deleteDataOpened ? (
        <Modal
          title={t('accountDeleteDataConfirmTitle')}
          className={styles.deleteConfirm}
          onClose={() => {
            if (!deleteDataBusy) {
              setDeleteDataOpened(false)
            }
          }}
          footer={
            <div className={styles.deleteActions} aria-busy={deleteDataBusy}>
              <Button variant="outlined" autoFocus disabled={deleteDataBusy} onClick={() => setDeleteDataOpened(false)}>
                {t('accountCancel')}
              </Button>
              <Button variant="danger" disabled={deleteDataBusy} onClick={() => void confirmDeleteData()}>
                {deleteDataBusy ? t('accountWorking') : t('accountDeleteDataConfirm')}
              </Button>
            </div>
          }
        >
          {t('accountDeleteDataConfirmText')}
        </Modal>
      ) : null}
      {statusOpen ? (
        <Modal
          title={t('accountServiceStatus')}
          onClose={() => setStatusOpen(false)}
          footer={
            <Button variant="outlined" onClick={() => setStatusOpen(false)}>
              {t('accountCancel')}
            </Button>
          }
        >
          <div className={styles.statusSheet}>
            {(
              [
                ['serviceStatusOfficial', 'https://status.deepseek.com'],
                ['serviceStatusMonitor', 'https://www.deepseekstatus.com'],
                ['serviceStatusNews', 'https://api-docs.deepseek.com/news'],
                ['serviceStatusX', 'https://x.com/deepseek_ai'],
              ] as [TranslationKey, string][]
            ).map(([key, url]) => (
              <a
                key={key}
                className={styles.statusLink}
                href={url}
                target="_blank"
                rel="noopener noreferrer"
              >
                <span className={styles.statusLinkLabel}>{t(key)}</span>
                <span className={styles.statusLinkUrl}>{url.replace('https://', '')}</span>
              </a>
            ))}
          </div>
        </Modal>
      ) : null}
      {updateDialogOpen && versionName ? (
        <Modal
          title={t('updateAvailableTitle', { version: versionName })}
          className={styles.updateDialog}
          onClose={() => setUpdateDialogOpen(false)}
          footer={
            <div className={styles.deleteActions}>
              <Button
                variant="outlined"
                onClick={() => {
                  // 取消+勾选「不再提醒」=本版本抑制（红点消失、下次不弹）；未勾选=下次再弹
                  if (skipNever) {
                    skipThisVersion(versionName)
                  }
                  setUpdateDialogOpen(false)
                }}
              >
                {t('updateCancel')}
              </Button>
              <Button variant="primary" onClick={() => applyUpdate()}>
                {t('updateConfirm')}
              </Button>
            </div>
          }
        >
          <div className={styles.importConfirmText}>{t('updateAvailableBody')}</div>
          <label className={styles.updateSkipRow}>
            <input type="checkbox" checked={skipNever} onChange={(event) => setSkipNever(event.target.checked)} />
            <span>{t('updateSkipNever')}</span>
          </label>
        </Modal>
      ) : null}
      {deleteAccountOpened ? (
        <Modal
          title={t('accountDeleteAccountConfirmTitle')}
          className={styles.deleteConfirm}
          onClose={closeDeleteAccount}
          footer={
            <div className={styles.deleteActions} aria-busy={deleteAccountBusy}>
              <Button variant="outlined" autoFocus disabled={deleteAccountBusy} onClick={closeDeleteAccount}>
                {t('accountCancel')}
              </Button>
              <Button
                variant="danger"
                disabled={deleteAccountBusy || deleteAccountQuoteLoading || !deleteAccountQuote?.ok}
                onClick={() => void confirmDeleteAccount()}
              >
                {deleteAccountBusy ? t('accountWorking') : t('accountDeleteAccountConfirm')}
              </Button>
            </div>
          }
        >
          <div className={styles.deleteQuote}>
            <p>{t('accountDeleteAccountConfirmText')}</p>
            {deleteAccountQuoteLoading ? <p>{t('accountDeleteAccountQuoteLoading')}</p> : null}
            {deleteAccountQuoteError ? <div className={styles.error}>{deleteAccountQuoteError}</div> : null}
            {deleteAccountQuote ? (
              <>
                <div className={styles.deleteQuoteRow}>
                  <span>{t('accountDeleteAccountGiftClear')}</span>
                  <strong>{moneyText(deleteAccountQuote.gift_clear_display)}</strong>
                </div>
                {deleteAccountQuote.temp_clear_flash_tokens ? (
                  <div className={styles.deleteQuoteRow}>
                    <span>{t('accountDeleteAccountTempClear')}</span>
                    <strong>{deleteAccountQuote.temp_clear_flash_tokens.toLocaleString()}</strong>
                  </div>
                ) : null}
                <div className={styles.deleteQuoteRow}>
                  <span>{t('accountDeleteAccountRechargeRefund')}</span>
                  <strong>{moneyText(deleteAccountQuote.recharge_refund_display)}</strong>
                </div>
                <div className={styles.deleteQuoteRow}>
                  <span>{t('accountDeleteAccountMembershipRefund')}</span>
                  <strong>{moneyText(deleteAccountQuote.membership_refund_display)}</strong>
                </div>
                <div className={styles.deleteQuoteRow}>
                  <span>{t('accountDeleteAccountMembershipTempDeduct')}</span>
                  <strong>{moneyText(deleteAccountQuote.membership_temp_deduct_display)}</strong>
                </div>
                <div className={styles.deleteQuoteTotal}>
                  <span>{t('accountDeleteAccountTotalRefund')}</span>
                  <strong>{moneyText(deleteAccountQuote.total_refund_display)}</strong>
                </div>
                {deleteAccountQuote.blockers.length ? (
                  <div className={styles.error}>
                    <div>{t('accountDeleteAccountBlocked')}</div>
                    {deleteAccountQuote.blockers.map((code) => (
                      <div key={code}>{DELETE_BLOCKER_KEYS[code] ? t(DELETE_BLOCKER_KEYS[code]) : code}</div>
                    ))}
                  </div>
                ) : null}
              </>
            ) : null}
            {deleteAccountError ? <div className={styles.error}>{deleteAccountError}</div> : null}
          </div>
        </Modal>
      ) : null}
    </>
  )
}
