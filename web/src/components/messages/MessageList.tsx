import { useCallback, useEffect, useLayoutEffect, useMemo, useRef, useState } from 'react'
import { useIsMobile } from '../../app/viewport.js'
import { useTranslate } from '../../i18n/index.js'
import { IconChevronDownOutline14 } from '../base/icons.js'
import { useTranscriptPosition } from './useTranscriptPosition.js'
import {
  buildMessageVersions,
  getVisibleMessages,
  type MessageVersions,
} from '../../services/chat/branches.js'
import { selectMessageVersion } from '../../services/chat/store.js'
import type { Session } from '../../services/chat/types.js'
import { isShareFork } from '../../services/family/conversationShareLink.js'
import { closeSearchPanel } from '../search/searchPanelState.js'
import { AssistantMessage } from './AssistantMessage.js'
import { MessageSelection } from './MessageSelection.js'
import { ScrollToBottomContext } from './scrollContext.js'
import { UserMessage } from './UserMessage.js'
import type { Message } from '../../services/chat/types.js'

/**
 * 会话共用可重试的附件上传失败入口，覆盖当前提问与历史消息中的附件。
 * 点击后按失败的回答重新补传附件并请求。
 */
const getUploadRetryId = (messages: Message[], streaming: boolean) => {
  const last = messages.at(-1)
  return !streaming &&
    last?.role === 'assistant' &&
    last.status === 'error' &&
    last.error?.kind === 'upload' &&
    last.error.retryable
    ? last.id
    : null
}
import styles from './MessageList.module.css'

const EMPTY_VERSIONS: MessageVersions = { ids: [], index: -1 }

const previousQuestion = (messages: Message[], index: number) => {
  for (let cursor = index - 1; cursor >= 0; cursor -= 1) {
    const message = messages[cursor]
    if (message.role === 'user') {
      return message.content
    }
  }
  return undefined
}

export const MessageList = ({
  session,
  streaming,
  footer,
}: {
  session: Session
  streaming: boolean
  footer: React.ReactNode
}) => {
  const isMobile = useIsMobile()
  const t = useTranslate()
  const scrollRef = useRef<HTMLDivElement>(null)
  const contentRef = useRef<HTMLDivElement>(null)
  const previous = useRef<{ sessionId: string; lastId?: string; streaming: boolean }>()
  const { showLatest, resume, pause, updateAnchor, requestEnd, finish } =
    useTranscriptPosition(scrollRef, contentRef, isMobile, streaming)
  const restoreScrollRef = useRef<{ messageId: string; top: number } | null>(null)
  const messages = getVisibleMessages(session)
  const [previousVersions, setPreviousVersions] = useState(() =>
    buildMessageVersions(session, new Map())
  )
  const versions = useMemo(
    () => buildMessageVersions(session, previousVersions),
    [session, previousVersions]
  )
  if (versions !== previousVersions) {
    setPreviousVersions(versions)
  }
  const lastMessageId = messages.at(-1)?.id
  // 切换版本后将选择器留在原位置，避免回答长短变化导致操作区跳出视口。
  useLayoutEffect(() => {
    const old = previous.current
    previous.current = { sessionId: session.id, lastId: lastMessageId, streaming }
    const anchor = restoreScrollRef.current
    const scroll = scrollRef.current
    if (anchor && scroll) {
      const switcher = scroll.querySelector<HTMLElement>(
        `[data-message-version="${CSS.escape(anchor.messageId)}"]`
      )
      if (switcher) {
        scroll.scrollTop += switcher.getBoundingClientRect().top - anchor.top
      }
      restoreScrollRef.current = null
      updateAnchor()
      return
    }
    if (!old || old.sessionId !== session.id || (streaming && old.lastId !== lastMessageId)) resume()
    else if (old.streaming && !streaming) finish()
  }, [session.id, lastMessageId, streaming, resume, finish, updateAnchor])

  useEffect(closeSearchPanel, [session.id, lastMessageId])

  const selectVersion = useCallback(
    (messageId: string, anchorTop: number) => {
      if (streaming) {
        return
      }
      restoreScrollRef.current = { messageId, top: anchorTop }
      pause()
      closeSearchPanel()
      selectMessageVersion(session.id, messageId)
    },
    [session.id, streaming, pause]
  )

  const lastIndex = messages.length - 1
  const uploadRetryId = getUploadRetryId(messages, streaming)
  return (
    <ScrollToBottomContext.Provider value={requestEnd}>
      <div
        ref={isMobile ? undefined : scrollRef}
        className={styles.container}
        tabIndex={isMobile ? undefined : 0}
        role={isMobile ? undefined : 'region'}
        aria-label={isMobile ? undefined : t('transcriptRegion')}
      >
        <div
          ref={isMobile ? scrollRef : undefined}
          className={styles.scroll}
          tabIndex={isMobile ? 0 : undefined}
          role={isMobile ? 'region' : undefined}
          aria-label={isMobile ? t('transcriptRegion') : undefined}
        >
          <div ref={contentRef} className={styles.column}>
            <MessageSelection session={session}>
              {messages.map((message, index) =>
              message.role === 'user' ? (
                <UserMessage
                  key={message.id}
                  sessionId={session.id}
                  message={message}
                  retryUploadId={uploadRetryId}
                  isFirst={index === 0}
                  isLast={index === lastIndex || index === lastIndex - 1}
                  busy={streaming}
                  versions={versions.get(message.id) ?? EMPTY_VERSIONS}
                  onSelectVersion={selectVersion}
                />
              ) : (
                <AssistantMessage
                  key={message.id}
                  sessionId={session.id}
                  message={message}
                  isLast={index === lastIndex}
                  streaming={streaming && index === lastIndex}
                  busy={streaming}
                  versions={versions.get(message.id) ?? EMPTY_VERSIONS}
                  onSelectVersion={selectVersion}
                  sessionTitle={session.title}
                  question={previousQuestion(messages, index)}
                  plainText={
                    __JINGLIAO_EDITION__ === 'family' &&
                    isShareFork(session.id) &&
                    session.messages[1]?.id === message.id
                  }
                />
              )
              )}
            </MessageSelection>
          </div>
        </div>
        <div className={styles.composerDock}>
          {showLatest && (
            <button
              type="button"
              className={styles.latest}
              aria-label={t('returnToLatest')}
              title={t('returnToLatest')}
              onClick={() => {
                scrollRef.current?.focus({ preventScroll: true })
                resume()
              }}
            >
              <IconChevronDownOutline14 />
              <span>{t('returnToLatest')}</span>
            </button>
          )}
          {footer}
        </div>
      </div>
    </ScrollToBottomContext.Provider>
  )
}
