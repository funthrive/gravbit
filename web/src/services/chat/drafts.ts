import { create } from 'zustand'
import type { TranslationMessage } from '../../i18n/index.js'
import { translate } from '../../i18n/index.js'
import { showToast } from '../../components/base/toastState.js'
import { createId } from '../../utils/id.js'
import {
  cancelUpload,
  isFileSplitCandidate,
  isImage,
  isLocalOnlyName,
  markChunking,
  markPreuploaded,
  MAX_COUNT,
  resolveMimeType,
  uploadAttachment,
  validateFiles,
  type UploadTask,
} from '../attachments.js'
import { isChunkableDoc, legacyHint, planDocumentChunks, type ChunkPlanResult } from '../chunking/index.js'
import { splitErrorText, splitLargeFile, type SplitPart, type SplitResult } from '../family/fileSplit.js'
import { getMode } from '../family/byok.js'
import type { FileAttachment, SplitFileSource } from './types.js'

export type DraftAttachment = {
  /** 本地标识，也是 IndexedDB 原件与上传任务的 key */
  id: string
  file: File
  isImage: boolean
  /** 服务端拆分 part：使用服务端 file_id，不再上传本地原件 */
  preuploaded?: boolean
  splitSource?: SplitFileSource
  name?: string
  size?: number
  mimeType?: string
}

export type Draft = { text: string; attachments: DraftAttachment[] }

export const EMPTY_DRAFT: Draft = { text: '', attachments: [] }

// 令 #063：草稿文本本地持久化（附件仍是本页内存对象，刷新后不保留）。
// 离线新对话只存在于草稿里，刷新/重开页面后文本仍在，联网即可继续发送。
const KEY_DRAFTS = 'chat-demo:drafts'
const DRAFT_NEW = '__new__'

const readPersistedDrafts = (): Map<string | null, Draft> => {
  const drafts = new Map<string | null, Draft>()
  try {
    const parsed: unknown = JSON.parse(localStorage.getItem(KEY_DRAFTS) ?? '{}')
    if (parsed && typeof parsed === 'object') {
      for (const [key, value] of Object.entries(parsed as Record<string, unknown>)) {
        if (typeof value === 'string' && value) {
          drafts.set(key === DRAFT_NEW ? null : key, { text: value, attachments: [] })
        }
      }
    }
  } catch {
    // 存储损坏按空草稿处理
  }
  return drafts
}

const persistDrafts = (drafts: Map<string | null, Draft>) => {
  try {
    const out: Record<string, string> = {}
    for (const [key, draft] of drafts) {
      if (draft.text) {
        out[key ?? DRAFT_NEW] = draft.text
      }
    }
    if (Object.keys(out).length === 0) {
      localStorage.removeItem(KEY_DRAFTS)
    } else {
      localStorage.setItem(KEY_DRAFTS, JSON.stringify(out))
    }
  } catch {
    // 存储不可用时仅内存生效
  }
}

/** 草稿独立于会话详情缓存；null 是新对话的草稿。文本持久化，附件仅本页内存。 */
export const useDrafts = create<{ drafts: Map<string | null, Draft> }>(() => ({
  drafts: readPersistedDrafts(),
}))

export const getDraft = (sessionId: string | null): Draft =>
  useDrafts.getState().drafts.get(sessionId) ?? EMPTY_DRAFT

const updateDraft = (sessionId: string | null, update: (draft: Draft) => Draft) =>
  useDrafts.setState((state) => {
    const draft = update(state.drafts.get(sessionId) ?? EMPTY_DRAFT)
    const drafts = new Map(state.drafts)
    if (draft.text || draft.attachments.length > 0) {
      drafts.set(sessionId, draft)
    } else {
      drafts.delete(sessionId)
    }
    persistDrafts(drafts)
    return { drafts }
  })

// —— #179 大文件静默拆分：>49MB 直接上传并由服务端拆分，输入框只显示进度；成功静默挂附件，失败可重试 ——
export type FileSplitPhase = 'splitting' | 'error'
export type FileSplitStage = 'uploading' | 'splitting'
type SplitTask = { file: File; sessionId: string | null; apiKey: string }
export const useFileSplit = create<{
  task: SplitTask | null
  queue: SplitTask[]
  phase: FileSplitPhase
  stage: FileSplitStage
  progress: { loaded: number; total: number } | null
  error: TranslationMessage | null
}>(() => ({
  task: null,
  queue: [],
  phase: 'splitting',
  stage: 'uploading',
  progress: null,
  error: null,
}))

const SPLIT_PART_MIME: Record<string, string> = {
  pdf: 'application/pdf',
  docx: 'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
  pptx: 'application/vnd.openxmlformats-officedocument.presentationml.presentation',
  txt: 'text/plain',
}

