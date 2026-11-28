// W-3（令 #006 第 5 条）：首次使用导入教程（family 构建）。
// 触发=首次进入且本地无历史（localStorage 标记未决定 + sessions 空）→ 自动弹引导卡；
// 永久入口=设置 → 数据管理 → 导入历史（文案同款）。
// 三端统一文案（令 #005 第 6 条照录）：标题「从 DeepSeek 导入历史」+ 三步 + 7 天过期注。
import { useEffect, useState } from 'react'
import { useTranslate } from '../../i18n/index.js'
import { useChatStore } from '../../services/chat/store.js'
import { Button } from '../base/Button.js'
import { Modal } from '../base/Modal.js'
import styles from './ImportGuide.module.css'

const DISMISS_KEY = 'chat-demo:import-guide-dismissed'

const dismissed = (): boolean => {
  try {
    return localStorage.getItem(DISMISS_KEY) === '1'
  } catch {
    return false
  }
}

/** 首次引导：本地无历史且未关闭过时自动弹 */
export const FamilyImportGuide = () => {
  const t = useTranslate()
  const sessions = useChatStore((state) => state.sessions)
  const ready = useChatStore((state) => state.ready)
  const [open, setOpen] = useState(false)

  useEffect(() => {
    if (!ready || dismissed()) {
      return
    }
    if (sessions.length === 0) {
      setOpen(true)
    }
  }, [ready, sessions.length])

  if (!open) {
    return null
  }
  const close = () => {
    try {
      localStorage.setItem(DISMISS_KEY, '1')
    } catch {
      // 存储不可用时仅本会话内不再弹
    }
    setOpen(false)
  }
  return (
    <Modal
      title={t('importGuideTitle')}
      className={styles.guide}
      onClose={close}
      footer={
        <Button variant="primary" size="m" autoFocus onClick={close}>
          {t('importGuideClose')}
        </Button>
      }
    >
      <div className={styles.body}>
        <div className={styles.step}>
          <p className={styles.stepText}>{t('importGuideStep1')}</p>
        </div>
        <div className={styles.step}>
          <p className={styles.stepText}>{t(/* Web 版步骤②：链接导入请用 App（裁决 C） */ 'importGuideStep2Web')}</p>
        </div>
        <div className={styles.step}>
          <p className={styles.stepText}>{t('importGuideStep3')}</p>
        </div>
        <p className={styles.note}>{t('importGuideNote')}</p>
      </div>
    </Modal>
  )
}
