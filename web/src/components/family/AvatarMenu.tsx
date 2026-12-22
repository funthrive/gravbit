// Gravbit 侧栏底部用户区（family 构建独占）：头像+用户名触发 → 官方对齐弹出菜单（菜单卡+App 下载二维码卡并排）。
// 动画对齐官方：常驻 DOM + class 过渡（fade + scale + translateY，进出场均平滑，不硬切）。
// 菜单：下载手机 App（官方探测页 /dl/gravbit）/ 设置（打开设置弹窗）/ 帮助与反馈（法务+邮箱小弹层）/ 退出登录（平台 POST /logout；未登录回退清本地 Key）。
import { asset } from '../../services/asset.js'
import { useEffect, useRef, useState } from 'react'
import { useTheme } from '../../app/theme.js'
import { useTranslate } from '../../i18n/index.js'
import { Button } from '../base/Button.js'
import { ByokExitConfirm } from './ByokExitConfirm.js'
import { Modal } from '../base/Modal.js'
import { showToast } from '../base/toastState.js'
import { openSettings } from '../settings/settingsDialogState.js'
import { clearAllAccountData, logout as familyLogout, shellAttr, startAccountPolling, useFamilyAccount } from '../../services/family/account.js'
import { exitByok, getMode } from '../../services/family/byok.js'
import { startUpdatePolling, updateNoticed, useUpdateCheck } from '../../services/family/update.js'
import menuStyles from './AvatarMenu.module.css'
import { startMetaPolling } from '../../services/family/meta.js'

// family 构建：meta/config 60s+回前台刷新（§7；BYOK 内部跳过）。
// #229：/byok、/byok/app 入口即使尚未写 mode 也不算平台启动，不拉 gate meta/config。
if (
  typeof document !== 'undefined' &&
  getMode() !== 'byok' &&
  !window.location.pathname.startsWith('/byok')
) {
  startMetaPolling()
}

/** 手机图标（线性，对齐官方菜单图标风格） */
const PhoneIcon = () => (
  <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round" aria-hidden>
    <rect x="7" y="2.5" width="10" height="19" rx="2.5" />
    <line x1="10.5" y1="18.5" x2="13.5" y2="18.5" />
  </svg>
)

const GearIcon = () => (
  <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round" aria-hidden>
    <circle cx="12" cy="12" r="3.2" />
    <path d="M19.4 15a1.7 1.7 0 0 0 .34 1.87l.06.06a2 2 0 1 1-2.83 2.83l-.06-.06a1.7 1.7 0 0 0-1.87-.34 1.7 1.7 0 0 0-1 1.55V21a2 2 0 1 1-4 0v-.09a1.7 1.7 0 0 0-1-1.55 1.7 1.7 0 0 0-1.87.34l-.06.06a2 2 0 1 1-2.83-2.83l.06-.06a1.7 1.7 0 0 0 .34-1.87 1.7 1.7 0 0 0-1.55-1H3a2 2 0 1 1 0-4h.09a1.7 1.7 0 0 0 1.55-1 1.7 1.7 0 0 0-.34-1.87l-.06-.06a2 2 0 1 1 2.83-2.83l.06.06a1.7 1.7 0 0 0 1.87.34h.09a1.7 1.7 0 0 0 1-1.55V3a2 2 0 1 1 4 0v.09a1.7 1.7 0 0 0 1 1.55 1.7 1.7 0 0 0 1.87-.34l.06-.06a2 2 0 1 1 2.83 2.83l-.06.06a1.7 1.7 0 0 0-.34 1.87v.09a1.7 1.7 0 0 0 1.55 1H21a2 2 0 1 1 0 4h-.09a1.7 1.7 0 0 0-1.51 1z" />
  </svg>
)

const HelpIcon = () => (
  <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round" aria-hidden>
    <circle cx="12" cy="12" r="9" />
    <path d="M9.2 9a2.9 2.9 0 0 1 5.6 1c0 1.8-2.8 2.4-2.8 4" />
    <line x1="12" y1="17.5" x2="12" y2="17.51" />
  </svg>
)

const LogoutIcon = () => (
  <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round" aria-hidden>
    <path d="M9 21H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h4" />
    <polyline points="16 17 21 12 16 7" />
    <line x1="21" y1="12" x2="9" y2="12" />
  </svg>
)