const splitPartAttachment = (part: SplitPart, splitSource: SplitFileSource): DraftAttachment => {
  const name = part.filename || 'part'
  const ext = name.includes('.') ? name.slice(name.lastIndexOf('.') + 1).toLowerCase() : ''
  const mimeType = SPLIT_PART_MIME[ext] ?? ''
  return {
    id: createId(),
    file: new File([], name, { type: mimeType }),
    isImage: false,
    preuploaded: true,
    splitSource,
    name,
    size: part.sizeBytes,
    mimeType,
  }
}

/** 成功后一次性挂载所有 part；不弹结果、不打断输入。 */
const attachSplitParts = (task: SplitTask, result: SplitResult): TranslationMessage | null => {
  const splitSource = { id: createId(), name: task.file.name, size: task.file.size }
  const attachments = result.parts.map((part) => splitPartAttachment(part, splitSource))
  if (getDraft(task.sessionId).attachments.length + attachments.length > MAX_COUNT) {
    return { key: 'uploadSplitTooMany', params: { count: MAX_COUNT } }
  }
  attachments.forEach((attachment, index) => {
    markPreuploaded(attachment.id, result.parts[index]!.fileId)
  })
  updateDraft(task.sessionId, (draft) => ({
    ...draft,
    attachments: [...draft.attachments, ...attachments],
  }))
  return null
}

async function runSplit(task: SplitTask) {
  try {
    const result = await splitLargeFile(task.file, {
      onProgress: (loaded, total) => {
        if (useFileSplit.getState().task !== task) {
          return
        }
        if (loaded >= total) {
          useFileSplit.setState({ stage: 'splitting', progress: null })
        } else {
          useFileSplit.setState({ progress: { loaded, total } })
        }
      },
      onUploadComplete: () => {
        if (useFileSplit.getState().task !== task) {
          return
        }
        useFileSplit.setState({ stage: 'splitting', progress: null })
      },
    })
    if (useFileSplit.getState().task !== task) {
      return
    }
    const tooMany = attachSplitParts(task, result)
    if (tooMany) {
      useFileSplit.setState({ phase: 'error', stage: 'splitting', progress: null, error: tooMany })
      return
    }
    finishSplit()
  } catch (error) {
    if (useFileSplit.getState().task !== task) {
      return
    }
    useFileSplit.setState({
      phase: 'error',
      stage: 'splitting',
      progress: null,
      error: splitErrorText(error),
    })
  }
}

function startNextSplit() {
  const state = useFileSplit.getState()
  if (state.task || state.queue.length === 0) {
    return
  }
  const [next, ...queue] = state.queue
  useFileSplit.setState({
    task: next,
    queue,
    phase: 'splitting',
    stage: 'uploading',
    progress: null,
    error: null,
  })
  void runSplit(next)
}

function finishSplit() {
  useFileSplit.setState({
    task: null,
    phase: 'splitting',
    stage: 'uploading',
    progress: null,
    error: null,
  })
  startNextSplit()
}

/** 排队一个 >49MB 文件并立即开始，不等用户确认。 */
export const requestFileSplit = (file: File, sessionId: string | null, apiKey: string) => {
  const task = { file, sessionId, apiKey }
  useFileSplit.setState((state) => ({ queue: [...state.queue, task] }))
  startNextSplit()
}

export const retryFileSplit = () => {
  const state = useFileSplit.getState()
  if (!state.task || state.phase !== 'error') {
    return
  }
  useFileSplit.setState({
    phase: 'splitting',
    stage: 'uploading',
    progress: null,
    error: null,
  })
  void runSplit(state.task)
}

export const cancelFileSplit = () => {
  if (useFileSplit.getState().phase === 'splitting') {
    return
  }
  finishSplit()
}

export const setDraftText = (sessionId: string | null, text: string) =>
  updateDraft(sessionId, (draft) => ({ ...draft, text }))

/** 新会话建立后把可见 composer 的草稿从 null 迁到会话 id（不丢手敲文本/附件）。 */
export const moveDraft = (from: string | null, to: string | null) => {
  if (from === to) {
    return
  }
  const source = getDraft(from)
  updateDraft(to, () => source)
  updateDraft(from, () => EMPTY_DRAFT)
}

/** 请求被服务端接受后，只移除本次发送的快照；用户在流式中新输入/新增的附件保留。 */
export const clearSentDraftItems = (sessionId: string | null, sent: Draft) => {
  const sentIds = new Set(sent.attachments.map((attachment) => attachment.id))
  updateDraft(sessionId, (draft) => {
    const current = draft.text
    const text =
      current.trim() === sent.text.trim()
        ? ''
        : sent.text && current.startsWith(sent.text)
          ? current.slice(sent.text.length).replace(/^\n+/, '')
          : current
    return {
      text,
      attachments: draft.attachments.filter((attachment) => !sentIds.has(attachment.id)),
    }
  })
}

