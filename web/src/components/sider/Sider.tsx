import { asset } from '../../services/asset.js'
import clsx from 'clsx'
import {
  useEffect,
  useLayoutEffect,
  useMemo,
  useRef,
  useState,
  type PointerEvent as ReactPointerEvent,
} from 'react'
import { useTranslate } from '../../i18n/index.js'
import { useTheme } from '../../app/theme.js'
import {
  IconCloseOutline16,
  IconLinkOutline16,
  IconPanelLeftOutline16,
  IconSettingsOutline16,
  IconShareOutline16,
  IconTrashOutline16,
  NewChatIcon,
} from '../base/icons.js'
import { setSiderCollapsed } from '../../services/settings.js'
import { shellAttr } from '../../services/family/account.js'
import { groupSessions } from '../../services/chat/sessionGroups.js'
import {
  newChat,
  removeSession,
  setSearchQuery,
  toggleSessionPin,
  useChatStore,
  loadSessionForShare,
} from '../../services/chat/store.js'
import type { SessionSummary } from '../../services/chat/types.js'
import { Button } from '../base/Button.js'
import { IconButton } from '../base/IconButton.js'
import { Modal } from '../base/Modal.js'
import { showToast } from '../base/toastState.js'
import { openSettings } from '../settings/settingsDialogState.js'
import { FamilyAvatar } from '../family/AvatarMenu.js'
import { FamilySearchLauncher, FamilySearchModal } from '../family/SearchModal.js'
import { closeMobileSider, openMobileSider, useMobileSider } from './mobileSiderState.js'
import { SessionItem } from './SessionItem.js'
import { ShareImportDialog } from './ShareImportDialog.js'
import { useShareStore } from '../share/shareCardState.js'
import { buildShareSession } from '../../services/share/buildShareSession.js'
import styles from './Sider.module.css'

/** DeepSeek 参考的「多选会话」图标（原样路径） */
const SelectChatsIcon = () => (
  <svg
    width="16"
    height="16"
    viewBox="0 0 16 16"
    fill="none"
    xmlns="http://www.w3.org/2000/svg"
    aria-hidden
  >
    <g transform="translate(0.9 1.4)">
      <path d="M14.2004 9.73944V11.0402H7.40356V9.73944H14.2004Z" fill="currentColor" />
      <path d="M14.2004 2.15491V3.45569H7.40356V2.15491H14.2004Z" fill="currentColor" />
      <path
        d="M4.31055 10.3903C4.31055 9.61068 3.71825 8.9692 2.95898 8.89221L2.80566 8.8844C1.9742 8.8844 1.2998 9.5588 1.2998 10.3903L1.30762 10.5436C1.37947 11.2522 1.94276 11.8153 2.65137 11.8873L2.80566 11.8951C3.58507 11.895 4.22575 11.3027 4.30273 10.5436L4.31055 10.3903ZM5.61035 10.3903C5.61016 11.9394 4.35481 13.1947 2.80566 13.1949C1.25635 13.1949 0.000196493 11.9395 0 10.3903C0 8.84083 1.25623 7.58459 2.80566 7.58459C4.35493 7.58479 5.61035 8.84095 5.61035 10.3903Z"
        fill="currentColor"
      />
      <path
        d="M4.31091 2.80566C4.31091 2.02619 3.7185 1.38466 2.95935 1.30762L2.80603 1.2998C1.97463 1.2998 1.30017 1.97426 1.30017 2.80566L1.30798 2.95898C1.37989 3.66756 1.94316 4.23082 2.65173 4.30273L2.80603 4.31055C3.58529 4.3103 4.22608 3.71798 4.3031 2.95898L4.31091 2.80566ZM5.61072 2.80566C5.61046 4.35465 4.35502 5.61009 2.80603 5.61035C1.25682 5.61035 0.000624607 4.35481 0.000366211 2.80566C0.000366211 1.25629 1.25666 0 2.80603 0C4.35518 0.000258397 5.61072 1.25645 5.61072 2.80566Z"
        fill="currentColor"
      />
    </g>
  </svg>
)

/** 展开的侧边栏：名称与收起按钮、开启新对话、按时间分组的会话列表、底部设置；移动端放在抽屉里，收起按钮关闭抽屉 */
const PinBarIcon = () => (
  <svg
    width="16"
    height="16"
    viewBox="0 0 24 24"
    fill="none"
    stroke="currentColor"
    strokeWidth="1.8"
    strokeLinecap="round"
    strokeLinejoin="round"
    aria-hidden
  >
    <path d="M12 17v5" />
    <path d="M9 3h6l1.2 5.2L19 10l-2.5 2.5h-9L5 10l2.8-1.8L9 3z" />
  </svg>
)

