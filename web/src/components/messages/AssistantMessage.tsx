import { useTranslate } from '../../i18n/index.js'
import clsx from 'clsx'
import { memo } from 'react'
import { IconRefreshOutline16, IconShareOutline16, IconWarningOutline16 } from '../base/icons.js'
import { describeReply } from '../../services/chat/describe.js'
import { canContinueReply } from '../../services/chat/reply.js'
import { getTotalThinkingSeconds } from '../../services/chat/view.js'
import { continueReply, regenerateReply } from '../../services/chat/store.js'
import { stopReadAloud } from '../../services/speech/readAloud.js'
import type { AssistantMessage as AssistantMessageType } from '../../services/chat/types.js'
import { ensureApiKey, openSettings } from '../settings/settingsDialogState.js'
import { IconButton } from '../base/IconButton.js'
import { Button } from '../base/Button.js'
import { Markdown } from '../markdown/Markdown.js'
import { useShareStore } from '../share/shareCardState.js'
import { SiteThumbnails } from '../search/SiteLogo.js'
import { toggleSearchPanel, useSearchPanel } from '../search/searchPanelState.js'
import { ReadAloudButton } from './ReadAloudButton.js'
import { CopyButton } from './CopyButton.js'
import { ReplyArea } from './ReplyArea.js'
import { useReplyView } from './useReplyView.js'
import {
  BranchSwitcher,
  type MessageVersions,
  type SelectMessageVersion,
} from './BranchSwitcher.js'
import styles from './AssistantMessage.module.css'

const TOP_UP_URL = 'https://platform.deepseek.com/top_up'