/** 接受后的流失败：把本次发送的原文与附件恢复到同一会话 composer（保留用户新输入）。 */
export const restoreDraftItems = (sessionId: string | null, sent: Draft) => {
  updateDraft(sessionId, (draft) => {
    const existing = new Set(draft.attachments.map((attachment) => attachment.id))
    const text =
      sent.text && !draft.text.includes(sent.text)
        ? draft.text
          ? `${sent.text}\n${draft.text}`
          : sent.text
        : draft.text
    return {
      text,
      attachments: [
        ...sent.attachments.filter((attachment) => !existing.has(attachment.id)),
        ...draft.attachments,
      ],
    }
  })
}

const upload = (attachment: DraftAttachment, apiKey: string, sessionId: string | null) => {
  // 上传任务负责记录错误，输入框的附件卡片展示失败及重试入口。
  // 图片数用于预处理降档判定（≥15 张时单边上限 4096，CONTRACT.md §5.1）。
  const imageCount = getDraft(sessionId).attachments.filter((item) => item.isImage).length
  void uploadAttachment(
    apiKey,
    attachment.id,
    attachment.file,
    attachment.file.name,
    attachment.isImage,
    imageCount
  ).catch(() => {})
}

/** 超长输入自动转 txt 附件的阈值（字符数，严格大于才转） */
export const LONG_TEXT_LIMIT = 20000

const two = (value: number) => String(value).padStart(2, '0')
const longTextName = (now = new Date()) =>
  `长文本-${now.getFullYear()}${two(now.getMonth() + 1)}${two(now.getDate())}-${two(now.getHours())}${two(now.getMinutes())}.txt`

/**
 * 超长输入转 txt：直接生成单个 text/plain 附件并走现有上传队列，
 * 不进入文档分块（保留“长文本-时间.txt”单件与原始字数）。
 * 返回 id 供输入框监听上传失败并恢复原文。
 */
export const addLongTextAttachment = (
  sessionId: string | null,
  text: string,
  apiKey: string
): { id: string } | { error: TranslationMessage } => {
  const file = new File([text], longTextName(), { type: 'text/plain' })
  const error = validateFiles([file], getDraft(sessionId).attachments.length)
  if (error) {
    return { error }
  }
  const attachment: DraftAttachment = { id: createId(), file, isImage: false }
  updateDraft(sessionId, (draft) => ({
    ...draft,
    attachments: [...draft.attachments, attachment],
  }))
  upload(attachment, apiKey, sessionId)
  return { id: attachment.id }
}

/** 整批校验通过后才加入草稿并开始上传。 */
export const addDraftFiles = (
  sessionId: string | null,
  files: File[],
  apiKey: string
): TranslationMessage | null => {
  if (files.length === 0) {
    return null
  }
  const error = validateFiles(files, getDraft(sessionId).attachments.length, {
    allowSplit: true,
  })
  if (error) {
    return error
  }
  const splitFiles = files.filter(isFileSplitCandidate)
  const directFiles = files.filter((file) => !isFileSplitCandidate(file))
  // #229：BYOK 免登录无账号，服务端拆分不可用；直接提示需要账号，不发起 gate 请求
  if (splitFiles.length > 0 && __JINGLIAO_EDITION__ === 'family' && getMode() === 'byok') {
    return { key: 'uploadSplitNeedsAccount' }
  }
  // 老格式（.doc/.xls/.ppt）：无法可靠解析，提示转换后重试（文件仍加入走服务端解析，小文件可过）
  for (const file of directFiles) {
    const hint = legacyHint(file.name)
    if (hint) {
      showToast({ key: 'uploadLegacyFormat', params: { hint } })
      break
    }
  }
  const added = directFiles.map(
    (file): DraftAttachment => ({
      id: createId(),
      file,
      isImage: isImage(resolveMimeType(file)),
    })
  )
  const localOnlyCount = directFiles.filter((file) => isLocalOnlyName(file.name)).length
  if (localOnlyCount > 0) {
    showToast({ key: 'uploadLocalOnlySelected', params: { count: localOnlyCount } })
  }
  updateDraft(sessionId, (draft) => ({ ...draft, attachments: [...draft.attachments, ...added] }))
  added.forEach((attachment) => {
    if (!attachment.isImage && isChunkableDoc(attachment.file.name)) {
      // 文档可能超解析上限：先标"分块处理中"，异步规划后替换或回落原路径
      markChunking(attachment.id)
      void planDocumentChunks(attachment.file)
        .then((result) => {
          if (result.kind === 'none') {
            upload(attachment, apiKey, sessionId)
            return
          }
          replaceDraftAttachment(sessionId, attachment.id, result, apiKey)
        })
        .catch(() => upload(attachment, apiKey, sessionId))
      return
    }
    upload(attachment, apiKey, sessionId)
  })
  splitFiles.forEach((file) => requestFileSplit(file, sessionId, apiKey))
  return null
}

