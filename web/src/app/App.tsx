import { useEffect, useState } from 'react'
import { useTranslate } from '../i18n/index.js'
import { useSettings } from '../services/settings.js'
import { useIsMobile, useMobileViewport, usePreventPageScroll } from './viewport.js'
import {
  bindChatPersistence,
  initChat,
  retrySaveSessions,
  selectSession,
  useChatStore,
} from '../services/chat/store.js'
import { SearchPanel } from '../components/search/SearchPanel.js'
import { closeSearchPanel } from '../components/search/searchPanelState.js'
import { SessionView } from '../components/session/SessionView.js'
import { MobileHeader } from '../components/session/MobileHeader.js'
import { Welcome } from '../components/session/Welcome.js'
import { ensureApiKey } from '../components/settings/settingsDialogState.js'
import { SettingsDialog } from '../components/settings/SettingsDialog.js'
import { Toast } from '../components/base/Toast.js'
import { showToast } from '../components/base/toastState.js'
import { onUploadNotice } from '../services/attachments.js'
import { Button } from '../components/base/Button.js'
import { stopReadAloud } from '../services/speech/readAloud.js'
import { CollapsedSider } from '../components/sider/CollapsedSider.js'
import { closeMobileSider } from '../components/sider/mobileSiderState.js'
import { MobileSider, Sider } from '../components/sider/Sider.js'
import styles from './App.module.css'
import { startAutoSync, syncOnReady } from '../services/chat/syncRemote.js'
import { FamilyImportGuide } from '../components/family/ImportGuide.js'
import { startPresence } from '../services/family/presence.js'
import { startNotices } from '../services/family/notices.js'
import { startAlipayRechargeWatcher } from '../services/family/alipayRecharge.js'
import { watchQqReturn } from '../services/family/qqAuth.js'
import { NoticesModal } from '../components/family/NoticesModal.js'
import { MigrationWizard } from '../components/family/MigrationWizard.js'
import { CitationPanel } from '../components/search/CitationPanel.js'
import { SharePreview } from '../components/share/SharePreview.js'
import { FamilyApiError } from '../services/family/account.js'
import { consumeContinuationShareId, getContinuationShareId } from '../services/family/conversationShareLink.js'
import {
  clearPlatformSavedKey,
  exitByok,
  getMode,
  KEY_CLEAR_NOTIFIED,
  KEY_CLEAR_PENDING,
  restoreByokKey,
} from '../services/family/byok.js'