export const Sider = ({
  mobile = false,
  collapsed = false,
}: {
  mobile?: boolean
  collapsed?: boolean
}) => {
  const t = useTranslate()
  const theme = useTheme()
  const sessions = useChatStore((state) => state.sessions)
  const activeId = useChatStore((state) => state.activeId)
  const searchQuery = useChatStore((state) => state.searchQuery)
  const searchResults = useChatStore((state) => state.searchResults)
  const searching = searchQuery.trim().length > 0
  const [now, setNow] = useState(Date.now)
  const groups = useMemo(() => groupSessions(sessions, now, t), [sessions, now, t])
  const [deleting, setDeleting] = useState<SessionSummary | null>(null)
  const [deletePending, setDeletePending] = useState(false)
  const [selecting, setSelecting] = useState(false)
  const [selected, setSelected] = useState<Set<string>>(() => new Set())
  const [batchDeleteOpen, setBatchDeleteOpen] = useState(false)
  const [batchDeletePending, setBatchDeletePending] = useState(false)
  const [batchSharePending, setBatchSharePending] = useState(false)
  const [shareImportOpen, setShareImportOpen] = useState(false)
  const listRef = useRef<HTMLDivElement>(null)
  const [circleOffsets, setCircleOffsets] = useState<Record<string, number>>({})
  const openShare = useShareStore((state) => state.open)

  useLayoutEffect(() => {
    if (!selecting) {
      setCircleOffsets({})
      return
    }
    const list = listRef.current
    if (!list) {
      return
    }
    let frame = 0
    const update = () => {
      cancelAnimationFrame(frame)
      frame = requestAnimationFrame(() => {
        const viewport = list.getBoundingClientRect()
        const next: Record<string, number> = {}
        list.querySelectorAll<HTMLElement>('[data-session-item]').forEach((item) => {
          const row = item.getBoundingClientRect()
          if (row.bottom <= viewport.top || row.top >= viewport.bottom) {
            return
          }
          const contentTop =
            item.querySelector<HTMLElement>('[data-session-content-top]')?.getBoundingClientRect()
              .top ?? row.top + 9
          const id = item.dataset.sessionItem
          if (id) {
            next[id] = Math.max(contentTop, viewport.top) - row.top
          }
        })
        setCircleOffsets((current) => {
          const keys = Object.keys(next)
          return keys.length === Object.keys(current).length &&
            keys.every((key) => current[key] === next[key])
            ? current
            : next
        })
      })
    }
    update()
    list.addEventListener('scroll', update, { passive: true })
    window.addEventListener('resize', update)
    const observer = new ResizeObserver(update)
    observer.observe(list)
    return () => {
      cancelAnimationFrame(frame)
      list.removeEventListener('scroll', update)
      window.removeEventListener('resize', update)
      observer.disconnect()
    }
  }, [selecting, groups])

  const exitSelect = () => {
    setSelecting(false)
    setSelected(new Set())
    setBatchDeleteOpen(false)
  }

  const toggleSelect = (id: string) => {
    setSelected((current) => {
      const next = new Set(current)
      if (next.has(id)) {
        next.delete(id)
      } else {
        next.add(id)
      }
      return next
    })
  }

  useEffect(() => {
    if (!selecting) {
      return
    }
    const alive = new Set(sessions.map((session) => session.id))
    setSelected((current) => {
      const next = new Set([...current].filter((id) => alive.has(id)))
      return next.size === current.size ? current : next
    })
  }, [sessions, selecting])

  useEffect(() => {
    let timer: ReturnType<typeof setTimeout>
    const refresh = () => {
      clearTimeout(timer)
      const time = Date.now()
      setNow(time)
      const midnight = new Date(time).setHours(24, 0, 0, 0)
      timer = setTimeout(refresh, midnight - time)
    }
    const onVisibilityChange = () => {
      if (document.visibilityState === 'visible') {
        refresh()
      }
    }
    refresh()
    document.addEventListener('visibilitychange', onVisibilityChange)
    window.addEventListener('focus', refresh)
    return () => {
      clearTimeout(timer)
      document.removeEventListener('visibilitychange', onVisibilityChange)
      window.removeEventListener('focus', refresh)
    }
  }, [])

  const selectedSessions = sessions.filter((session) => selected.has(session.id))
  const allPinned =
    selectedSessions.length > 0 && selectedSessions.every((session) => session.pinned)

  const pinSelected = () => {
    if (selectedSessions.length === 0) {
      return
    }
    const target = !allPinned
    selectedSessions.forEach((session) => {
      if (!!session.pinned !== target) {
        toggleSessionPin(session.id)
      }
    })
    exitSelect()
  }

  const shareSelected = async () => {
    const targets = [...selectedSessions]
    if (targets.length === 0 || batchSharePending) {
      return
    }
    setBatchSharePending(true)
    try {
      const shared = []
      for (const target of targets) {
        const session = await loadSessionForShare(target.id)
        shared.push(buildShareSession(session, target.title || t('untitledChat')))
      }
      openShare({ kind: 'sessions', title: t('shareSessionsKind'), sessions: shared })
      exitSelect()
    } catch {
      showToast({ key: 'sessionLoadFailed', type: 'error' })
    } finally {
      setBatchSharePending(false)
    }
  }

  const deleteSelected = async () => {
    if (selectedSessions.length === 0) {
      return
    }
    setBatchDeletePending(true)
    let failed = 0
    try {
      for (const session of selectedSessions) {
        if (!(await removeSession(session.id))) {
          failed += 1
        }
      }
    } finally {
      setBatchDeletePending(false)
      setBatchDeleteOpen(false)
      if (failed > 0) {
        showToast({ key: 'selectDeletePartial', type: 'error' })
      }
      exitSelect()
    }
  }

  return (
    <div
      className={clsx(styles.sider, mobile && styles.mobile, collapsed && styles.siderCollapsed)}
      aria-hidden={collapsed || undefined}
      {...(collapsed ? { inert: '' } : {})}
    >
      <div className={styles.top}>
        {/* 品牌标常驻挂载，选择态只用 CSS 隐藏：避免退出选择态时 img 卸载/重载造成 logo 短暂空白 */}
        {__JINGLIAO_EDITION__ === 'family' ? (
          <img
            className={clsx(styles.topLogo, selecting && styles.topLogoHidden)}
            src={asset(
              theme === 'dark' ? '/brand/gravbit-lockup-dark.svg' : '/brand/gravbit-lockup-light.svg'
            )}
            alt={t('appName')}
            draggable={false}
          />
        ) : (
          <div className={clsx(styles.appName, selecting && styles.topLogoHidden)}>
            {t('appName')}
          </div>
        )}
        {selecting ? (
          <div className={styles.selectHeader}>
            <span className={styles.selectTitle}>{t('selectChats')}</span>
            <IconButton
              size="m"
              icon={<IconCloseOutline16 />}
              tooltip={t('cancel')}
              tooltipPlacement="bottom"
              onClick={exitSelect}
            />
          </div>
        ) : (
          <>
            {/* P0-1（统括批 A）：family 构建=放大镜触发钮（官方头部右侧形态），常驻搜索条移除、搜索移入中央浮层 */}
            {__JINGLIAO_EDITION__ === 'family' ? <FamilySearchLauncher /> : null}
            <IconButton
              size="m"
              icon={<IconLinkOutline16 />}
              tooltip={t('shareImportTitle')}
              tooltipPlacement="bottom"
              onClick={() => setShareImportOpen(true)}
            />
            <IconButton
              size="m"
              icon={<SelectChatsIcon />}
              tooltip={t('selectChats')}
              tooltipPlacement="bottom"
              onClick={() => setSelecting(true)}
            />
            <IconButton
              size="m"
              icon={<IconPanelLeftOutline16 />}
              tooltip={t('collapseSiderbarButton')}
              tooltipPlacement="bottom"
              onClick={() => (mobile ? closeMobileSider() : setSiderCollapsed(true))}
              {...shellAttr('sidebar-toggle')}
            />
          </>
        )}
      </div>
      <button
        type="button"
        className={styles.newChat}
        onClick={() => {
          newChat()
          closeMobileSider()
        }}
      >
        <span className={styles.newChatIcon}>
          <NewChatIcon />
        </span>
        {t('newChat')}
      </button>
      {/* P0-1：family 构建移除常驻搜索条（承载面移入浮层卡）；main 构建原样保留 */}
      {__JINGLIAO_EDITION__ === 'family' ? null : (
        <div className={styles.searchWrap}>
          <input
            id="sider-search"
            name="sider-search"
            type="search"
            className={styles.searchInput}
            placeholder={t('siderSearchPlaceholder')}
            value={searchQuery}
            onChange={(event) => setSearchQuery(event.target.value)}
          />
        </div>
      )}
      <div className={styles.listWrap}>
        <div ref={listRef} className={styles.list}>
          {(
            __JINGLIAO_EDITION__ === 'family'
              ? null
              : searching && searchResults && searchResults.length === 0
          ) ? (
            <div className={styles.searchEmpty}>{t('siderSearchEmpty')}</div>
          ) : null}
          {(__JINGLIAO_EDITION__ === 'family'
            ? groups
            : searching
              ? [{ key: 'search', label: '', sessions: searchResults ?? [] }]
              : groups
          ).map((group) => (
            <div key={group.key} className={styles.section}>
              <div className={styles.sectionHeader}>{group.label}</div>
              {group.sessions.map((session) => (
                <SessionItem
                  key={session.id}
                  session={session}
                  active={session.id === activeId}
                  selecting={selecting}
                  selected={selected.has(session.id)}
                  checkboxOffset={circleOffsets[session.id]}
                  onToggleSelect={() => toggleSelect(session.id)}
                  onDelete={() => setDeleting(session)}
                  onPin={toggleSessionPin}
                />
              ))}
            </div>
          ))}
        </div>
      </div>
      <div
        className={clsx(styles.bottom, __JINGLIAO_EDITION__ === 'family' && styles.bottomFamily)}
      >
        {selecting ? (
          <div className={styles.selectActions}>
            <button
              type="button"
              className={styles.selectAction}
              disabled={selectedSessions.length === 0}
              onClick={pinSelected}
            >
              <PinBarIcon />
              {allPinned ? t('selectUnpin') : t('selectPin')}
            </button>
            <span className={styles.selectDivider} />
            <button
              type="button"
              className={styles.selectAction}
              disabled={selectedSessions.length === 0 || batchSharePending}
              onClick={() => void shareSelected()}
            >
              <IconShareOutline16 />
              {batchSharePending ? t('shareGenerating') : t('share')}
            </button>
            <span className={styles.selectDivider} />
            <button
              type="button"
              className={clsx(styles.selectAction, styles.selectDanger)}
              disabled={selectedSessions.length === 0}
              onClick={() => setBatchDeleteOpen(true)}
            >
              <IconTrashOutline16 />
              {t('delete')}
            </button>
          </div>
        ) : __JINGLIAO_EDITION__ === 'family' ? (
          <FamilyAvatar />
        ) : (
          <button
            type="button"
            className={styles.settings}
            onClick={() => openSettings('general')}
            {...shellAttr('settings')}
          >
            <span className={styles.settingsIcon}>
              <IconSettingsOutline16 />
            </span>
            <span className={styles.settingsLabel}>{t('settings')}</span>
          </button>
        )}
      </div>
      {/* P0-1：family 构建搜索浮层（结果列表承载面） */}
      {__JINGLIAO_EDITION__ === 'family' ? <FamilySearchModal /> : null}
      {shareImportOpen ? <ShareImportDialog onClose={() => setShareImportOpen(false)} /> : null}
      {deleting ? (
        <Modal
          title={t('deleteSessionModalContentTitle')}
          onClose={() => {
            if (!deletePending) {
              setDeleting(null)
            }
          }}
          footer={
            <>
              <Button variant="outlined" disabled={deletePending} onClick={() => setDeleting(null)}>
                {t('cancel')}
              </Button>
              <Button
                variant="danger"
                disabled={deletePending}
                onClick={async () => {
                  setDeletePending(true)
                  try {
                    if (await removeSession(deleting.id)) {
                      setDeleting(null)
                    } else {
                      showToast({ key: 'sessionDeleteFailed', type: 'error' })
                    }
                  } finally {
                    setDeletePending(false)
                  }
                }}
              >
                {t('delete')}
              </Button>
            </>
          }
        >
          {t('deleteSessionWithFilesDescription')}
        </Modal>
      ) : null}
      {batchDeleteOpen ? (
        <Modal
          title={t('selectDeleteTitle')}
          onClose={() => {
            if (!batchDeletePending) {
              setBatchDeleteOpen(false)
            }
          }}
          footer={
            <>
              <Button
                variant="outlined"
                disabled={batchDeletePending}
                onClick={() => setBatchDeleteOpen(false)}
              >
                {t('cancel')}
              </Button>
              <Button
                variant="danger"
                disabled={batchDeletePending}
                onClick={() => void deleteSelected()}
              >
                {t('delete')}
              </Button>
            </>
          }
        >
          {t('selectDeleteBody', { count: selectedSessions.length })}
        </Modal>
      ) : null}
    </div>
  )
}

