import { openVoiceCall } from '../../services/speech/call.js'
import { CallWave } from './VoiceCall.js'
import clsx from 'clsx'
import { memo, useCallback, useEffect, useLayoutEffect, useRef } from 'react'
import {
  IconGlobeLanguageOutline14,
  IconPaperclipOutline16,
  IconSendOutline16,
  IconStopFill16,
  IconThinkOutline14,
} from '../base/icons.js'
import { setSearch, setThinking, useSettings } from '../../services/settings.js'
import { useIsMobile } from '../../app/viewport.js'
import { shellAttr } from '../../services/family/account.js'
import { sendMessage, stopReply, useChatStore } from '../../services/chat/store.js'
import {
  addDraftFiles,
  addLongTextAttachment,
  EMPTY_DRAFT,
  getDraft,
  LONG_TEXT_LIMIT,
  prepareDraftMessage,
  removeDraftAttachment,
  retryDraftAttachment,
  setDraftText,
  useDrafts,
  useFileSplit,
} from '../../services/chat/drafts.js'
import { stopReadAloud } from '../../services/speech/readAloud.js'
import { IconButton } from '../base/IconButton.js'
import { Tooltip } from '../base/Tooltip.js'
import { ensureApiKey } from '../settings/settingsDialogState.js'
import { DragMask, useFileDrop } from './DragMask.js'
import { showToast } from '../base/toastState.js'
import { ACCEPT, useUploads } from '../../services/attachments.js'
import { DraftAttachments } from './DraftAttachments.js'
import { SplitFileStatus } from './SplitFileStatus.js'
import { BusyNotice } from './BusyNotice.js'
import { useVoiceInput } from './useVoiceInput.js'
import { VoiceButton } from './VoiceButton.js'
import { Spectrum } from './Spectrum.js'
import { useTranslate } from '../../i18n/index.js'
import styles from './ChatInput.module.css'

/** 输入框：自适应高度的文本框 + 文件 + 深度思考与智能搜索开关 + 语音输入 + 发送 / 停止 */
export const ChatInput = memo(function ChatInput({ sessionId }: { sessionId: string | null }) {
  // 切换目标时释放录音、转写和 DOM 状态；文字与附件由草稿服务保留。
  return <Input key={sessionId === null ? 'new' : `session:${sessionId}`} sessionId={sessionId} />
})

