// W-13（令 #040）：引用角标来源面板——点击正文角标打开，显示标题/站点/URL/摘要，可继续打开原文。
import { create } from 'zustand'
import { useTranslate } from '../../i18n/index.js'
import type { Source } from '../../services/chat/view.js'
import { Button } from '../base/Button.js'
import { Modal } from '../base/Modal.js'
import styles from './CitationPanel.module.css'

export const useCitationPanel = create<{ source: Source | null }>(() => ({ source: null }))

export const openCitationPanel = (source: Source): void => {
  useCitationPanel.setState({ source })
}

export const CitationPanel = () => {
  const t = useTranslate()
  const source = useCitationPanel((state) => state.source)
  if (!source) {
    return null
  }
  const close = () => useCitationPanel.setState({ source: null })
  const openOriginal = () => {
    window.open(source.url, '_blank', 'noopener,noreferrer')
  }
  return (
    <Modal
      title={source.title || source.siteName}
      className={styles.panel}
      onClose={close}
      footer={
        <>
          <Button variant="outlined" size="m" onClick={close}>
            {t('accountClose')}
          </Button>
          <Button variant="primary" size="m" onClick={openOriginal}>
            {t('citationOpenOriginal')}
          </Button>
        </>
      }
    >
      <div className={styles.body}>
        <div className={styles.meta}>
          <span className={styles.index}>{source.index}</span>
          <span className={styles.site}>{source.siteName}</span>
          {source.publishedAt ? <span className={styles.date}>{source.publishedAt.slice(0, 10)}</span> : null}
        </div>
        <a className={styles.url} href={source.url} target="_blank" rel="noreferrer">
          {source.url}
        </a>
        {source.snippet ? <p className={styles.snippet}>{source.snippet}</p> : null}
      </div>
    </Modal>
  )
}
