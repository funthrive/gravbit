import clsx from 'clsx'
import type { AnchorHTMLAttributes, ReactNode } from 'react'
import { useTranslate } from '../../i18n/index.js'
import { formatSize, getExtension } from '../../services/attachments.js'
import { IconCloseFill14, IconRefreshOutline16 } from '../base/icons.js'
import { FileIcon } from './FileIcon.js'
import styles from './FileCard.module.css'

/**
 * 文档文件卡片：图标 + 文件名 + 「扩展名 大小」或状态文案。
 * 输入框内失败时描边和说明标红；可重试时显示刷新图标，不可重试时常显红色删除按钮。
 * 消息里的不可重试文件保留普通边框和状态说明。
 */
export const FileCard = ({
  name,
  size,
  mimeType,
  note,
  status = 'done',
  progress,
  error,
  onRetry,
  onRemove,
  link,
}: {
  name: string
  size: number
  mimeType?: string
  /** 例如仅存储、模型不解析 */
  note?: string
  status?: 'uploading' | 'done' | 'error'
  /** 文档上传百分比（0–100）；图片不使用 FileCard */
  progress?: number
  error?: string
  onRetry?: () => void
  onRemove?: () => void
  link?: AnchorHTMLAttributes<HTMLAnchorElement>
}) => {
  const t = useTranslate()
  const ext = getExtension(name)
  let icon: ReactNode = <FileIcon ext={ext} />
  // 无后缀不伪造 .bin：有真实 MIME 就显示 MIME，否则只显示大小
  let description = [ext || mimeType, formatSize(size)].filter(Boolean).join(' ')
  if (status === 'uploading') {
    icon = <span className={styles.spinner} />
    const meta = [ext || mimeType, formatSize(size)].filter(Boolean).join(' · ')
    description =
      progress === undefined ? meta : `${meta} · ${Math.max(0, Math.min(100, Math.round(progress)))}%`
  } else if (status === 'error') {
    // 不可重试（过大、格式不支持）时保留文件图标并显示原因
    if (onRetry) {
      icon = <IconRefreshOutline16 />
    }
    description = error ?? t('uploadFileStatusFailed')
  }
  const onClick = status === 'error' ? onRetry : undefined
  const fileLink = status === 'done' ? link : undefined
  return (
    <div
      className={clsx(
        styles.card,
        onRemove && styles.editable,
        status === 'error' && (onRemove || onRetry) && styles.failed,
        (onClick || fileLink) && styles.clickable
      )}
      title={
        status === 'error'
          ? onRetry
            ? t('uploadRetry', { message: description })
            : description
          : [name, mimeType].filter(Boolean).join(' · ')
      }
      onClick={onClick}
    >
      <div className={clsx(styles.icon, status === 'error' && onRetry && styles.retry)}>{icon}</div>
      <div className={styles.content}>
        <div className={styles.caption}>{name}</div>
        <div className={styles.subCaption}>{description}</div>
        {note ? <div className={styles.note}>{note}</div> : null}
      </div>
      {fileLink && <a {...fileLink} aria-label={name} />}
      {onRemove ? (
        <button
          type="button"
          className={clsx(styles.remove, status === 'error' && !onRetry && styles.invalidRemove)}
          aria-label={t('delete')}
          onClick={(event) => {
            event.stopPropagation()
            onRemove()
          }}
        >
          <IconCloseFill14 />
        </button>
      ) : null}
    </div>
  )
}
