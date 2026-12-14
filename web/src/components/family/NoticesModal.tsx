// W-9（令 #024 / 契约 §6.6）：公告/更新说明一次性弹窗（圆角居中 16-20 + 标题 + 正文 + 「知道了」）。
// 多条排队一条一弹；「知道了」=ack 后不再弹（per-user 跨设备）。
import { useTranslate } from '../../i18n/index.js'
import { Button } from '../base/Button.js'
import { Modal } from '../base/Modal.js'
import { ackCurrentNotice, useNotices } from '../../services/family/notices.js'
import styles from './NoticesModal.module.css'

export const NoticesModal = () => {
  const t = useTranslate()
  const queue = useNotices((state) => state.queue)
  const notice = queue[0]
  if (!notice) {
    return null
  }
  return (
    <Modal
      title={notice.title}
      className={styles.noticeDialog}
      onClose={ackCurrentNotice}
      footer={
        <Button variant="primary" size="m" autoFocus onClick={ackCurrentNotice}>
          {t('noticeKnow')}
        </Button>
      }
    >
      <div className={styles.noticeBody}>{notice.body}</div>
      {queue.length > 1 ? <div className={styles.queueHint}>1 / {queue.length}</div> : null}
    </Modal>
  )
}