export const App = () => {
  const t = useTranslate()
  const isMobile = useIsMobile()
  const locale = useSettings((state) => state.locale)
  // 移动端侧边栏以独立抽屉管理开合状态
  const siderCollapsed = useSettings((state) => state.siderCollapsed) && !isMobile
  const ready = useChatStore((state) => state.ready)
  const initError = useChatStore((state) => state.initError)
  const saveError = useChatStore((state) => Object.values(state.sessionSaveErrors).some(Boolean))
  const importingHistory = useChatStore((state) => state.importingHistory)
  const session = useChatStore((state) =>
    state.activeId !== null && Object.hasOwn(state.sessionCache, state.activeId)
      ? state.sessionCache[state.activeId]
      : undefined
  )
  const sessionLoadError = useChatStore((state) =>
    state.activeId === null ? false : state.sessionLoadErrors[state.activeId] === true
  )
  const frameRef = useMobileViewport(isMobile)
  const streaming = useChatStore((state) =>
    state.activeId === null ? false : Object.hasOwn(state.streaming, state.activeId)
  )
  const activeId = useChatStore((state) => state.activeId)
  const [initialShareId] = useState(() =>
    __JINGLIAO_EDITION__ === 'family' ? getContinuationShareId(new URL(location.href)) : null
  )
  const [shareError, setShareError] = useState<'unavailable' | 'failed' | null>(null)

  usePreventPageScroll(isMobile)

  // 登录成功/刷新后 store ready 即拉一次，不等 3s/30s tick；内部有单飞与失败重试
  useEffect(() => {
    if (ready) {
      syncOnReady()
    }
  }, [ready])

  // #229：只在 App 真正挂载时启动自动同步；ByokSetup key 输入页不启动任何 gate 定时器
  useEffect(startAutoSync, [])

  useEffect(() => {
    document.documentElement.lang = locale
  }, [locale])

  // #227 反向：BYOK 模式下 gate 会把 api-key 覆写成占位 Key，启动时从备份恢复用户 Key。
  // 若刚从 /login 登录回来，则按互斥规则退出 BYOK、清 Key，并提示一次。
  useEffect(() => {
    if (__JINGLIAO_EDITION__ !== 'family' || getMode() !== 'byok') {
      return
    }
    let fromLogin = false
    try {
      fromLogin = new URL(document.referrer).pathname === '/login'
    } catch {
      fromLogin = false
    }
    if (fromLogin) {
      exitByok()
      try {
        sessionStorage.setItem(KEY_CLEAR_PENDING, '1')
      } catch {
        // 存储不可用：跳过
      }
      location.replace('/')
      return
    }
    const key = restoreByokKey()
    if (key) {
      useSettings.setState({ apiKey: key })
    }
  }, [])

  useEffect(() => {
    if (!initialShareId || !ready || getMode() !== 'platform') {
      return
    }
    const controller = new AbortController()
    void import('../services/family/continueConversationShare.js')
      .then(({ continueConversationShare }) => continueConversationShare(initialShareId, controller.signal))
      .then((status) => {
        if (!controller.signal.aborted) {
          consumeContinuationShareId(initialShareId)
          if (status === 'unavailable') {
            setShareError(status)
          }
        }
      })
      .catch((error: unknown) => {
        if (!controller.signal.aborted && !(error instanceof FamilyApiError && error.status === 401)) {
          setShareError('failed')
        }
      })
    return () => controller.abort()
  }, [initialShareId, ready])

  // #227：账号与自带 Key 互斥——平台模式启动即删本地 Key（含 gate 注入的占位 Key），
  // 防止 Key 被当作平台凭据回传；仅在刚登录（referrer=/login 或迁移登录标记）提示一次。
  useEffect(() => {
    if (__JINGLIAO_EDITION__ !== 'family' || getMode() === 'byok') {
      return
    }
    let pending = false
    try {
      pending = sessionStorage.getItem(KEY_CLEAR_PENDING) === '1'
      sessionStorage.removeItem(KEY_CLEAR_PENDING)
    } catch {
      pending = false
    }
    const cleared = clearPlatformSavedKey()
    if (cleared) {
      // 内存里的 Key 也置空：不再随 x-api-key 发往 gate（gate 用 Cookie 鉴权并剥离该头）
      useSettings.setState({ apiKey: null })
    }
    let fromLogin = false
    try {
      const path = new URL(document.referrer).pathname
      fromLogin = path === '/login' || path === '/oauth/qq/callback'
    } catch {
      fromLogin = false
    }
    if (!pending && !(cleared && fromLogin)) {
      return
    }
    let notified = false
    try {
      notified = sessionStorage.getItem(KEY_CLEAR_NOTIFIED) === '1'
      if (!notified) {
        sessionStorage.setItem(KEY_CLEAR_NOTIFIED, '1')
      }
    } catch {
      // 存储不可用：仍提示
    }
    if (!notified) {
      showToast(t('loginClearedLocalKey'))
    }
  }, [t])

  // 文件数、存储空间达到上限时，附件上只显示「上传失败」，原因用 toast 说明
  useEffect(() => onUploadNotice(showToast), [])
  useEffect(bindChatPersistence, [])

  // 搜索结果面板只属于当前会话
  useEffect(closeSearchPanel, [activeId])
  // 切换会话时停止朗读
  useEffect(stopReadAloud, [activeId])
  // 移动端选中会话、切换布局后收起抽屉
  useEffect(closeMobileSider, [activeId, isMobile])

  useEffect(() => {
    // W-8（令 #023）：platform 模式在线心跳（BYOK 零请求，内部自门控）
    startPresence()
    // W-9（令 #024）：公告/更新说明一次性弹窗（BYOK 零请求，内部自门控）
    startNotices()
    // W-18：支付返回/pending 订单轮询（family 平台模式；函数内部自门控）
    if (__JINGLIAO_EDITION__ === 'family') {
      startAlipayRechargeWatcher()
      // W-19：QQ 回调返回 → 友好提示（不透出原始错误码）
      watchQqReturn()
    }
    void initChat()
    // 首次打开先在设置里输入 API Key
    ensureApiKey()
  }, [])

  return (
    <>
      <div ref={frameRef} className={styles.frame}>
        {isMobile ? <MobileSider /> : <Sider collapsed={siderCollapsed} />}
        <main className={styles.main}>
          {__JINGLIAO_EDITION__ === 'family' && !initialShareId ? <FamilyImportGuide /> : null}
          {__JINGLIAO_EDITION__ === 'family' ? <NoticesModal /> : null}
          {__JINGLIAO_EDITION__ === 'family' ? <MigrationWizard /> : null}
          <CitationPanel />
          {__JINGLIAO_EDITION__ === 'family' && shareError ? (
            <div className={styles.saveError} role="alert">
              <span>{t(shareError === 'unavailable' ? 'continueShareUnavailable' : 'continueShareFailed')}</span>
              {shareError === 'failed' ? (
                <Button variant="outlined" size="s" onClick={() => location.reload()}>
                  {t('retry')}
                </Button>
              ) : null}
            </div>
          ) : null}
          {saveError ? (
            <div className={styles.saveError} role="alert">
              <span>{t('sessionSaveFailed')}</span>
              <Button
                variant="outlined"
                size="s"
                disabled={importingHistory}
                onClick={retrySaveSessions}
              >
                {t('retry')}
              </Button>
            </div>
          ) : null}
          <div className={styles.content}>
            {siderCollapsed ? <CollapsedSider /> : null}
            {!ready || (activeId !== null && !session) ? (
              <div className={styles.loadingView}>
                {isMobile ? <MobileHeader /> : null}
                <div className={styles.loadingState} role="status" aria-live="polite">
                  <span>
                    {(!ready ? initError : sessionLoadError)
                      ? t(!ready ? 'sessionListLoadFailed' : 'sessionLoadFailed')
                      : t('sessionLoading')}
                  </span>
                  {(!ready ? initError : sessionLoadError) ? (
                    <Button
                      variant="outlined"
                      size="m"
                      onClick={() => {
                        if (!ready) {
                          void initChat()
                        } else if (activeId !== null) {
                          selectSession(activeId)
                        }
                      }}
                    >
                      {t('retry')}
                    </Button>
                  ) : null}
                </div>
              </div>
            ) : session ? (
              <SessionView
                session={session}
                streaming={streaming}
                siderCollapsed={siderCollapsed}
              />
            ) : (
              <Welcome />
            )}
          </div>
        </main>
        <SearchPanel />
      </div>
      <SettingsDialog />
      <SharePreview />
      <Toast />
    </>
  )
}