/** 侧栏底部用户区（官方对齐）：头像+用户名触发 → 菜单卡+App 下载二维码卡并排弹出 */
export const FamilyAvatarMenu = () => {
  const t = useTranslate()
  const theme = useTheme()
  const email = useFamilyAccount((state) => state.email)
  const nickname = useFamilyAccount((state) => state.nickname)
  const update = useUpdateCheck((state) => state)
  const rootRef = useRef<HTMLDivElement>(null)
  const menuButton = useRef<HTMLButtonElement>(null)
  const [byokClearOpen, setByokClearOpen] = useState(false)
  const [open, setOpen] = useState(false)
  // P0-2（统括全案批准）：双卡常驻 → Download 行 hover ~120ms 延迟右侧浮出 QR 卡、移开 ~150ms 消隐（官方 tooltip 机制等效）
  const [qrShow, setQrShow] = useState(false)
  const qrTimer = useRef<number | undefined>(undefined)
  const [helpOpen, setHelpOpen] = useState(false)
  const [dlUrl, setDlUrl] = useState<string | null>(null)
  const [qrData, setQrData] = useState<string | null>(null)
  // 修复线上自激循环：原 [open, qrData, qrBusy] 依赖下 stable.json 404 时 busy true→false 反复重触发 fetch；
  // 改单次尝试旗标（失败不重试，App 未发布属预期）
  const [qrTried, setQrTried] = useState(false)
  const [loggingOut, setLoggingOut] = useState(false)
  useEffect(startAccountPolling, [])
  useEffect(startUpdatePolling, [])
  const dot = updateNoticed(update)
  // #266：展示昵称（无昵称回退邮箱前缀；仅展示层，标识/键逻辑不动）
  const username = nickname?.trim() || (email ?? 'Gravbit').split('@')[0]

  useEffect(() => {
    if (!open) {
      // 菜单关闭时同步收起二维码浮层
      window.clearTimeout(qrTimer.current)
      setQrShow(false)
      return
    }
    const onDoc = (event: MouseEvent) => {
      if (rootRef.current && !rootRef.current.contains(event.target as Node)) {
        setOpen(false)
      }
    }
    const onKey = (event: KeyboardEvent) => {
      if (event.key === 'Escape') {
        setOpen(false)
      }
    }
    document.addEventListener('mousedown', onDoc)
    document.addEventListener('keydown', onKey)
    return () => {
      document.removeEventListener('mousedown', onDoc)
      document.removeEventListener('keydown', onKey)
    }
  }, [open])

  // 令 #022：下载入口=官方探测页 /dl/gravbit（服务端 JS 探测校园源→公网源），不再直链 APK、
  // 不再请求 stable.json；打开菜单时单次生成该页 URL 的二维码
  useEffect(() => {
    if (__GRAVBIT_STANDALONE__ || !open || qrTried) {
      return
    }
    setQrTried(true)
    void (async () => {
      try {
        const target = `${location.origin}/dl/gravbit`
        setDlUrl(target)
        // 令 #022 自证：二维码内容=官方下载探测页（日志证明生成输入）
        console.info('[qr-target]', target)
        const QR = await import('qrcode')
        setQrData(await QR.toDataURL(target, { width: 352, margin: 1, color: { dark: '#0f1115', light: '#ffffff' } }))
      } catch {
        // 失败保持占位骨架（单次尝试，不重试）
      }
    })()
  }, [open, qrTried])

  const isByok = getMode() === 'byok'

  // P0-2 hover 延迟：出现 ~120ms（官方 tooltip 100-160ms 实测区间取中）、消隐 ~150ms；QR 区悬停保持
  const openQrHover = () => {
    window.clearTimeout(qrTimer.current)
    qrTimer.current = window.setTimeout(() => setQrShow(true), 120)
  }
  const closeQrHover = () => {
    window.clearTimeout(qrTimer.current)
    qrTimer.current = window.setTimeout(() => setQrShow(false), 150)
  }

  const signOut = async () => {
    if (loggingOut) {
      return
    }
    if (isByok) {
      setOpen(false)
      setByokClearOpen(true)
      return
    }
    setLoggingOut(true)
    try {
      // W-14（令 #052）：与 Settings 账户页统一走 logout()（内部先清本地全部数据再跳 /login）
      await familyLogout()
    } catch {
      // 未登录回退：清本地 Key 后刷新
      localStorage.removeItem('chat-demo:api-key')
      showToast(t('clearLocalDone'))
      location.reload()
    } finally {
      setLoggingOut(false)
    }
  }

  return (
    <div ref={rootRef} className={menuStyles.root}>
      {/* 触发：头像+用户名（官方形态）；红点在头像右上（逻辑不变） */}
      <button
        ref={menuButton}
        type="button"
        className={menuStyles.trigger}
        aria-haspopup="menu"
        aria-expanded={open}
        onClick={() => setOpen((value) => !value)}
        {...shellAttr('avatar')}
      >
        <span className={menuStyles.avatarWrap}>
          <img src={asset(theme === 'dark' ? '/brand/gravbit-mark-white.svg' : '/brand/gravbit-mark.svg')} alt="" draggable={false} className={menuStyles.avatarImg} />
          {dot ? <span className={menuStyles.avatarDot} /> : null}
        </span>
        <span className={menuStyles.username}>{username}</span>
      </button>
      {/* 弹层（常驻 DOM + class 过渡动画，不硬切） */}
      <div className={`${menuStyles.popover} ${open ? menuStyles.popoverOpen : ''}`} role="menu" aria-hidden={!open}>
        <div className={menuStyles.menuCard}>
          {!__GRAVBIT_STANDALONE__ ? (
            <button
              type="button"
              role="menuitem"
              className={menuStyles.menuItem}
              onMouseEnter={openQrHover}
              onMouseLeave={closeQrHover}
              onClick={() => {
                // 令 #022：点击=官方下载探测页（校园/公网自动分流），不再直链 APK
                window.open(dlUrl ?? `${location.origin}/dl/gravbit`, '_blank', 'noopener')
              }}
            >
              <span className={menuStyles.itemIcon}><PhoneIcon /></span>
              <span>{t('menuDownloadApp')}</span>
            </button>
          ) : null}
          <button
            type="button"
            role="menuitem"
            className={menuStyles.menuItem}
            onClick={() => {
              setOpen(false)
              openSettings('general')
            }}
            {...shellAttr('settings')}
          >
            <span className={menuStyles.itemIcon}><GearIcon /></span>
            <span>{t('settings')}</span>
          </button>
          <button
            type="button"
            role="menuitem"
            className={menuStyles.menuItem}
            onClick={() => {
              setOpen(false)
              setHelpOpen(true)
            }}
          >
            <span className={menuStyles.itemIcon}><HelpIcon /></span>
            <span>{t('menuHelpFeedback')}</span>
          </button>
          <button
            type="button"
            role="menuitem"
            className={`${menuStyles.menuItem} ${menuStyles.menuItemLast}`}
            onClick={() => void signOut()}
            disabled={loggingOut}
          >
            <span className={menuStyles.itemIcon}><LogoutIcon /></span>
            <span>{loggingOut ? t('accountWorking') : isByok ? t('menuClearLocalData') : t('accountLogout')}</span>
          </button>
        </div>
      </div>
      {/* P0-2：二维码浮层（交互照官方 tooltip：~120ms 延迟右侧浮出、150ms 消隐）；视觉属主定案=不像素复刻官方，
          保持 Gravbit 自有风格：品牌中央 mark+说明文字 */}
      {!__GRAVBIT_STANDALONE__ ? (
        <div
          className={`${menuStyles.qrFloat} ${qrShow ? menuStyles.qrFloatOpen : ''}`}
          onMouseEnter={openQrHover}
          onMouseLeave={closeQrHover}
          aria-hidden={!qrShow}
          onClick={() => {
            window.open(dlUrl ?? `${location.origin}/dl/gravbit`, '_blank', 'noopener')
          }}
        >
          {qrData ? (
            <div className={menuStyles.qrWrap}>
              <img src={qrData} alt={t('qrCaption')} className={menuStyles.qrImg} />
              <img src={asset(theme === 'dark' ? '/brand/gravbit-mark-white.svg' : '/brand/gravbit-mark.svg')} alt="" className={menuStyles.qrCenterMark} />
            </div>
          ) : (
            <div className={`${menuStyles.qrWrap} ${menuStyles.qrBusy}`} aria-busy />
          )}
          <div className={menuStyles.qrCaption}>{t('qrCaption')}</div>
        </div>
      ) : null}
      {byokClearOpen ? (
        <ByokExitConfirm
          kind="clear-device"
          onCancel={() => {
            setByokClearOpen(false)
            menuButton.current?.focus()
          }}
          onConfirm={async () => {
            exitByok()
            await clearAllAccountData()
            location.assign(__GRAVBIT_STANDALONE__ ? '/byok/app' : '/login')
          }}
        />
      ) : null}
      {/* 帮助与反馈小弹层 */}
      {helpOpen ? (
        <Modal
          title={t('menuHelpFeedback')}
          className={menuStyles.helpModal}
          onClose={() => setHelpOpen(false)}
          footer={
            <Button variant="outlined" size="m" autoFocus onClick={() => setHelpOpen(false)}>
              {t('accountClose')}
            </Button>
          }
        >
          <div className={menuStyles.helpBody}>
            <span className={menuStyles.helpHint}>{t('menuHelpEmailHint')}</span>
            <a href="https://github.com/funthrive/gravbit/issues/new/choose" className={menuStyles.helpLink}>
              {t('menuProjectIssues')}
            </a>
            {!__GRAVBIT_STANDALONE__ ? <p className={menuStyles.helpReport}>
              {t('menuReportAbuse')}
              <a href="/privacy" className={menuStyles.helpLink}>
                {t('menuHostedContact')}
              </a>
            </p> : null}
          </div>
        </Modal>
      ) : null}
    </div>
  )
}

/** 兼容导出：原 FamilyAvatar 名（Sider 引用不变） */
export const FamilyAvatar = FamilyAvatarMenu
