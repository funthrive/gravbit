import { useEffect, useRef, useState } from 'react'
import { createPortal } from 'react-dom'
import { useTranslate } from '../../i18n/index.js'
import { Button } from '../base/Button.js'
import { IconCloseOutline16 } from '../base/icons.js'
import { showToast } from '../base/toastState.js'
import { exportShareDocument } from '../../services/share/exportShareCard.js'
import { ShareCard } from './ShareCard.js'
import { useShareStore } from './shareCardState.js'
import styles from './SharePreview.module.css'

export const SharePreview = () => {
  const shareDocument = useShareStore((state) => state.document)
  const close = useShareStore((state) => state.close)
  const t = useTranslate()
  const panelRef = useRef<HTMLDivElement>(null)
  const closeRef = useRef<HTMLButtonElement>(null)
  const restoreFocusRef = useRef<HTMLElement | null>(null)
  const [busy, setBusy] = useState<'save' | 'share' | null>(null)

  useEffect(() => {
    if (!shareDocument) {
      return
    }
    restoreFocusRef.current = document.activeElement instanceof HTMLElement ? document.activeElement : null
    const previousOverflow = document.body.style.overflow
    document.body.style.overflow = 'hidden'
    closeRef.current?.focus()
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key === 'Escape' && !busy) {
        event.preventDefault()
        close()
        return
      }
      if (event.key !== 'Tab') {
        return
      }
      const focusable = panelRef.current?.querySelectorAll<HTMLElement>(
        'button:not(:disabled), [href], [tabindex]:not([tabindex="-1"])'
      )
      if (!focusable?.length) {
        return
      }
      const first = focusable[0]
      const last = focusable[focusable.length - 1]
      if (event.shiftKey && document.activeElement === first) {
        event.preventDefault()
        last.focus()
      } else if (!event.shiftKey && document.activeElement === last) {
        event.preventDefault()
        first.focus()
      }
    }
    document.addEventListener('keydown', onKeyDown)
    return () => {
      document.body.style.overflow = previousOverflow
      document.removeEventListener('keydown', onKeyDown)
      restoreFocusRef.current?.focus()
    }
  }, [shareDocument, close, busy])

  if (!shareDocument) {
    return null
  }

  const run = async (action: 'save' | 'share') => {
    setBusy(action)
    try {
      await exportShareDocument(shareDocument, action)
    } catch {
      showToast({ key: 'shareExportFailed', type: 'error' })
    } finally {
      setBusy(null)
    }
  }

  return createPortal(
    <div
      className={styles.overlay}
      onPointerDown={(event) => {
        if (event.target === event.currentTarget && !busy) {
          close()
        }
      }}
    >
      <div
        ref={panelRef}
        className={styles.panel}
        role="dialog"
        aria-modal="true"
        aria-labelledby="share-preview-title"
      >
        <header className={styles.header}>
          <div className={styles.titleWrap}>
            <h1 id="share-preview-title">{shareDocument.title}</h1>
            <span>{t('shareLocalOnly')}</span>
          </div>
          <button
            ref={closeRef}
            type="button"
            className={styles.close}
            aria-label={t('close')}
            disabled={busy !== null}
            onClick={close}
          >
            <IconCloseOutline16 />
          </button>
        </header>
        <div className={styles.scroll} data-share-preview-scroll>
          <div className={styles.cardWrap}>
            <ShareCard document={shareDocument} />
          </div>
        </div>
        <footer className={styles.footer}>
          <Button
            variant="outlined"
            disabled={busy !== null}
            onClick={() => void run('share')}
          >
            {busy === 'share' ? t('shareGenerating') : t('share')}
          </Button>
          <Button
            variant="primary"
            disabled={busy !== null}
            onClick={() => void run('save')}
          >
            {busy === 'save' ? t('shareGenerating') : t('shareSaveImage')}
          </Button>
        </footer>
      </div>
    </div>,
    document.body
  )
}
