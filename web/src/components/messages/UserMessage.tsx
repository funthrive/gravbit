import { useTranslate } from '../../i18n/index.js'
import clsx from 'clsx'
import { memo, useLayoutEffect, useRef, useState } from 'react'
import { useIsMobile } from '../../app/viewport.js'
import { IconChevronDownOutline14, IconEditOutline16 } from '../base/icons.js'
import { getFileViewType, isImage } from '../../services/attachments.js'
import { editMessage, retryUpload } from '../../services/chat/store.js'
import { stopReadAloud } from '../../services/speech/readAloud.js'
import { visibleAttachments, type UserMessage as UserMessageType } from '../../services/chat/types.js'
import { Button } from '../base/Button.js'
import { IconButton } from '../base/IconButton.js'
import { FileCard } from '../files/FileCard.js'
import { ensureApiKey } from '../settings/settingsDialogState.js'
import {
  BranchSwitcher,
  type MessageVersions,
  type SelectMessageVersion,
} from './BranchSwitcher.js'
import { MessageFile } from './MessageFile.js'
import { CopyButton } from './CopyButton.js'
import styles from './UserMessage.module.css'

/** 用户消息文字折叠：默认 8 行；展开态按消息 id 在当前页面内保持 */
const COLLAPSED_USER_LINES = 8
const USER_LINE_HEIGHT = 24
const COLLAPSED_USER_HEIGHT = COLLAPSED_USER_LINES * USER_LINE_HEIGHT
const expandedUserMessages = new Set<string>()

const CollapsibleUserText = ({ messageId, text }: { messageId: string; text: string }) => {
  const t = useTranslate()
  const textRef = useRef<HTMLDivElement>(null)
  const [expanded, setExpanded] = useState(() => expandedUserMessages.has(messageId))
  const [contentHeight, setContentHeight] = useState(0)
  const [measured, setMeasured] = useState(false)

  useLayoutEffect(() => {
    const element = textRef.current
    if (!element) {
      return
    }
    const measure = () => {
      setContentHeight(element.scrollHeight)
      setMeasured(true)
    }
    measure()
    const observer = new ResizeObserver(measure)
    observer.observe(element)
    return () => observer.disconnect()
  }, [text])

  const overflowing = contentHeight > COLLAPSED_USER_HEIGHT + 1
  const maxHeight = !measured
    ? COLLAPSED_USER_HEIGHT
    : !overflowing
      ? undefined
      : expanded
        ? contentHeight
        : COLLAPSED_USER_HEIGHT
  const toggle = () => {
    setExpanded((current) => {
      const next = !current
      if (next) {
        expandedUserMessages.add(messageId)
      } else {
        expandedUserMessages.delete(messageId)
      }
      return next
    })
  }
  return (
    <div className={styles.bubble}>
      <div
        ref={textRef}
        className={styles.bubbleText}
        data-selection-text
        style={{
          maxHeight,
          overflow: maxHeight === undefined ? undefined : 'hidden',
        }}
      >
        {text}
      </div>
      {overflowing && !expanded ? <div className={styles.bubbleFade} aria-hidden /> : null}
      {overflowing ? (
        <button
          type="button"
          className={styles.expandToggle}
          aria-label={t(expanded ? 'collapseLongMessage' : 'expandLongMessage')}
          aria-expanded={expanded}
          title={t(expanded ? 'collapseLongMessage' : 'expandLongMessage')}
          onMouseDown={(event) => event.preventDefault()}
          onClick={toggle}
        >
          <span className={clsx(styles.chevron, expanded && styles.chevronUp)}>
            <IconChevronDownOutline14 />
          </span>
        </button>
      ) : null}
    </div>
  )
}

export const UserMessage = memo(function UserMessage({
  sessionId,
  message,
  retryUploadId,
  isFirst,
  isLast,
  busy,
  versions,
  onSelectVersion,
}: {
  sessionId: string
  message: UserMessageType
  /** 回答因补传附件失败可重试时为该回答 id */
  retryUploadId: string | null
  isFirst: boolean
  isLast: boolean
  busy: boolean
  versions: MessageVersions
  onSelectVersion: SelectMessageVersion
}) {
  const t = useTranslate()
  const [editing, setEditing] = useState(false)
  const [draft, setDraft] = useState(message.content)
  const textareaRef = useRef<HTMLTextAreaElement>(null)
  const isMobile = useIsMobile()
  const canSend = !busy && (draft.trim() !== '' || message.files.length > 0)

  useLayoutEffect(() => {
    const textarea = textareaRef.current
    if (editing && textarea) {
      textarea.style.height = 'auto'
      textarea.style.height = `${Math.min(textarea.scrollHeight, 202)}px`
    }
  }, [editing, draft])

  const sendEdit = () => {
    if (canSend && ensureApiKey() && editMessage(sessionId, message.id, draft.trim())) {
      stopReadAloud()
      setEditing(false)
    }
  }

  return (
    <div
      className={clsx(styles.container, isFirst && styles.isFirst)}
      data-message-root
      data-message-id={message.id}
      data-message-role="user"
    >
      {message.files.length > 0 ? (
        <div
          className={clsx(
            styles.files,
            message.files.some((file) => !isImage(getFileViewType(file.name))) &&
              styles.filesWithDocuments
          )}
        >
          {visibleAttachments(message.files).map((file) =>
            file.splitSource ? (
              <FileCard key={file.id} name={file.splitSource.name} size={file.splitSource.size} />
            ) : (
              <MessageFile
                key={file.id}
                file={file}
                onRetry={retryUploadId ? () => retryUpload(sessionId, retryUploadId) : null}
              />
            )
          )}
        </div>
      ) : null}
      {editing ? (
        <div className={styles.editor}>
          <textarea
            ref={textareaRef}
            className={styles.textarea}
            aria-label={t('editMessage')}
            autoFocus
            rows={1}
            value={draft}
            disabled={busy}
            onChange={(event) => setDraft(event.target.value)}
            onKeyDown={(event) => {
              if (event.nativeEvent.isComposing || event.nativeEvent.keyCode === 229) {
                return
              }
              if (event.key === 'Escape') {
                setEditing(false)
              } else if (event.key === 'Enter' && !event.shiftKey && !event.ctrlKey && !isMobile) {
                event.preventDefault()
                sendEdit()
              }
            }}
          />
          <div className={styles.editorActions}>
            <Button size="s" variant="outlined" onClick={() => setEditing(false)}>
              {t('cancel')}
            </Button>
            <Button size="s" disabled={!canSend} onClick={sendEdit}>
              {t('send')}
            </Button>
          </div>
        </div>
      ) : (
        <>
          {message.content ? (
            <CollapsibleUserText messageId={message.id} text={message.content} />
          ) : null}
          <div className={styles.bottom} data-selection-exclude>
            <div className={clsx(styles.actions, isLast && styles.alwaysShow)}>
              {message.content ? <CopyButton text={message.content} /> : null}
              <IconButton
                icon={<IconEditOutline16 />}
                tooltip={t('editMessage')}
                tooltipPlacement="bottom"
                disabled={busy}
                onClick={() => {
                  setDraft(message.content)
                  setEditing(true)
                }}
              />
            </div>
            <BranchSwitcher versions={versions} disabled={busy} onSelect={onSelectVersion} />
          </div>
        </>
      )}
    </div>
  )
})
