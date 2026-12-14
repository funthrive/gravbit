// 文档显示所选文件的大小、实测上传进度和上传后处理状态。
import { useTranslate } from '../../i18n/index.js'
import { formatSize } from '../../services/attachments.js'
import {
  cancelFileSplit,
  retryFileSplit,
  useFileSplit,
} from '../../services/chat/drafts.js'
import { Button } from '../base/Button.js'
import styles from './SplitFileStatus.module.css'

export const SplitFileStatus = ({ sessionId }: { sessionId: string | null }) => {
  const t = useTranslate()
  const task = useFileSplit((state) => state.task)
  const phase = useFileSplit((state) => state.phase)
  const stage = useFileSplit((state) => state.stage)
  const progress = useFileSplit((state) => state.progress)
  const error = useFileSplit((state) => state.error)
  if (!task || task.sessionId !== sessionId) {
    return null
  }
  const failed = phase === 'error'
  const percent =
    progress && progress.loaded > 0 && progress.total > 0
      ? Math.max(1, Math.floor((progress.loaded / progress.total) * 100))
      : null
  const stageText = failed
    ? ''
    : stage === 'splitting'
      ? t('uploadSplitSplitting')
      : percent !== null
        ? t('uploadSplitUploading', { percent })
        : t('uploadSplitUploadingPending')
  return (
    <div
      className={failed ? `${styles.status} ${styles.failed}` : styles.status}
      role={failed ? 'alert' : 'status'}
      data-shell="file-split-status"
    >
      {failed ? null : <span className={styles.spinner} aria-hidden="true" />}
      <div className={styles.content}>
        <div className={styles.name} title={task.file.name}>
          {task.file.name}
        </div>
        <div className={styles.meta}>
          {formatSize(task.file.size)}
          {stageText ? ` · ${stageText}` : ''}
        </div>
        {!failed && stage === 'uploading' && percent !== null ? (
          <div className={styles.progressTrack} aria-hidden="true">
            <span className={styles.progressFill} style={{ width: `${percent}%` }} />
          </div>
        ) : null}
        {failed ? (
          <div className={styles.hint}>
            {error ? t(error.key, error.params) : t('uploadSplitFailed')}
          </div>
        ) : null}
      </div>
      {failed ? (
        <div className={styles.actions}>
          <Button variant="outlined" size="s" onClick={cancelFileSplit}>
            {t('cancel')}
          </Button>
          <Button variant="primary" size="s" onClick={retryFileSplit}>
            {t('retry')}
          </Button>
        </div>
      ) : null}
    </div>
  )
}