/**
 * 移动端抽屉：滑入/滑出 + 遮罩渐变；屏幕左缘右滑打开，抽屉内左滑跟手关闭。
 * 关闭后保留 DOM 到退场动画结束，避免直接卸载造成跳变。
 */
export const MobileSider = () => {
  const open = useMobileSider((state) => state.open)
  const [mounted, setMounted] = useState(open)
  const [visible, setVisible] = useState(false)
  const [dragX, setDragX] = useState(0)
  const drag = useRef<{ x: number; y: number; active: boolean } | null>(null)

  useEffect(() => {
    if (open) {
      setMounted(true)
      // 等抽屉以 translateX(-100%) 先绘制一帧，再加可见类，保证滑入过渡而不是瞬开
      const timer = window.setTimeout(() => setVisible(true), 30)
      return () => window.clearTimeout(timer)
    }
    setVisible(false)
    setDragX(0)
    const timer = window.setTimeout(() => setMounted(false), 260)
    return () => window.clearTimeout(timer)
  }, [open])

  // 左缘右滑打开（触摸/触控笔；桌面鼠标不参与）
  useEffect(() => {
    if (open) {
      return
    }
    let start: { x: number; y: number } | null = null
    const onDown = (event: PointerEvent) => {
      if (event.pointerType === 'mouse') {
        start = null
        return
      }
      start = event.clientX <= 24 ? { x: event.clientX, y: event.clientY } : null
    }
    const onMove = (event: PointerEvent) => {
      if (!start) {
        return
      }
      const dx = event.clientX - start.x
      const dy = event.clientY - start.y
      if (dx > 56 && Math.abs(dy) < 50) {
        start = null
        openMobileSider()
      } else if (dx < -16 || Math.abs(dy) > 60) {
        start = null
      }
    }
    const onEnd = () => {
      start = null
    }
    document.addEventListener('pointerdown', onDown, { passive: true })
    document.addEventListener('pointermove', onMove, { passive: true })
    document.addEventListener('pointerup', onEnd, { passive: true })
    document.addEventListener('pointercancel', onEnd, { passive: true })
    return () => {
      document.removeEventListener('pointerdown', onDown)
      document.removeEventListener('pointermove', onMove)
      document.removeEventListener('pointerup', onEnd)
      document.removeEventListener('pointercancel', onEnd)
    }
  }, [open])

  const onDrawerPointerDown = (event: ReactPointerEvent<HTMLDivElement>) => {
    if (event.pointerType === 'mouse') {
      return
    }
    drag.current = { x: event.clientX, y: event.clientY, active: false }
    try {
      event.currentTarget.setPointerCapture(event.pointerId)
    } catch {
      // 合成事件/无活动指针时忽略捕获，拖拽仍按 move/up 坐标计算
    }
  }

  const onDrawerPointerMove = (event: ReactPointerEvent<HTMLDivElement>) => {
    const state = drag.current
    if (!state) {
      return
    }
    const dx = event.clientX - state.x
    const dy = event.clientY - state.y
    if (!state.active) {
      if (Math.abs(dx) < 6) {
        return
      }
      if (Math.abs(dy) > Math.abs(dx)) {
        drag.current = null
        return
      }
      state.active = true
    }
    if (dx < 0) {
      setDragX(dx)
    }
  }

  const onDrawerPointerEnd = (event: ReactPointerEvent<HTMLDivElement>) => {
    const state = drag.current
    drag.current = null
    if (!state?.active) {
      return
    }
    if (event.clientX - state.x < -60) {
      closeMobileSider()
    }
    setDragX(0)
  }

  if (!mounted) {
    return null
  }
  return (
    <>
      <div
        className={clsx(styles.drawerMask, visible && styles.drawerMaskVisible)}
        onClick={closeMobileSider}
      />
      <div
        className={clsx(styles.drawer, visible && styles.drawerVisible)}
        style={dragX < 0 ? { transform: `translateX(${dragX}px)`, transition: 'none' } : undefined}
        onPointerDown={onDrawerPointerDown}
        onPointerMove={onDrawerPointerMove}
        onPointerUp={onDrawerPointerEnd}
        onPointerCancel={onDrawerPointerEnd}
      >
        <Sider mobile />
      </div>
    </>
  )
}
