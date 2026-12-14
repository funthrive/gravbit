import clsx from 'clsx'
import { memo, useEffect, useReducer } from 'react'
import { useTranslate } from '../../i18n/index.js'
import { useUploads, type UploadTask } from '../../services/attachments.js'
import type { DraftAttachment } from '../../services/chat/drafts.js'
import { visibleAttachments } from '../../services/chat/types.js'
import { IconCloseFill14, IconRefreshOutline16 } from '../base/icons.js'
import { Tooltip } from '../base/Tooltip.js'
import { FileCard } from '../files/FileCard.js'
import { useFileView } from '../files/useFileView.js'
import styles from './ChatInput.module.css'

const UPLOADING: UploadTask = {
  status: 'uploading',
  startedAt: Date.now(),
  phase: 'uploading',
}

/** 列表只随草稿附件变化更新；每张卡片独立订阅自己的上传状态。 */
export const DraftAttachments = memo(function DraftAttachments({
  items,
  onRetry,
  onRemove,
}: {
  items: DraftAttachment[]
  onRetry: (id: string) => void
  onRemove: (id: string) => void
}) {
  if (items.length === 0) {
    return null
  }
  return (
    <div className={styles.attachments}>
      {visibleAttachments(items).map((item) =>
        item.splitSource ? (
          <FileCard
            key={item.id}
            name={item.splitSource.name}
            size={item.splitSource.size}
            onRemove={() => onRemove(item.id)}
          />
        ) : (
          <AttachmentItem
            key={item.id}
            item={item}
            onRetry={() => onRetry(item.id)}
            onRemove={() => onRemove(item.id)}
          />
        )
      )}
    </div>
  )
})

/** 输入框里的文件：图片显示缩略图，其余显示文件卡片 */
const AttachmentItem = ({
  item,
  onRetry,
  onRemove,
}: {
  item: DraftAttachment
  onRetry: () => void
  onRemove: () => void
}) => {
  const t = useTranslate()
  const task = useUploads((state) => state.tasks[item.id] ?? UPLOADING)
  const { image, url, link } = useFileView(
    item.file,
    item.name ?? item.file.name,
    task.status === 'done' ? task.serverId : undefined
  )
  const status = task.status
  // 上传中每秒刷新一次，卡片显示已耗时（大图在低速网络下可达分钟级，契约 §5.1）
  const [, tick] = useReducer((count: number) => count + 1, 0)
  useEffect(() => {
    if (status !== 'uploading') {
      return
    }
    const timer = setInterval(tick, 1000)
    return () => clearInterval(timer)
  }, [status])
  const elapsed =
    status === 'uploading' && 'startedAt' in task
      ? Math.max(1, Math.round((Date.now() - task.startedAt) / 1000))
      : 0
  const error = task.status === 'error' ? t(task.error.key, task.error.params) : undefined
  const progress =
    task.status === 'uploading' && task.progress && task.progress.total > 0
      ? Math.min(100, Math.round((task.progress.loaded / task.progress.total) * 100))
      : undefined
  // 过大、格式不支持等重试无效的失败只提示原因，需删除后再发送
  const retry = task.status === 'error' && task.retryable ? onRetry : undefined
  const failed = status === 'error'
  const retryLabel = t('uploadRetry', { message: error ?? t('uploadFileStatusFailed') })
  // 「上传失败」只显示重试图标，其余原因写在图片上：可重试时在图标下方，不可重试时贴底
  const showReason = failed && error !== undefined && error !== t('uploadFileStatusFailed')
  const preview = url ? <img src={url} alt={item.file.name} /> : null
  return image && url !== null ? (
    <div
      className={clsx(styles.attachment, failed && styles.attachmentFailed)}
      title={error ?? item.file.name}
    >
      {link && status === 'done' ? <a {...link}>{preview}</a> : preview}
      {status === 'uploading' ? (
        <div className={styles.uploading}>
          <span className={styles.uploadingElapsed}>
            {task.phase === 'chunking'
              ? t('uploadChunking')
              : task.phase === 'preparing'
                ? t('uploadPreparing')
                : t('uploadUploadingElapsed', { seconds: elapsed })}
          </span>
        </div>
      ) : null}
      {failed && retry ? (
        <Tooltip content={retryLabel}>
          <button type="button" className={styles.failed} aria-label={retryLabel} onClick={retry}>
            <IconRefreshOutline16 />
            {showReason ? <span className={styles.failedReason}>{error}</span> : null}
          </button>
        </Tooltip>
      ) : null}
      {failed && !retry ? (
        <div className={clsx(styles.failed, styles.failedStatic)} aria-label={error}>
          {showReason ? <span className={styles.failedReason}>{error}</span> : null}
        </div>
      ) : null}
      <button
        type="button"
        className={clsx(styles.remove, failed && !retry && styles.invalidRemove)}
        aria-label={t('delete')}
        onClick={onRemove}
      >
        <IconCloseFill14 />
      </button>
    </div>
  ) : (
    <FileCard
      name={item.name ?? item.file.name}
      size={item.size ?? item.file.size}
      mimeType={item.mimeType ?? item.file.type}
      note={task.status === 'done' && task.localOnly ? t('attachmentLocalOnly') : undefined}
      status={status}
      progress={progress}
      link={link}
      error={error}
      onRetry={retry}
      onRemove={onRemove}
    />
  )
}