/** 分块/扫描件结果替换原文档附件：移除原附件（含其上传任务），加入新文件组并逐一开始上传 */
const replaceDraftAttachment = (
  sessionId: string | null,
  originalId: string,
  result: ChunkPlanResult,
  apiKey: string
) => {
  if (result.kind === 'none') {
    return
  }
  cancelUpload(originalId)
  const replacements: DraftAttachment[] = result.files.map((file) => ({
    id: createId(),
    file,
    isImage: result.kind === 'images',
  }))
  updateDraft(sessionId, (draft) => ({
    ...draft,
    attachments: draft.attachments.flatMap((item) =>
      item.id === originalId ? replacements : item
    ),
  }))
  if (result.kind === 'chunks') {
    showToast(translate('uploadChunked', { count: replacements.length }))
  } else {
    showToast(translate('uploadScannedImages', { count: replacements.length }))
  }
  replacements.forEach((attachment) => upload(attachment, apiKey, sessionId))
}

export const retryDraftAttachment = (
  sessionId: string | null,
  attachmentId: string,
  apiKey: string
) => {
  const attachment = getDraft(sessionId).attachments.find((item) => item.id === attachmentId)
  if (attachment) {
    upload(attachment, apiKey, sessionId)
  }
}

/** 发送按钮和实际提交共用规则：有内容，且全部附件已上传成功。 */
export const prepareDraftMessage = (draft: Draft, tasks: Record<string, UploadTask>) => {
  const text = draft.text.trim()
  if (!text && draft.attachments.length === 0) {
    return null
  }
  const files: (FileAttachment & { serverId: string; blob?: Blob })[] = []
  for (const attachment of draft.attachments) {
    const task = tasks[attachment.id]
    if (task?.status !== 'done' || !task.serverId) {
      return null
    }
    files.push({
      id: attachment.id,
      serverId: task.serverId,
      // W-4：长图切片各片 file_id（含首片）随消息持久化，发送时逐片构造 image 块
      ...(task.sliceServerIds ? { sliceServerIds: task.sliceServerIds } : {}),
      name: attachment.name ?? attachment.file.name,
      size: attachment.size ?? attachment.file.size,
      isImage: attachment.isImage,
      mimeType: attachment.mimeType ?? resolveMimeType(attachment.file),
      ...(attachment.splitSource ? { splitSource: attachment.splitSource } : {}),
      ...(task.localOnly ? { localOnly: true } : {}),
      // 服务端拆分 part 没有本地原件，发送后由同源 content 端点取回
      ...(attachment.preuploaded ? {} : { blob: attachment.file }),
    })
  }
  return { text, files }
}

export const removeDraftAttachment = (sessionId: string | null, attachmentId: string) => {
  const { attachments } = getDraft(sessionId)
  const attachment = attachments.find((item) => item.id === attachmentId)
  if (!attachment) {
    return
  }
  const sourceId = attachment.splitSource?.id
  const removed = new Set(
    attachments
      .filter((item) => item.id === attachmentId || (sourceId && item.splitSource?.id === sourceId))
      .map((item) => item.id)
  )
  removed.forEach(cancelUpload)
  updateDraft(sessionId, (draft) => ({
    ...draft,
    attachments: draft.attachments.filter((item) => !removed.has(item.id)),
  }))
}

/** 发送成功后原件与 serverId 已交给会话，保留上传完成态。 */
export const clearSentDraft = (sessionId: string | null) => {
  updateDraft(sessionId, () => EMPTY_DRAFT)
}

/** 删除会话或替换历史成功后，释放尚未发送的草稿及上传任务。 */
export const clearDraft = (sessionId: string | null) => {
  getDraft(sessionId).attachments.forEach((attachment) => cancelUpload(attachment.id))
  updateDraft(sessionId, () => EMPTY_DRAFT)
}

export const clearAllDrafts = () => {
  for (const draft of useDrafts.getState().drafts.values()) {
    draft.attachments.forEach((attachment) => cancelUpload(attachment.id))
  }
  useDrafts.setState({ drafts: new Map() })
  try {
    localStorage.removeItem(KEY_DRAFTS)
  } catch {
    // 忽略
  }
}