export const AssistantMessage = memo(function AssistantMessage({
  sessionId,
  message,
  isLast,
  streaming,
  busy,
  versions,
  onSelectVersion,
  sessionTitle,
  question,
  plainText,
}: {
  sessionId: string
  message: AssistantMessageType
  isLast: boolean
  streaming: boolean
  busy: boolean
  versions: MessageVersions
  onSelectVersion: SelectMessageVersion
  sessionTitle: string
  question?: string
  plainText?: boolean
}) {
  const t = useTranslate()
  const openShare = useShareStore((state) => state.open)
  const view = useReplyView(message, streaming)
  const panelEntry = useSearchPanel((state) => state.entry)
  // P0（令 #117）：错误条必须常驻并可重试；繁忙浮层不再替代消息内错误条
  const notice = streaming ? null : describeReply(message)
  // 安全拒绝：已下发的思考与正文按协议丢弃，只显示模板答复。
  const refused = message.stopReason === 'refusal'
  const answer = refused ? null : view.answer
  const textSteps = refused ? [] : view.steps.filter((step) => step.type === 'text')
  const responseText = [
    ...textSteps.map((step) => step.text),
    answer?.text,
    notice?.presentation === 'response' ? notice.text : null,
  ]
    .filter(Boolean)
    .join('\n\n')
  const shareMarkdown = [
    ...textSteps.map((step) => step.markdown),
    answer?.markdown,
    notice?.presentation === 'response' ? notice.text : null,
  ]
    .filter(Boolean)
    .join('\n\n')
  const copyText = responseText || notice?.text
  const shareReply = () => {
    if (!shareMarkdown) {
      return
    }
    const thinkingSeconds = getTotalThinkingSeconds(view.steps, Date.now()) ?? undefined
    window.getSelection()?.removeAllRanges()
    openShare({
      kind: 'reply',
      title: sessionTitle || t('untitledChat'),
      question,
      markdown: shareMarkdown,
      thinkingSeconds,
      sources: view.sources.map((source) => ({ ...source })),
    })
  }
  const waiting = streaming && view.steps.length === 0 && !view.answer && !message.thinking
  const summaryEntry = `${message.id}-summary`
  return (
    <div
      className={styles.message}
      data-message-root
      data-message-id={message.id}
      data-message-role="assistant"
    >
      {refused ? null : (
        <ReplyArea
          message={message}
          view={view}
          streaming={streaming}
          hasResponse={!!responseText}
        />
      )}
      {answer && plainText ? (
        <div className={clsx(styles.plainText, 'ds-assistant-message-main-content')}>
          {answer.text}
        </div>
      ) : answer ? (
        <Markdown
          className="ds-assistant-message-main-content"
          content={answer.markdown}
          loading={streaming}
          cacheKey={message.id}
          disableLink={false}
          sources={view.sources}
        />
      ) : null}
      {/* W-1 C 批：提示条（导入的官方 CONTENT_RISK/TIP 片段），仅展示不进上下文 */}
      {refused
        ? null
        : view.notices.map((item, index) => (
            <div
              key={`${message.id}-notice-${index}`}
              className={clsx(
                styles.notice,
                styles.noticeBar,
                item.style === 'WARNING' && styles.noticeWarning,
                item.style === 'CAUTION' && styles.noticeDanger
              )}
            >
              <IconWarningOutline16 />
              <span>{item.text}</span>
            </div>
          ))}
      {waiting ? (
        <div className={styles.waiting}>
          {[0, 1, 2].map((index) => (
            <span key={index} className={styles.waitingDot} />
          ))}
        </div>
      ) : null}
      {notice?.presentation === 'response' ? (
        <Markdown
          className="ds-assistant-message-main-content"
          content={notice.text}
          loading={false}
          cacheKey={`${message.id}-template`}
          disableLink={false}
        />
      ) : notice ? (
        <div className={styles.notice}>
          <IconWarningOutline16 />
          <span>
            {notice.text}
            {notice.action === 'apiKey' ? (
              <>
                {' '}
                <button
                  type="button"
                  className={styles.noticeAction}
                  onClick={() => openSettings('data')}
                >
                  {t('changeApiKey')}
                </button>
              </>
            ) : null}
            {notice.action === 'topUp' ? (
              __JINGLIAO_EDITION__ === 'family' ? (
                <>
                  {' '}
                  {/* Gravbit family：充值=设置里的用户页兑换码，不去上游平台 */}
                  <button
                    type="button"
                    className={styles.noticeAction}
                    onClick={() => openSettings('account')}
                  >
                    {t('topUp')}
                  </button>
                </>
              ) : (
                <>
                  {' '}
                  <a
                    className={styles.noticeAction}
                    href={TOP_UP_URL}
                    target="_blank"
                    rel="noreferrer"
                  >
                    {t('topUp')}
                  </a>
                </>
              )
            ) : null}
            {notice.action === 'retry' ? (
              <button
                type="button"
                className={styles.noticeAction}
                onClick={() => {
                  if (!ensureApiKey()) return
                  stopReadAloud()
                  regenerateReply(sessionId, message.id)
                }}
              >
                {t('replyRetryAction')}
              </button>
            ) : null}
          </span>
        </div>
      ) : null}
      {!streaming && !refused && view.searchResults.length > 0 ? (
        <div
          className={clsx(styles.summary, panelEntry === summaryEntry && styles.summaryActive)}
          data-selection-exclude
          onClick={() => toggleSearchPanel(summaryEntry, view.searchResults)}
        >
          <SiteThumbnails sources={view.searchResults} />
          <span>
            {t(
              view.searchResults.length === 1 ? 'messageSearchSummary' : 'messageSearchSummaries',
              { count: view.searchResults.length }
            )}
          </span>
        </div>
      ) : null}
      {__JINGLIAO_EDITION__ === 'family' ? (
        // Gravbit family：每条 AI 回复尾部小字标识（流式/停止/重新生成后始终显示）
        <div className={styles.aiDisclaimer}>{t('aiDisclaimer')}</div>
      ) : null}
      {streaming ? null : (
        <div className={styles.bottom} data-selection-exclude>
          <BranchSwitcher versions={versions} disabled={busy} onSelect={onSelectVersion} />
          {message.status === 'stopped' ? (
            <span className={styles.stoppedNote}>{t('messageStopped')}</span>
          ) : null}
          <div className={clsx(styles.actions, isLast && styles.alwaysShow)}>
            {copyText ? <CopyButton text={copyText} /> : null}
            {responseText && !refused ? (
              <ReadAloudButton messageId={message.id} text={responseText} />
            ) : null}
            {responseText && !refused ? (
              <IconButton
                icon={<IconShareOutline16 />}
                tooltip={t('share')}
                tooltipPlacement="bottom"
                disabled={busy}
                onClick={shareReply}
              />
            ) : null}
            <IconButton
              icon={<IconRefreshOutline16 />}
              tooltip={t('regenerate')}
              tooltipPlacement="bottom"
              disabled={busy || refused}
              onClick={() => {
                if (!ensureApiKey()) return
                stopReadAloud()
                regenerateReply(sessionId, message.id)
              }}
            />
          </div>
          {isLast && canContinueReply(message) ? (
            <Button
              variant="outlined"
              size="s"
              className={styles.continueButton}
              disabled={busy}
              onClick={() => {
                if (!ensureApiKey()) return
                stopReadAloud()
                continueReply(sessionId, message.id)
              }}
            >
              {t('continueGenerating')}
            </Button>
          ) : null}
        </div>
      )}
    </div>
  )
})
