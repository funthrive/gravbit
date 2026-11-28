import { sessionUsage } from '../../services/chat/usageLedger.js'
import clsx from 'clsx'
import { memo, useState, type CSSProperties } from 'react'
import { useTranslate } from '../../i18n/index.js'
import { IconEditOutline16, IconEllipsisOutline16, IconTrashOutline16 } from '../base/icons.js'
import { renameSession, selectSession } from '../../services/chat/store.js'
import type { SessionSummary } from '../../services/chat/types.js'
import { IconButton } from '../base/IconButton.js'
import { Menu } from '../base/Menu.js'
import { closeMobileSider } from './mobileSiderState.js'
import styles from './SessionItem.module.css'

const PinIcon = () => (
  <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round" aria-hidden>
    <path d="M12 17v5" />
    <path d="M9 3h6l1.2 5.2L19 10l-2.5 2.5h-9L5 10l2.8-1.8L9 3z" />
  </svg>
)

export const SessionItem = memo(function SessionItem({
  session,
  active,
  selecting = false,
  selected = false,
  checkboxOffset,
  onToggleSelect,
  onDelete,
  onPin,
}: {
  session: SessionSummary
  active: boolean
  selecting?: boolean
  selected?: boolean
  checkboxOffset?: number
  onToggleSelect?: () => void
  onDelete: () => void
  onPin: (id: string) => void
}) {
  const t = useTranslate()
  const [editing, setEditing] = useState(false)
  const [menuOpen, setMenuOpen] = useState(false)
  const displayTitle = session.title || t('untitledChat')

  if (editing) {
    const finish = (title: string) => {
      setEditing(false)
      if (title.trim() && title.trim() !== displayTitle) {
        renameSession(session.id, title.trim())
      }
    }
    return (
      <input
        className={styles.renameInput}
        defaultValue={displayTitle}
        autoFocus
        onFocus={(event) => event.target.select()}
        onBlur={(event) => finish(event.target.value)}
        onKeyDown={(event) => {
          if (event.key === 'Enter' && !event.nativeEvent.isComposing) {
            finish(event.currentTarget.value)
          } else if (event.key === 'Escape') {
            setEditing(false)
          }
        }}
      />
    )
  }

  // 服务端按会话汇总优先（刷新拉取）；列表/正文暂无字段时回退本机台账
  const tokenLabel = (() => {
    const serverTok = session.tokensTotal
    if (typeof serverTok === 'number' && Number.isFinite(serverTok) && serverTok > 0) {
      return `${session.tokensDisplay || (serverTok >= 1000 ? (serverTok / 1000).toFixed(1) + 'K' : String(serverTok))} tok`
    }
    const u = sessionUsage(session.id)
    if (!u) return null
    const tok = u.ti + u.cr + u.cc + u.to
    // 家人版计价键与公开模型 id 不同，cost 可能为 0；有 token 就必须展示（金额仍不展示）
    if (!Number.isFinite(tok) || tok <= 0) return null
    const fmt = tok >= 1000 ? (tok / 1000).toFixed(1) + 'K' : String(tok)
    return __JINGLIAO_EDITION__ === 'family' ? `${fmt} tok` : `≈￥${u.cost.toFixed(4)} · ${fmt} tok`
  })()

  return (
    <div
      className={clsx(
        styles.item,
        active && !selecting && styles.active,
        selecting && styles.selecting,
        selected && styles.selected
      )}
      data-session-item={session.id}
      style={
        checkboxOffset === undefined
          ? undefined
          : ({ '--circle-y': `${checkboxOffset}px` } as CSSProperties)
      }
      onClick={() => {
        if (selecting) {
          onToggleSelect?.()
          return
        }
        selectSession(session.id)
        closeMobileSider()
      }}
    >
      <span
        role="checkbox"
        aria-checked={selected}
        aria-label={displayTitle}
        className={styles.checkbox}
        onClick={(event) => {
          event.stopPropagation()
          onToggleSelect?.()
        }}
      >
        {selected ? (
          <svg width="10" height="10" viewBox="0 0 10 10" fill="none" aria-hidden>
            <path d="M1.5 5.2 4 7.5 8.5 2.8" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round" />
          </svg>
        ) : null}
      </span>
      <div className={styles.content}>
        <div className={styles.title} data-session-content-top>{displayTitle}</div>
      </div>
      <div className={styles.trailing}>
        {tokenLabel ? (
          <div className={clsx(styles.usage, menuOpen && styles.usageHidden)}>{tokenLabel}</div>
        ) : null}
        {selecting ? null : (
          <Menu
            onOpenChange={setMenuOpen}
            options={[
            {
              key: 'pin',
              label: t(session.pinned ? 'sessionItemMenuUnpinOption' : 'sessionItemMenuPinOption'),
              icon: <PinIcon />,
              onSelect: () => onPin(session.id),
            },
            {
              key: 'rename',
              label: t('sessionItemMenuRenameOption'),
              icon: <IconEditOutline16 />,
              onSelect: () => setEditing(true),
            },
            {
              key: 'delete',
              label: t('delete'),
              icon: <IconTrashOutline16 />,
              danger: true,
              onSelect: onDelete,
            },
          ]}
        >
          {({ toggle, open }) => (
            // 菜单打开期间强制显示操作按钮：鼠标移入浮层后行不再 :hover，
            // 若按钮被 display:none 隐藏，锚点矩形会塌陷导致浮层漂移
            <div
              className={clsx(styles.action, open && styles.actionOpen)}
              onClick={(event) => event.stopPropagation()}
            >
              <IconButton icon={<IconEllipsisOutline16 />} aria-label={t('more')} onClick={toggle} />
            </div>
          )}
          </Menu>
        )}
      </div>
    </div>
  )
})