const Input = ({ sessionId }: { sessionId: string | null }) => {
  const t = useTranslate()
  const draft = useDrafts((state) => state.drafts.get(sessionId) ?? EMPTY_DRAFT)
  const { text, attachments } = draft
  const setText = (value: string) => setDraftText(sessionId, value)
  const draftReady = useUploads((state) => prepareDraftMessage(draft, state.tasks) !== null)
  // 拆分任务（含排队）期间不允许发送，避免把尚未挂上的 part 漏掉。
  const splitBusy = useFileSplit(
    (state) =>
      state.task?.sessionId === sessionId ||
      state.queue.some((task) => task.sessionId === sessionId)
  )
  const streaming = useChatStore(
    (state) => sessionId !== null && Object.hasOwn(state.streaming, sessionId)
  )
  const thinking = useSettings((state) => state.thinking)
  const callLabel = useSettings((state) => state.locale === 'zh-CN' ? '语音通话' : 'Voice call')
  const importingHistory = useChatStore((state) => state.importingHistory)
  const isMobile = useIsMobile()
  const search = useSettings((state) => state.search)
  const fileInputRef = useRef<HTMLInputElement>(null)
  const textareaRef = useRef<HTMLTextAreaElement>(null)
  const togglesRef = useRef<HTMLDivElement>(null)
  const longTextConverting = useRef(false)
  const longTextSuppressed = useRef<string | null>(null)
  const longTextPending = useRef(
    new Map<string, { sessionId: string | null; text: string; failed: boolean }>()
  )

  // 超长 txt 上传失败：恢复原文（保留失败卡，可重试）；重试成功后移除恢复的原文，避免重复
  useEffect(
    () =>
      useUploads.subscribe((state) => {
        for (const [id, pending] of longTextPending.current) {
          const task = state.tasks[id]
          if (!task) {
            continue
          }
          if (task.status === 'done') {
            longTextPending.current.delete(id)
            if (pending.failed) {
              const current = getDraft(pending.sessionId).text
              if (current === pending.text) {
                setDraftText(pending.sessionId, '')
              } else if (current.startsWith(pending.text)) {
                setDraftText(pending.sessionId, current.slice(pending.text.length))
              }
            }
          } else if (task.status === 'error' && !pending.failed) {
            pending.failed = true
            const current = getDraft(pending.sessionId).text
            const restored = current ? `${pending.text}${current}` : pending.text
            longTextSuppressed.current = restored
            setDraftText(pending.sessionId, restored)
            showToast({ key: 'longTextUploadFailed' })
          }
        }
      }),
    []
  )

  useLayoutEffect(() => {
    const toggles = togglesRef.current
    if (!toggles) {
      return
    }

    const updateLabels = () => {
      toggles.classList.remove(styles.collapsedToggles)
      toggles.classList.toggle(styles.collapsedToggles, toggles.scrollWidth > toggles.clientWidth)
    }

    updateLabels()
    const observer = new ResizeObserver(updateLabels)
    observer.observe(toggles)
    return () => observer.disconnect()
  }, [t])

  /** 超过 20,000 字符：整段转单个 text/plain 附件，清空输入框 */
  const convertLongText = (value: string) => {
    if (longTextConverting.current) {
      return
    }
    if (longTextSuppressed.current && value.startsWith(longTextSuppressed.current)) {
      setText(value)
      return
    }
    if (!ensureApiKey()) {
      setText(value)
      return
    }
    longTextConverting.current = true
    try {
      const result = addLongTextAttachment(
        sessionId,
        value,
        useSettings.getState().apiKey ?? ''
      )
      if ('error' in result) {
        longTextSuppressed.current = value
        setText(value)
        showToast(result.error)
        return
      }
      longTextPending.current.set(result.id, { sessionId, text: value, failed: false })
      setText('')
      showToast({ key: 'longTextConverted', params: { count: value.length } })
    } finally {
      longTextConverting.current = false
    }
  }

  const changeText = (value: string) => {
    if (value.length > LONG_TEXT_LIMIT) {
      convertLongText(value)
      return
    }
    longTextSuppressed.current = null
    setText(value)
  }

  const acceptFiles = (files: File[]) => {
    if (files.length === 0 || useChatStore.getState().importingHistory || !ensureApiKey()) {
      return
    }
    const error = addDraftFiles(sessionId, files, useSettings.getState().apiKey ?? '')
    if (error) {
      showToast(error)
    }
  }
  const retryFile = useCallback(
    (id: string) => {
      if (!useChatStore.getState().importingHistory && ensureApiKey()) {
        retryDraftAttachment(sessionId, id, useSettings.getState().apiKey ?? '')
      }
    },
    [sessionId]
  )
  const removeFile = useCallback(
    (id: string) => {
      if (!useChatStore.getState().importingHistory) {
        const pending = longTextPending.current.get(id)
        if (pending) {
          longTextPending.current.delete(id)
          if (!pending.failed) {
            const current = getDraft(sessionId).text
            setDraftText(sessionId, current ? `${pending.text}${current}` : pending.text)
          }
        }
        removeDraftAttachment(sessionId, id)
      }
    },
    [sessionId]
  )
  const dragging = useFileDrop(acceptFiles)

  /** 转写结果插入到光标处，并把光标移到插入内容之后 */
  const voice = useVoiceInput((transcript) => {
    const textarea = textareaRef.current
    const current = getDraft(sessionId).text
    const start = textarea?.selectionStart ?? current.length
    const end = textarea?.selectionEnd ?? current.length
    setText(current.slice(0, start) + transcript + current.slice(end))
    requestAnimationFrame(() => {
      textarea?.focus({ preventScroll: true })
      textarea?.setSelectionRange(start + transcript.length, start + transcript.length)
    })
  })

  // 欢迎页导入后会话 ID 不变，不能依赖卸载取消语音；订阅开始事件也覆盖快速完成的导入。
  const cancelVoice = voice.cancel
  useEffect(
    () =>
      useChatStore.subscribe((state, previous) => {
        if (state.importingHistory && !previous.importingHistory) {
          cancelVoice()
        }
      }),
    [cancelVoice]
  )

  // 移动端录音时用频谱替代输入框内容
  const recording = voice.status === 'recording'

  // 排队、上传中或上传失败的附件都留在输入框，全部上传成功后才能发送
  const canSend =
    !importingHistory && !streaming && voice.status === 'idle' && draftReady && !splitBusy

  const send = () => {
    if (
      splitBusy ||
      useChatStore.getState().importingHistory ||
      voice.status !== 'idle' ||
      !prepareDraftMessage(getDraft(sessionId), useUploads.getState().tasks)
    ) {
      return
    }
    // 文本与上传完成态由提交动作读取最新快照，不使用上一次渲染的草稿。
    if (!ensureApiKey() || !sendMessage(sessionId)) {
      return
    }
    stopReadAloud()
    if (isMobile) {
      textareaRef.current?.blur()
    } else {
      textareaRef.current?.focus()
    }
  }

  return (
    <div className={styles.composerArea}>
      {/* 令 #089：拥挤提示改为从输入框上沿推出的小浮窗（绝对定位，不占布局） */}
      <BusyNotice />
      <div
        className={clsx(styles.wrapper, sessionId === null ? styles.home : styles.session)}
        {...shellAttr('composer')}
        onClick={(event) => {
          if (event.target === event.currentTarget) {
            textareaRef.current?.focus({ preventScroll: true })
          }
        }}
      >
        <SplitFileStatus sessionId={sessionId} />
        <DraftAttachments items={attachments} onRetry={retryFile} onRemove={removeFile} />
      <div className={styles.textareaWrapper}>
        <textarea
          ref={textareaRef}
          id="chat-composer"
          name="chat-composer"
          className={clsx(styles.textarea, recording && isMobile && styles.textareaHidden)}
          placeholder={t('chatInputPlaceholderChat')}
          rows={2}
          // 移动端不自动聚焦，避免一打开就弹出键盘
          autoFocus={!isMobile}
          disabled={importingHistory}
          value={text}
          onChange={(event) => changeText(event.target.value)}
          onMouseDown={(event) => {
            // 首次点击时手动聚焦，避免 Safari 把整个页面滚到输入框位置。
            if (isMobile && event.button === 0 && document.activeElement !== event.currentTarget) {
              event.preventDefault()
              event.currentTarget.focus({ preventScroll: true })
            }
          }}
          onKeyDown={(event) => {
            if (event.key === 'Enter' && !event.shiftKey && !event.nativeEvent.isComposing && event.nativeEvent.keyCode !== 229) {
              event.preventDefault()
              send()
            }
          }}
          onPaste={(event) => {
            const files = Array.from(event.clipboardData.files)
            if (files.length > 0) {
              event.preventDefault()
              acceptFiles(files)
              return
            }
            const pasted = event.clipboardData.getData('text')
            if (!pasted) {
              return
            }
            const start = event.currentTarget.selectionStart ?? text.length
            const end = event.currentTarget.selectionEnd ?? text.length
            const next = `${text.slice(0, start)}${pasted}${text.slice(end)}`
            // 粘贴前拦截：100k 不进入 textarea 布局；替换选区后超限也按整段转附件
            if (pasted.length > LONG_TEXT_LIMIT || next.length > LONG_TEXT_LIMIT) {
              event.preventDefault()
              convertLongText(next)
            }
          }}
        />
        {recording && isMobile ? <Spectrum getAnalyser={voice.getAnalyser} /> : null}
        <div className={styles.mirror} aria-hidden>
          {`${text}\n`}
        </div>
      </div>
      <div className={styles.functionRow}>
        {/* 深度思考 / 智能搜索开关，tooltip 在按钮上方 */}
        <div ref={togglesRef} className={styles.toggles}>
          <Tooltip content={t('deactivatedThinkTooltip')}>
            <button
              type="button"
              className={clsx(styles.toggle, thinking && styles.selected)}
              aria-label={t('thinkingSwitch')}
              aria-pressed={thinking}
              onClick={() => setThinking(!thinking)}
            >
              <IconThinkOutline14 />
              <span className={styles.toggleLabel}>{t('thinkingSwitch')}</span>
            </button>
          </Tooltip>
          <Tooltip content={t('deactivatedSearchTooltip')}>
            <button
              type="button"
              className={clsx(styles.toggle, search && styles.selected)}
              aria-label={t('search')}
              aria-pressed={search}
              onClick={() => setSearch(!search)}
            >
              <IconGlobeLanguageOutline14 />
              <span className={styles.toggleLabel}>{t('search')}</span>
            </button>
          </Tooltip>

        </div>
        <div className={styles.right}>
          <VoiceButton
            status={voice.status}
            disabled={!voice.available}
            seconds={voice.seconds}
            onClick={() => {
              if (
                voice.status !== 'idle' ||
                (!useChatStore.getState().importingHistory && ensureApiKey())
              ) {
                void voice.toggle()
              }
            }}
          />
          <IconButton
            size="m"
            tone="primary"
            icon={<IconPaperclipOutline16 />}
            tooltip={t('uploadFile')}
            disabled={importingHistory}
            onClick={() => ensureApiKey() && fileInputRef.current?.click()}
          />
          <input
            ref={fileInputRef}
            id="chat-file-input"
            name="chat-file-input"
            type="file"
            multiple
            hidden
            accept={ACCEPT}
            onChange={(event) => {
              acceptFiles(Array.from(event.target.files ?? []))
              event.target.value = ''
            }}
          />
          {streaming && sessionId ? (
            <button
              type="button"
              className={styles.sendButton}
              aria-label={t('chatInputStopButtonTooltip')}
              onClick={() => {
                stopReadAloud()
                stopReply(sessionId)
              }}
            >
              <IconStopFill16 />
            </button>
          ) : !text && attachments.length === 0 && voice.status === 'idle' && !splitBusy ? (
            <Tooltip content={callLabel}>
              <button type="button" className={styles.sendButton} aria-label={callLabel}
                disabled={importingHistory || !voice.available}
                onClick={() => {
                  if (ensureApiKey()) {
                    textareaRef.current?.blur()
                    openVoiceCall(sessionId)
                  }
                }}>
                <CallWave />
              </button>
            </Tooltip>
          ) : (
            <button
              type="button"
              className={clsx(styles.sendButton, !canSend && styles.disabled)}
              aria-label={t('send')}
              aria-disabled={!canSend}
              onClick={send}
            >
              <IconSendOutline16 />
            </button>
          )}
        </div>
      </div>
      {dragging ? <DragMask /> : null}
      </div>
    </div>
  )
}
