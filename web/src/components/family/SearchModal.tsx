// Gravbit 搜索浮层（family 构建独占，P0-1 官方对齐）：常驻侧栏搜索条 → 16×16 放大镜钮 + 点击弹中央浮层搜索卡。
// 搜索逻辑零改动：仍走 store 的 setSearchQuery/searchResults（IndexedDB 标题+内容+置顶组），只换入口与承载面；
// 结果行复用 SessionItem（行内删除/置顶操作区自带 stopPropagation，不会误关浮层）。
// 形态参数照差异表：遮罩 rgba(0,0,0,.4) fade .3s、卡 w660 h60 radius20、入场 ~100ms bezier(.4,0,1,1) 上移 9px、自动聚焦、Esc/×/遮罩关闭。
import { useEffect, useRef, useState } from 'react'
import { create } from 'zustand'
import { useTranslate } from '../../i18n/index.js'
import { removeSession, setSearchQuery, toggleSessionPin, useChatStore } from '../../services/chat/store.js'
import { shellAttr } from '../../services/family/account.js'
import type { SessionSummary } from '../../services/chat/types.js'
import { Button } from '../base/Button.js'
import { Modal } from '../base/Modal.js'
import { showToast } from '../base/toastState.js'
import { SessionItem } from '../sider/SessionItem.js'
import styles from './SearchModal.module.css'

/** 浮层开合状态（模块级 store：触发钮与浮层解耦，避免在共享 Sider 组件加条件 hook） */
export const useSearchModalOpen = create<{ open: boolean }>(() => ({ open: false }))

export const openSearchModal = (): void => {
  useSearchModalOpen.setState({ open: true })
}

export const closeSearchModal = (): void => {
  useSearchModalOpen.setState({ open: false })
  // 关闭即清空查询：侧栏列表恢复常规分组（搜索态只属于浮层承载面）
  setSearchQuery('')
}

/** 16×16 放大镜（自绘等效，零复制官方素材） */
export const SearchIcon = () => (
  <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round" aria-hidden>
    <circle cx="10.5" cy="10.5" r="6.5" />
    <line x1="15.5" y1="15.5" x2="20.5" y2="20.5" />
  </svg>
)

/** 侧栏顶部放大镜触发钮（family 构建替代常驻搜索条） */
export const FamilySearchLauncher = () => {
  const t = useTranslate()
  return (
    <button
      type="button"
      className={styles.launcher}
      aria-label={t('siderSearchPlaceholder')}
      aria-haspopup="dialog"
      onClick={openSearchModal}
      {...shellAttr('search')}
    >
      <SearchIcon />
    </button>
  )
}

/** 中央浮层搜索卡：遮罩+卡+结果列表（结果行与侧栏同款 SessionItem，删除/置顶全功能保留） */
export const FamilySearchModal = () => {
  const t = useTranslate()
  const open = useSearchModalOpen((state) => state.open)
  const searchQuery = useChatStore((state) => state.searchQuery)
  const searchResults = useChatStore((state) => state.searchResults)
  const activeId = useChatStore((state) => state.activeId)
  const inputRef = useRef<HTMLInputElement>(null)
  const [deleting, setDeleting] = useState<SessionSummary | null>(null)
  const [deletePending, setDeletePending] = useState(false)

  useEffect(() => {
    if (!open) {
      return
    }
    // 自动聚焦（官方形态）
    inputRef.current?.focus()
    const onKey = (event: KeyboardEvent) => {
      if (event.key === 'Escape') {
        closeSearchModal()
      }
    }
    document.addEventListener('keydown', onKey)
    return () => {
      document.removeEventListener('keydown', onKey)
    }
  }, [open])

  if (!open) {
    return null
  }
  const searching = searchQuery.trim().length > 0
  return (
    <div className={styles.overlay} onClick={closeSearchModal} role="presentation">
      {/* 点击遮罩关闭；卡内点击不冒泡 */}
      <div
        className={styles.modalBox}
        role="dialog"
        aria-label={t('siderSearchPlaceholder')}
        onClick={(event) => event.stopPropagation()}
        onClickCapture={(event) => {
          // 结果行主按钮点击=跳会话并关闭；行内操作区（Menu/IconButton）已 stopPropagation 不冒泡
          const target = event.target as HTMLElement
          if (target.closest('button') && !target.closest('[aria-label]')) {
            closeSearchModal()
          }
        }}
      >
        <div className={styles.searchBar}>
          <span className={styles.searchIcon}><SearchIcon /></span>
          <input
            ref={inputRef}
            id="search-modal-input"
            name="search-modal-input"
            type="text"
            className={styles.searchInput}
            placeholder={t('siderSearchPlaceholder')}
            value={searchQuery}
            onChange={(event) => setSearchQuery(event.target.value)}
          />
          <span className={styles.divider} />
          <button type="button" className={styles.closeBtn} aria-label={t('accountClose')} onClick={closeSearchModal}>
            <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" aria-hidden>
              <line x1="5" y1="5" x2="19" y2="19" />
              <line x1="19" y1="5" x2="5" y2="19" />
            </svg>
          </button>
        </div>
        {searching && searchResults && searchResults.length === 0 ? (
          <div className={styles.resultsPanel}>
            <div className={styles.resultsEmpty}>{t('siderSearchEmpty')}</div>
          </div>
        ) : null}
        {searching && searchResults && searchResults.length > 0 ? (
          <div className={styles.resultsPanel}>
            {(searchResults ?? []).map((session) => (
              <SessionItem key={session.id} session={session} active={session.id === activeId} onDelete={() => setDeleting(session)} onPin={toggleSessionPin} />
            ))}
          </div>
        ) : null}
      </div>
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
    </div>
  )
}
