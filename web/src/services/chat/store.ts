import { create } from 'zustand'
import type { MessageUsage } from '../api/types.js'
import { addUsage } from './usageLedger.js'
import { createId } from '../../utils/id.js'
import { ApiError, request, streamMessage } from '../api/client.js'
import { getMode } from '../family/byok.js'
import type { ChatModel, CreateMessageRequest } from '../api/types.js'
import { extractFileIds, getFileErrorCode, isRetryableApiError } from '../api/errors.js'
import { cancelUpload, describeUploadError, uploadAttachment, useUploads } from '../attachments.js'
import { useSettings } from '../settings.js'
import { appendBranch, getVisibleMessages, normalizeSession, selectVersion } from './branches.js'
import * as db from './db.js'
import {
  clearAllDrafts,
  clearDraft,
  clearSentDraftItems,
  getDraft,
  moveDraft,
  prepareDraftMessage,
  restoreDraftItems,
  type Draft,
} from './drafts.js'
import { getSessionVersion, isSyncV2, setSessionVersion } from './syncSignals.js'
import { clearBusyNotice, notifyBusyError, showBusyNotice } from './busyNotice.js'
import { translate } from '../../i18n/index.js'
import { createLatestReminder } from './latestReminder.js'
import { getPublicModels, getSelectedPublicModel, resolveRequestModel } from '../family/meta.js'
import {
  appendBlockText,
  applyEvent,
  canContinueReply,
  getContextRounds,
  settleInterruptedSession,
  settleReply,
  toRequestMessages,
} from './reply.js'
import {
  toSessionSummary,
  type AssistantMessage,
  type FileAttachment,
  type Message,
  type Session,
  type SessionSummary,
  type UserMessage,
} from './types.js'

/** deepseek-flash 同时支持深度思考与图片输入 */
const MODEL: ChatModel = 'deepseek-flash'
/** 所有生成请求统一携带的助手身份说明；Gravbit family 构建用中性身份，模型不自称 DeepSeek（统括品牌口径） */
const SYSTEM_PROMPT =
  __JINGLIAO_EDITION__ === 'family'
    ? '你是 Gravbit 助手，由 Gravbit 提供服务。'
    : '该助手为DeepSeek，由深度求索公司创造。'
/** 保留最近打开的详情；当前会话、生成中及尚未成功保存的会话不淘汰。 */
const SESSION_CACHE_LIMIT = 5
/** 安全审核固定开启，所有请求都走扩展模式 */
const SAFETY_CHECK = { level: 'high' } as const
/** 服务端判定 file_id 失效后，重新补传并重发的最多次数（不含首次请求） */
const FILE_RETRY_LIMIT = 2
/** 退避基数，第 n 次重试等待 2^n 倍；连续失败达到上限就放弃，把原始报错展示出来 */
const FILE_RETRY_BASE_DELAY = 1000

/** 阅读链接始终开启，智能搜索开关控制是否另行声明搜索工具（含边想边搜）。 */
const serverTools = (search: boolean): CreateMessageRequest['tools'] => {
  const tools: CreateMessageRequest['tools'] = [
    { type: 'deepseek_read_url', name: 'deepseek_read_url' },
  ]
  if (search) {
    tools.push({ type: 'deepseek_web_search', name: 'deepseek_web_search' })
  }
  return tools
}

/** 允许自动补标题的请求；手动重命名后取消本轮标题写入，包含主动清空标题的情况。 */
const titleRequests = new Set<AbortController>()

type ChatState = {
  ready: boolean
  initError: boolean
  /** 历史导入或全部删除期间锁定交互，提交成功前仍展示原有记录。 */
  importingHistory: boolean
  /** 仅列表元数据，按 updatedAt 降序；流式消息更新不会改变此数组。 */
  sessions: SessionSummary[]
  sessionCache: Record<string, Session>
  sessionLoadErrors: Record<string, boolean>
  sessionSaveErrors: Record<string, boolean>
  /** null 表示新对话（欢迎页） */
  activeId: string | null
  /** 正在生成回复的会话 */
  streaming: Record<string, AbortController>
  /** 会话搜索：查询词与命中结果（null=未在搜索态） */
  searchQuery: string
  searchResults: SessionSummary[] | null
}

export const useChatStore = create<ChatState>(() => ({
  ready: false,
  initError: false,
  importingHistory: false,
  searchQuery: '',
  searchResults: null,
  sessions: [],
  sessionCache: {},
  sessionLoadErrors: {},
  sessionSaveErrors: {},
  activeId: null,
  streaming: {},
}))

const { getState: get, setState: set } = useChatStore

const sortSessions = (sessions: SessionSummary[]) =>
  [...sessions].sort((a, b) => b.updatedAt - a.updatedAt)

const getSession = (id: string) => {
  const cache = get().sessionCache
  return Object.hasOwn(cache, id) ? cache[id] : undefined
}

const getStreamController = (id: string) => {
  const streams = get().streaming
  return Object.hasOwn(streams, id) ? streams[id] : undefined
}

/** #141：平台模式下先让 gate 显式中止续跑流；BYOK 直连官方不需要。 */
const requestServerStop = (sessionId: string) => {
  if (__JINGLIAO_EDITION__ !== 'family' || getMode() !== 'platform') {
    return
  }
  void request('/api/v1/chat/stop', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ session_id: sessionId }),
  }).catch(() => undefined)
}

const sameSummary = (a: SessionSummary, b: SessionSummary) =>
  a.title === b.title && a.createdAt === b.createdAt && a.updatedAt === b.updatedAt

const sessionAccess = new Map<string, number>()
const unsavedSessions = new Set<string>()
/** 保存失败时保留原件，重试成功后才释放。 */
const pendingFiles = new Map<string, db.StoredFile[]>()
const deletingSessions = new Set<string>()
const deletionTasks = new Set<Promise<boolean>>()
const streamFlushes = new Map<string, () => void>()
let accessSequence = 0
let historyEpoch = 0
let initTask: Promise<void> | undefined
const sessionLoads = new Map<string, { promise: Promise<void> }>()

const touchSession = (id: string) => sessionAccess.set(id, ++accessSequence)

const trimSessionCache = () => {
  const state = get()
  const ids = Object.keys(state.sessionCache)
  if (ids.length <= SESSION_CACHE_LIMIT) {
    return
  }
  const removable = ids
    .filter(
      (id) =>
        id !== state.activeId &&
        !Object.hasOwn(state.streaming, id) &&
        !unsavedSessions.has(id) &&
        !deletingSessions.has(id)
    )
    .sort((a, b) => (sessionAccess.get(a) ?? 0) - (sessionAccess.get(b) ?? 0))
  const evicted = new Set(removable.slice(0, ids.length - SESSION_CACHE_LIMIT))
  for (const id of evicted) {
    sessionAccess.delete(id)
  }
  if (evicted.size > 0) {
    set({
      sessionCache: Object.fromEntries(
        Object.entries(state.sessionCache).filter(([id]) => !evicted.has(id))
      ),
    })
  }
}

const updateSession = (id: string, update: (session: Session) => Session) =>
  set((state) => {
    const previous = Object.hasOwn(state.sessionCache, id) ? state.sessionCache[id] : undefined
    if (!previous) {
      return state
    }
    const session = update(previous)
    if (session === previous) {
      return state
    }
    return {
      sessionCache: { ...state.sessionCache, [id]: session },
      sessions: sameSummary(previous, session)
        ? state.sessions
        : sortSessions(
            state.sessions.map((summary) =>
              summary.id === id ? toSessionSummary(session) : summary
            )
          ),
    }
  })

const updateReply = (sessionId: string, reply: AssistantMessage) =>
  updateSession(sessionId, (session) => ({
    ...session,
    messages: session.messages.map((message) =>
      message.id === reply.id
        ? { ...reply, parentId: message.parentId, selectedChildId: message.selectedChildId }
        : message
    ),
  }))

const persist = (sessionId: string, force = false) => {
  const session = getSession(sessionId)
  if (session) {
    unsavedSessions.add(sessionId)
    if (deletingSessions.has(sessionId)) {
      return
    }
    const epoch = historyEpoch
    const files = pendingFiles.get(sessionId)
    void (async () => {
      // P0-3（令 #054）：乐观校验——同步可能已把更新内容写库；库比内存新时不覆盖，改用库版本刷新缓存。
      // 流式增量/收尾 force：内存里的半条回复是唯一副本，不能被旧库版本丢弃。
      const stored = await db.loadSession(sessionId)
      // 令 #136 W3：await 期间可能已删除会话或清空/导入历史；save 前按 epoch+deleting 复查，防止已删会话复活。
      if (epoch !== historyEpoch || deletingSessions.has(sessionId) || !getSession(sessionId)) {
        return
      }
      if (!force && stored && stored.updatedAt > session.updatedAt) {
        if (Object.hasOwn(get().sessionCache, sessionId)) {
          set((state) => ({ sessionCache: { ...state.sessionCache, [sessionId]: stored } }))
        }
        unsavedSessions.delete(sessionId)
        return
      }
      return db.saveSession(session, files)
    })()
      .then(() => {
        if (epoch !== historyEpoch || deletingSessions.has(sessionId) || !getSession(sessionId)) {
          return
        }
        if (pendingFiles.get(sessionId) === files) {
          pendingFiles.delete(sessionId)
        }
        if (getSession(sessionId) === session) {
          unsavedSessions.delete(sessionId)
          set((state) => ({
            sessionSaveErrors: Object.fromEntries(
              Object.entries(state.sessionSaveErrors).filter(([id]) => id !== sessionId)
            ),
          }))
          trimSessionCache()
        }
      })
      .catch((error: unknown) => {
        db.reportStorageError('save session')(error)
        if (epoch === historyEpoch && getSession(sessionId)) {
          set((state) => ({
            sessionSaveErrors: { ...state.sessionSaveErrors, [sessionId]: true },
          }))
        }
      })
  }
}

export const retrySaveSessions = () => {
  if (!get().importingHistory) {
    unsavedSessions.forEach((id) => persist(id))
  }
}

/** 离开前先合并尚未绘制的增量；隐藏期间浏览器可能暂停动画帧。 */
export const bindChatPersistence = () => {
  const save = () => {
    if (get().importingHistory) {
      return
    }
    for (const [id, flush] of streamFlushes) {
      flush()
      // 半条回复只存在内存：强制落库，避免乐观校验因 sync 的 updatedAt 更新而丢弃
      persist(id, true)
    }
    for (const id of unsavedSessions) {
      if (!streamFlushes.has(id)) {
        persist(id)
      }
    }
  }
  const onVisibilityChange = () => {
    if (document.visibilityState === 'hidden') {
      save()
    }
  }
  document.addEventListener('visibilitychange', onVisibilityChange)
  window.addEventListener('pagehide', save)
  return () => {
    document.removeEventListener('visibilitychange', onVisibilityChange)
    window.removeEventListener('pagehide', save)
  }
}

/** 按当前开关创建回复：深度思考对应 thinking，智能搜索控制 deepseek_web_search。 */
const createReply = (): AssistantMessage => {
  const { thinking, search } = useSettings.getState()
  return {
    id: createId(),
    role: 'assistant',
    createdAt: Date.now(),
    // P1-5（令 #054）：记录用户实际选择的模型（family=公开 id；main=设置模型），不再固定 flash
    model: (__JINGLIAO_EDITION__ === 'family'
      ? getSelectedPublicModel()
      : (useSettings.getState().model ?? MODEL)) as ChatModel,
    thinking,
    search,
    prefix: true,
    status: 'pending',
    blocks: [],
  }
}

export const initChat = (): Promise<void> => {
  if (get().ready) {
    return Promise.resolve()
  }
  if (initTask) {
    return initTask
  }
  const epoch = historyEpoch
  set({ initError: false })
  initTask = (async () => {
    try {
      const summaries = await db.loadSessionSummaries()
      if (epoch === historyEpoch) {
        set({ ready: true, sessions: sortSessions(summaries) })
      }
    } catch (error) {
      if (epoch === historyEpoch) {
        set({ initError: true })
        db.reportStorageError('read local sessions')(error)
      }
    } finally {
      if (epoch === historyEpoch) {
        initTask = undefined
      }
    }
  })()
  return initTask
}

/** 同一会话合并并发读取；切换只改变 activeId，旧请求不会把界面切回去。 */
const ensureSessionLoaded = (id: string | null | undefined): Promise<void> => {
  if (!id || getSession(id)) {
    return Promise.resolve()
  }
  const pending = sessionLoads.get(id)
  if (pending) {
    return pending.promise
  }
  const epoch = historyEpoch
  set((state) => ({ sessionLoadErrors: { ...state.sessionLoadErrors, [id]: false } }))
  const load = { promise: Promise.resolve() }
  sessionLoads.set(id, load)
  load.promise = (async () => {
    try {
      const stored = await db.loadSession(id)
      if (epoch !== historyEpoch || sessionLoads.get(id) !== load) {
        return
      }
      const summary = get().sessions.find((session) => session.id === id)
      if (!summary) {
        return
      }
      if (!stored) {
        throw new Error(`Session ${id} is missing from local storage`)
      }
      const settled = settleInterruptedSession(normalizeSession(stored))
      // 读取期间可能已在列表重命名，保留最新元数据，不能让旧读取覆盖它。
      const session = sameSummary(settled, summary) ? settled : { ...settled, ...summary }
      touchSession(id)
      set((state) => ({ sessionCache: { ...state.sessionCache, [id]: session } }))
      if (session !== stored) {
        persist(id)
      }
      trimSessionCache()
    } catch (error) {
      if (epoch === historyEpoch && sessionLoads.get(id) === load) {
        set((state) => ({ sessionLoadErrors: { ...state.sessionLoadErrors, [id]: true } }))
        db.reportStorageError('read session')(error)
      }
    } finally {
      if (sessionLoads.get(id) === load) {
        sessionLoads.delete(id)
      }
    }
  })()
  return load.promise
}

export const loadSessionForShare = async (id: string): Promise<Session> => {
  await ensureSessionLoaded(id)
  const session = get().sessionCache[id]
  if (!session) {
    throw new Error(`Session ${id} is unavailable`)
  }
  return session
}

/** 等所有回复的收尾（落盘）完成 */
const waitForIdle = (sessionId?: string) =>
  new Promise<void>((resolve) => {
    const isIdle = (state: ChatState) =>
      sessionId === undefined
        ? Object.keys(state.streaming).length === 0
        : !Object.hasOwn(state.streaming, sessionId)
    if (isIdle(get())) {
      resolve()
      return
    }
    const unsubscribe = useChatStore.subscribe((state) => {
      if (isIdle(state)) {
        unsubscribe()
        resolve()
      }
    })
  })

/**
 * 替换历史对话：先写入暂存，成功后原子替换旧记录；写入为空即删除全部会话与附件。
 * 期间停止生成并禁止修改会话；失败时清除暂存，保留原有记录。
 */
export const replaceHistory = async (write: () => Promise<void>): Promise<number> => {
  if (get().importingHistory) {
    throw new Error('History replacement is already in progress')
  }
  set({ importingHistory: true })
  try {
    for (const [id, controller] of Object.entries(get().streaming)) {
      requestServerStop(id)
      controller.abort()
    }
    // 已开始的单条删除先同步到内存，避免本次替换失败后列表残留已被删除的记录。
    await Promise.all(deletionTasks)
    historyEpoch += 1
    initTask = undefined
    sessionLoads.clear()
    await waitForIdle()
    await db.clearStaging()
    let summaries: SessionSummary[]
    try {
      await write()
      summaries = await db.commitStaging()
    } catch (error) {
      await db.clearStaging().catch(db.reportStorageError('clear unfinished history replacement'))
      throw error
    }
    sessionAccess.clear()
    unsavedSessions.clear()
    pendingFiles.clear()
    clearAllDrafts()
    set({
      ready: true,
      initError: false,
      sessions: sortSessions(summaries),
      sessionCache: {},
      sessionLoadErrors: {},
      sessionSaveErrors: {},
      activeId: null,
    })
    return summaries.length
  } finally {
    set({ importingHistory: false })
    retrySaveSessions()
    const { activeId, ready } = get()
    // 替换失败时恢复被取消的详情读取，原有记录继续可用。
    if (activeId !== null) {
      void ensureSessionLoaded(activeId)
    } else if (!ready) {
      void initChat()
    }
  }
}

/**
 * W-3（令 #006）：合并导入历史——与 replaceHistory 同门禁（暂停生成/禁改会话/清缓存），
 * 但 write 内部逐会话 upsert（merge 非覆盖）；完成后重读摘要刷新列表，不清空现有会话。
 */
export const mergeIntoHistory = async <T>(
  write: () => Promise<T>,
  assertCurrent?: () => void,
): Promise<T> => {
  assertCurrent?.()
  if (get().importingHistory) {
    throw new Error('History replacement is already in progress')
  }
  set({ importingHistory: true })
  try {
    for (const [id, controller] of Object.entries(get().streaming)) {
      requestServerStop(id)
      controller.abort()
    }
    await Promise.all(deletionTasks)
    historyEpoch += 1
    initTask = undefined
    sessionLoads.clear()
    await waitForIdle()
    assertCurrent?.()
    const result = await write()
    sessionAccess.clear()
    unsavedSessions.clear()
    pendingFiles.clear()
    const summaries = await db.loadSessionSummaries()
    assertCurrent?.()
    set({
      ready: true,
      initError: false,
      sessions: sortSessions(summaries),
      sessionCache: {},
      sessionLoadErrors: {},
      sessionSaveErrors: {},
    })
    return result
  } finally {
    set({ importingHistory: false })
    retrySaveSessions()
    const { activeId } = get()
    if (activeId !== null) {
      void ensureSessionLoaded(activeId)
    }
  }
}

export const newChat = () => {
  if (!get().importingHistory) {
    // W-17：新建会话清除拥挤提示
    clearBusyNotice()
    set({ activeId: null })
    trimSessionCache()
  }
}

export const selectSession = (id: string | null | undefined) => {
  if (!id) {
    return
  }
  if (!get().importingHistory && get().sessions.some((session) => session.id === id)) {
    // W-17：切换会话清除拥挤提示
    clearBusyNotice()
    touchSession(id)
    set({ activeId: id })
    void ensureSessionLoaded(id).then(() => {
      // #141：打开“停止/关标签”留下的半条回答时，主动拉一次服务端正文；
      // 若 gate 已续跑完成，applyConversation 只补后缀并保留本地思考/搜索/引用。
      if (!isSyncV2()) return
      const session = getSession(id)
      const last = session?.messages[session.messages.length - 1]
      if (last?.role === 'assistant' && last.status === 'stopped') {
        void import('./syncRemote.js')
          .then((sync) => sync.pullConversationNow(id))
          .catch(() => undefined)
      }
    })
    trimSessionCache()
  }
}

export const addAndOpenSession = async (session: Session): Promise<boolean> => {
  const epoch = historyEpoch
  if (get().importingHistory || deletingSessions.has(session.id)) {
    throw new Error('Chat history is changing')
  }
  const saved = await db.addSessionIfAbsent(session)
  if (epoch !== historyEpoch || get().importingHistory || deletingSessions.has(session.id)) {
    throw new Error('Chat history changed')
  }
  if (!get().sessions.some(({ id }) => id === saved.id)) {
    set((state) => ({ sessions: sortSessions([...state.sessions, toSessionSummary(saved)]) }))
  }
  selectSession(saved.id)
  return saved === session
}

export const renameSession = (id: string, title: string) => {
  if (get().importingHistory || deletingSessions.has(id)) {
    return
  }
  const controller = getStreamController(id)
  if (controller) {
    titleRequests.delete(controller)
  }
  if (getSession(id)) {
    // 令 #063：元数据变更也要推进 updatedAt，否则 push-chunk 会被服务端按旧时间跳过
    updateSession(id, (session) => ({ ...session, title, updatedAt: Date.now() }))
    persist(id)
  } else {
    set((state) => ({
      sessions: state.sessions.map((session) =>
        session.id === id ? { ...session, title } : session
      ),
    }))
    void db.renameSession(id, title).catch(db.reportStorageError('rename session'))
  }
  // 令 #063：重命名=元数据变更，v2 下主动上传（先拉齐云端内容再盖元数据）
  void import('./syncRemote.js')
    .then((sync) => sync.pushSessionMeta(id, { title }))
    .catch(() => undefined)
}

/** 置顶/取消置顶会话（侧栏"置顶"分组）。 */
export const toggleSessionPin = (id: string) => {
  const current = get().sessions.find((session) => session.id === id)
  const nextPinned = !current?.pinned
  set((state) => ({
    sessions: state.sessions.map((session) =>
      session.id === id ? { ...session, pinned: nextPinned } : session
    ),
  }))
  if (getSession(id)) {
    updateSession(id, (session) =>
      nextPinned
        ? { ...session, pinned: true, updatedAt: Date.now() }
        : { ...session, pinned: false, updatedAt: Date.now() }
    )
    persist(id)
  } else {
    void db.setSessionPinned(id, nextPinned).catch(db.reportStorageError('pin session'))
  }
  // 令 #063：置顶=元数据变更，v2 下主动上传
  void import('./syncRemote.js')
    .then((sync) => sync.pushSessionMeta(id, { pinned: nextPinned }))
    .catch(() => undefined)
}

/**
 * 令 #063：把元数据（标题/置顶）重新套到会话上。
 * 同步侧「先拉齐云端再上传元数据」时，拉取会用云端快照替换缓存，这里负责把本地元数据盖回去。
 */
export const applySessionMeta = (
  id: string,
  meta: { title?: string; pinned?: boolean }
): void => {
  if (get().importingHistory || deletingSessions.has(id) || !getSession(id)) {
    return
  }
  updateSession(id, (session) => ({
    ...session,
    ...(meta.title !== undefined ? { title: meta.title } : {}),
    ...(meta.pinned !== undefined ? { pinned: meta.pinned } : {}),
    updatedAt: Date.now(),
  }))
  persist(id)
}

/** 会话正文匹配文本：提问 + 所有回答的文本块（思考/工具结果不参与）。 */
const sessionSearchText = (session: Session): string => {
  const parts: string[] = []
  for (const message of session.messages) {
    if (message.role === 'user') {
      if (message.content) {
        parts.push(message.content)
      }
    } else {
      for (const block of message.blocks) {
        if (block.type === 'text' && block.text) {
          parts.push(block.text)
        }
      }
    }
  }
  return parts.join('\n').toLowerCase()
}

let searchToken = 0
/**
 * 会话搜索（标题+内容，IndexedDB 本地检索）：标题命中即时返回；
 * 正文逐会话加载补齐（每批 16 个，增量刷新结果）；清空查询退出搜索态。
 */
export const setSearchQuery = (query: string) => {
  const trimmed = query.trim()
  set({ searchQuery: query })
  if (!trimmed) {
    searchToken += 1
    set({ searchResults: null })
    return
  }
  const token = ++searchToken
  const needle = trimmed.toLowerCase()
  const matched = new Map<string, SessionSummary>()
  for (const session of get().sessions) {
    if (session.title.toLowerCase().includes(needle)) {
      matched.set(session.id, session)
    }
  }
  const order = get().sessions.filter((session) => matched.has(session.id))
  set({ searchResults: order.slice() })
  void (async () => {
    const rest = get().sessions.filter((session) => !matched.has(session.id))
    for (let index = 0; index < rest.length; index += 16) {
      const batch = rest.slice(index, index + 16)
      await Promise.all(
        batch.map(async (session) => {
          try {
            const loaded = await db.loadSession(session.id)
            if (loaded && sessionSearchText(loaded).includes(needle)) {
              matched.set(session.id, session)
            }
          } catch {
            // 单会话加载失败跳过
          }
        })
      )
      if (token !== searchToken || get().searchQuery.trim().toLowerCase() !== needle) {
        return
      }
      set({ searchResults: get().sessions.filter((session) => matched.has(session.id)) })
    }
  })()
}

/**
 * 删除会话；本地原件仅在没有其他会话引用时清理。远端文件不删：导入、编辑、重新生成都会复用同一个附件，
 * 同一服务端文件可能被多个会话引用，不维护引用计数。
 */
/**
 * P0-2b（令 #054）：应用远端墓碑——把会话从内存态彻底移除（列表/缓存/activeId/草稿），
 * 不再写本地墓碑（避免把远端删除当作本地删除再次上报）。
 */
export const applyRemoteDeletes = (ids: string[]): void => {
  if (ids.length === 0) {
    return
  }
  const remove = new Set(ids)
  const { sessionCache } = get()
  const nextCache: typeof sessionCache = {}
  for (const [key, value] of Object.entries(sessionCache)) {
    if (!remove.has(key)) {
      nextCache[key] = value
    }
  }
  // 草稿清理（drafts 模块原生 API）
  for (const id of remove) {
    clearDraft(id)
  }
  set((state) => ({
    sessions: state.sessions.filter((session) => !remove.has(session.id)),
    sessionCache: nextCache,
    activeId: state.activeId !== null && remove.has(state.activeId) ? null : state.activeId,
  }))
}

export const removeSession = (id: string): Promise<boolean> => {
  const task = removeSessionData(id).finally(() => deletionTasks.delete(task))
  deletionTasks.add(task)
  return task
}

const removeSessionData = async (id: string): Promise<boolean> => {
  if (get().importingHistory || deletingSessions.has(id)) {
    return false
  }
  const epoch = historyEpoch
  deletingSessions.add(id)
  try {
    requestServerStop(id)
    getStreamController(id)?.abort()
    // 等本会话的流收尾，避免删除之后又被收尾保存写回来。
    await waitForIdle(id)
    if (epoch !== historyEpoch) {
      return false
    }
    await db.deleteSession(id)
    // P0-2（令 #037/#054）：本地删除写同步墓碑（两模式一致；BYOK 在实现内跳过）
    void import('./syncRemote.js').then((m) => m.recordTombstone(id)).catch(() => undefined)
    if (epoch !== historyEpoch) {
      return true
    }
    sessionLoads.delete(id)
    sessionAccess.delete(id)
    unsavedSessions.delete(id)
    pendingFiles.delete(id)
    clearDraft(id)
    set((state) => ({
      sessions: state.sessions.filter((session) => session.id !== id),
      sessionCache: Object.fromEntries(
        Object.entries(state.sessionCache).filter(([key]) => key !== id)
      ),
      sessionLoadErrors: Object.fromEntries(
        Object.entries(state.sessionLoadErrors).filter(([key]) => key !== id)
      ),
      sessionSaveErrors: Object.fromEntries(
        Object.entries(state.sessionSaveErrors).filter(([key]) => key !== id)
      ),
      activeId: state.activeId === id ? null : state.activeId,
    }))
    return true
  } catch (error) {
    db.reportStorageError('delete session')(error)
    return false
  } finally {
    deletingSessions.delete(id)
    // 删除失败时保留会话，并保存停止生成后的最新状态。
    if (getSession(id)) {
      if (get().importingHistory) {
        unsavedSessions.add(id)
      } else {
        persist(id)
      }
    }
  }
}

export const stopReply = (sessionId: string) => {
  requestServerStop(sessionId)
  getStreamController(sessionId)?.abort()
}

/**
 * 提交指定会话的最新草稿；null 表示新建会话。
 * 同步接收成功才清空草稿，附件原件由会话接管；保存失败仍通过保存入口重试。
 */
export const sendMessage = (targetSessionId: string | null) => {
  if (get().importingHistory || !get().ready) {
    return false
  }
  const prepared = prepareDraftMessage(getDraft(targetSessionId), useUploads.getState().tasks)
  if (!prepared) {
    return false
  }
  const { text, files } = prepared
  // 纯附件消息：服务端/本地标题都用首个附件名兜底（不渲染空文字气泡）
  const fallbackTitle = !text && files.length > 0 ? files[0]!.name : ''
  // 令 #117：所有会话离线发送都在创建/切换/追加气泡前拦截；草稿原地保留
  if (typeof navigator !== 'undefined' && navigator.onLine === false) {
    showBusyNotice(translate('offlineDraftSaved'), {
      color: 'gray',
      retry: () => {
        if (navigator.onLine) {
          sendMessage(targetSessionId)
        }
      },
    })
    return false
  }
  // W-17：发送新消息清除拥挤提示（上一次的繁忙浮层不挂着）
  clearBusyNotice()
  // #266：无 vision 模型+图片输入——发送前拦截（平台模式 gate #265 有同款拦截，这里省一次往返；
  // BYOK 直连官方无 gate，客户端是唯一防线）。文案与 gate IMAGE_UNSUPPORTED 一致。
  if (__JINGLIAO_EDITION__ === 'family' && files.some((file) => file.isImage)) {
    const selected = getSelectedPublicModel()
    const vision = getPublicModels().find((m) => m.id === selected)?.vision
    if (vision === false) {
      showBusyNotice(translate('modelImageUnsupported'), { color: 'gray' })
      return false
    }
  }
  const isNew = targetSessionId === null
  const now = Date.now()
  let sessionId = targetSessionId
  if (
    sessionId !== null &&
    (deletingSessions.has(sessionId) || getStreamController(sessionId) || !getSession(sessionId))
  ) {
    return false
  }
  if (sessionId === null) {
    const session: Session = {
      id: createId(),
      title: fallbackTitle,
      createdAt: now,
      updatedAt: now,
      messages: [],
      rootMessageId: null,
    }
    sessionId = session.id
    touchSession(session.id)
    set((state) => ({
      sessions: [toSessionSummary(session), ...state.sessions],
      sessionCache: { ...state.sessionCache, [session.id]: session },
      activeId: session.id,
    }))
  }
  // 新会话的可见 composer 从 null 迁到新会话 id，失败时原文仍在当前输入框
  if (isNew) {
    moveDraft(null, sessionId)
  }
  const draftSnapshot: Draft = getDraft(sessionId)
  const current = getSession(sessionId)
  if (!current) {
    return false
  }
  const history = getVisibleMessages(current)
  const question: UserMessage = {
    id: createId(),
    role: 'user',
    content: text,
    files: files.map(({ id, serverId, name, size, isImage, mimeType, localOnly, splitSource }) => ({
      id,
      serverId,
      name,
      size,
      isImage,
      mimeType,
      ...(localOnly ? { localOnly: true } : {}),
      ...(splitSource ? { splitSource } : {}),
    })),
    createdAt: now,
  }
  const reply = createReply()
  updateSession(sessionId, (session) => ({
    ...appendBranch(session, history.at(-1)?.id ?? null, [question, reply]),
    ...(fallbackTitle && !session.title ? { title: fallbackTitle } : {}),
    updatedAt: now,
  }))
  if (files.length > 0) {
    const localFiles = files.filter((file): file is typeof file & { blob: Blob } => !!file.blob)
    if (localFiles.length > 0) {
      pendingFiles.set(sessionId, [
        ...(pendingFiles.get(sessionId) ?? []),
        ...localFiles.map(({ id, blob }) => ({ id, blob })),
      ])
    }
  }
  persist(sessionId)
  void streamReply(sessionId, reply, { history, question }, { draftSnapshot })
  return true
}

/** 重新生成当前路径上的回答：在原问题下新增版本，不覆盖旧回答和后续对话。 */
export const regenerateReply = (sessionId: string, messageId?: string) => {
  if (get().importingHistory || deletingSessions.has(sessionId)) {
    return
  }
  clearBusyNotice()
  const session = getSession(sessionId)
  if (!session || getStreamController(sessionId)) {
    return
  }
  const path = getVisibleMessages(session)
  const index =
    messageId === undefined ? path.length - 1 : path.findIndex((m) => m.id === messageId)
  const question = path[index - 1]
  if (question?.role !== 'user' || path[index]?.role !== 'assistant') {
    return
  }
  const history = path.slice(0, index - 1)
  const reply = createReply()
  const draft = getDraft(sessionId)
  const draftMatchesQuestion =
    draft.text.trim() === question.content.trim() &&
    draft.attachments.every((attachment) =>
      question.files.some((file) => file.id === attachment.id)
    )
  updateSession(sessionId, (s) => ({
    ...appendBranch(s, question.id, [reply]),
    updatedAt: Date.now(),
  }))
  persist(sessionId)
  // 错误条重试：成功后清掉恢复的原文；再次失败则继续保留
  void streamReply(
    sessionId,
    reply,
    { history, question },
    { ...(draftMatchesQuestion ? { draftSnapshot: draft } : {}) }
  )
}

/** 编辑提问后新增同父版本，保留原文件；旧问题的所有回答与后续对话仍可切回。 */
export const editMessage = (sessionId: string, messageId: string, content: string): boolean => {
  if (get().importingHistory || deletingSessions.has(sessionId)) {
    return false
  }
  clearBusyNotice()
  const session = getSession(sessionId)
  if (!session || getStreamController(sessionId)) {
    return false
  }
  const path = getVisibleMessages(session)
  const index = path.findIndex((message) => message.id === messageId)
  const previous = path[index]
  const text = content.trim()
  if (previous?.role !== 'user' || (!text && previous.files.length === 0)) {
    return false
  }
  const question: UserMessage = {
    id: createId(),
    role: 'user',
    content: text,
    files: previous.files,
    createdAt: Date.now(),
  }
  const reply = createReply()
  updateSession(sessionId, (s) => ({
    ...appendBranch(s, path[index - 1]?.id ?? null, [question, reply]),
    updatedAt: Date.now(),
  }))
  persist(sessionId)
  void streamReply(sessionId, reply, { history: path.slice(0, index), question })
  return true
}

export const selectMessageVersion = (sessionId: string, messageId: string) => {
  if (get().importingHistory || deletingSessions.has(sessionId)) {
    return
  }
  if (getStreamController(sessionId)) {
    return
  }
  updateSession(sessionId, (session) => selectVersion(session, messageId))
  persist(sessionId)
}

/** 继续最后一条未完成的回答：保留原消息与开关，仅将新流的内容追加到原块之后。 */
export const continueReply = (sessionId: string, messageId: string) => {
  if (get().importingHistory || deletingSessions.has(sessionId)) {
    return
  }
  const session = getSession(sessionId)
  if (!session || getStreamController(sessionId)) {
    return
  }
  const path = getVisibleMessages(session)
  const question = path.at(-2)
  const previous = path.at(-1)
  if (
    question?.role !== 'user' ||
    previous?.role !== 'assistant' ||
    previous.id !== messageId ||
    !canContinueReply(previous)
  ) {
    return
  }
  const { thinking, search } = useSettings.getState()
  const reply: AssistantMessage = {
    ...previous,
    // 未记录请求配置的回复，续写时使用默认模型和当前开关。
    model: previous.model ?? MODEL,
    thinking: previous.thinking ?? thinking,
    search: previous.search ?? search,
    status: 'pending',
    stopReason: undefined,
    stopDetails: undefined,
    error: undefined,
  }
  updateReply(sessionId, reply)
  updateSession(sessionId, (s) => ({ ...s, updatedAt: Date.now() }))
  persist(sessionId)
  void streamReply(sessionId, reply, { history: path.slice(0, -2), question, prefix: previous })
}

/** 附件补传失败后重试：保留原回答位置，重新补传并请求 */
export const retryUpload = (sessionId: string, messageId: string) => {
  if (get().importingHistory || deletingSessions.has(sessionId)) {
    return
  }
  const session = getSession(sessionId)
  if (!session || getStreamController(sessionId)) {
    return
  }
  const path = getVisibleMessages(session)
  const index = path.findIndex((message) => message.id === messageId)
  const question = path[index - 1]
  const previous = path[index]
  if (
    question?.role !== 'user' ||
    previous?.role !== 'assistant' ||
    previous.error?.kind !== 'upload'
  ) {
    return
  }
  const reply: AssistantMessage = { ...previous, status: 'pending', error: undefined }
  updateReply(sessionId, reply)
  persist(sessionId)
  void streamReply(sessionId, reply, { history: path.slice(0, index - 1), question })
}

type Request = { history: Message[]; question: UserMessage; prefix?: AssistantMessage }

/** 把补传得到的 serverId 写回会话里所有引用同一附件的消息（编辑、重新生成会共用附件） */
const saveServerIds = (sessionId: string, serverIds: Map<string, string[]>) => {
  if (serverIds.size === 0) {
    return
  }
  updateSession(sessionId, (session) => ({
    ...session,
    messages: session.messages.map((message) =>
      message.role === 'user' && message.files.some((file) => serverIds.has(file.id))
        ? {
            ...message,
            files: message.files.map((file) =>
              serverIds.has(file.id)
                ? (() => {
                    const ids = serverIds.get(file.id) ?? []
                    return {
                      ...file,
                      serverId: ids[0] ?? null,
                      ...(ids.length > 1 ? { sliceServerIds: ids } : { sliceServerIds: undefined }),
                    }
                  })()
                : file
            ),
          }
        : message
    ),
  }))
  persist(sessionId)
}

/**
 * 附件的服务端 id：已有直接用；正在上传的等待同一任务；否则读取本地原件补传。
 * 本地也没有原件（导入的文档附件只有元数据）时返回 null，该附件只展示、不进入请求。
 */
const ensureServerIds = async (
  apiKey: string,
  file: FileAttachment,
  imageCount = 0
): Promise<string[] | null> => {
  // local-only 永不补传上游；它的 file-local-… 只用于自有库下载
  if (file.localOnly) {
    return null
  }
  // W-4：长图切片各片 id 已随附件持久化
  if (file.sliceServerIds && file.sliceServerIds.length > 0) {
    return file.sliceServerIds
  }
  if (file.serverId) {
    return [file.serverId]
  }
  const task = useUploads.getState().tasks[file.id]
  if (task?.status === 'done') {
    return task.sliceServerIds && task.sliceServerIds.length > 0 ? task.sliceServerIds : [task.serverId]
  }
  const blob = await db.loadFile(file.id)
  if (!blob) {
    return null
  }
  await uploadAttachment(apiKey, file.id, blob, file.name, file.isImage, imageCount)
  const done = useUploads.getState().tasks[file.id]
  if (done?.status === 'done') {
    return done.sliceServerIds && done.sliceServerIds.length > 0 ? done.sliceServerIds : [done.serverId]
  }
  return null
}

/** 用会话里的最新消息替换请求快照：重传前会重置附件的 serverId，快照必须跟着更新 */
const refreshRequest = (sessionId: string, request: Request): Request => {
  const session = getSession(sessionId)
  if (!session) {
    return request
  }
  const byId = new Map(session.messages.map((message) => [message.id, message]))
  const pick = <T extends Message>(message: T): T =>
    (byId.get(message.id) as T | undefined) ?? message
  return {
    history: request.history.map(pick),
    question: pick(request.question),
    prefix: request.prefix,
  }
}

/**
 * 发送前补齐附件的 serverId。
 * - 本轮提问的附件并行补齐，任一失败则整体失败，已成功的照常写回，重试时复用成功结果；
 * - 历史轮次（仅进入上下文的）中没有 serverId 的附件，多为导入的图片：从最新的消息往前逐张补传，
 *   失败静默跳过，该附件不进入本次请求，下次发送时再试。
 */
const prepareFiles = async (sessionId: string, request: Request, signal: AbortSignal) => {
  const epoch = historyEpoch
  // 服务端判定 file_id 失效时会清掉会话里的 serverId，先用最新消息替换请求快照，
  // 否则快照里仍是旧 id，补传会直接复用它。
  request = refreshRequest(sessionId, request)
  const apiKey = useSettings.getState().apiKey ?? ''
  const serverIds = new Map<string, string[]>()
  // 停止生成立即生效；上传本身不取消（输入框与其他消息可能共用同一任务），完成后照常写回 serverId
  const aborted = new Promise<never>((_, reject) => {
    signal.addEventListener('abort', () => reject(signal.reason), { once: true })
  })
  // 本次请求图片总数：预处理降档判定用（≥15 张时单边上限 4096，CONTRACT.md §5.1）
  const imageCount = request.question.files.filter((file) => file.isImage).length
  const uploads = Promise.allSettled(
    request.question.files.map(async (file) => {
      const ids = await ensureServerIds(apiKey, file, imageCount)
      if (ids) {
        serverIds.set(file.id, ids)
      }
    })
  )
  void uploads.then(() => {
    if (epoch === historyEpoch) {
      saveServerIds(sessionId, serverIds)
    }
  })
  const results = await Promise.race([uploads, aborted])
  const failed = results.find((result) => result.status === 'rejected')
  if (failed) {
    throw failed.reason
  }

  const pending = new Map<string, FileAttachment>()
  // P0-4（令 #054）：兼容 Chrome 105-109/Safari 16.0-16.3（无 toReversed）
  for (const [user] of getContextRounds(request.history).slice().reverse()) {
    for (const file of user.files) {
      if (!file.localOnly && !file.serverId && !serverIds.has(file.id) && !pending.has(file.id)) {
        pending.set(file.id, file)
      }
    }
  }
  for (const file of pending.values()) {
    signal.throwIfAborted()
    try {
      const ids = await Promise.race([ensureServerIds(apiKey, file, imageCount), aborted])
      if (ids) {
        serverIds.set(file.id, ids)
        saveServerIds(sessionId, new Map([[file.id, ids]]))
      }
    } catch {
      signal.throwIfAborted()
    }
  }

  // 用补齐后的会话重新取历史与提问，保证请求里都是 serverId
  const session = getSession(sessionId)
  const resolve = <T extends Message>(message: T): T =>
    (session?.messages.find((m) => m.id === message.id) as T | undefined) ?? message
  return {
    history: request.history.map(resolve),
    question: resolve(request.question),
    prefix: request.prefix,
  }
}

/** 本次请求实际会用到的服务端 file_id */
const collectServerFileIds = (request: Request): Set<string> => {
  const ids = new Set<string>()
  const add = (files: FileAttachment[]) => {
    for (const file of files) {
      if (!file.localOnly && file.serverId) {
        ids.add(file.serverId)
      }
    }
  }
  add(request.question.files)
  for (const [user] of getContextRounds(request.history)) {
    add(user.files)
  }
  return ids
}

/**
 * 服务端判定 file_id 失效时，清掉对应附件的 serverId 并丢弃旧的上传任务，
 * 下一次补齐会重新读取本地原件上传。报错里点名了 file_id 就只重置这些，
 * 没点名（如 invalid file_id）则重置本次请求用到的全部附件。
 */
const reuploadInvalidatedFiles = (sessionId: string, request: Request, error: unknown): boolean => {
  if (!(error instanceof ApiError) || !getFileErrorCode(error)) {
    return false
  }
  const mentioned = extractFileIds(error.message)
  // 重试时原始快照里还是上一轮已被清掉的 serverId，先换成会话里的最新消息
  const targets =
    mentioned.length > 0
      ? new Set(mentioned)
      : collectServerFileIds(refreshRequest(sessionId, request))
  const session = getSession(sessionId)
  if (targets.size === 0 || !session) {
    return false
  }
  const localIds: string[] = []
  const messages = session.messages.map((message) => {
    if (message.role !== 'user') {
      return message
    }
    let changed = false
    const files = message.files.map((file) => {
      if (file.localOnly || !file.serverId || !targets.has(file.serverId)) {
        return file
      }
      localIds.push(file.id)
      changed = true
      return { ...file, serverId: null, sliceServerIds: undefined }
    })
    return changed ? { ...message, files } : message
  })
  if (localIds.length === 0) {
    return false
  }
  updateSession(sessionId, (current) => ({ ...current, messages }))
  // 上传任务里可能还留着同一个失效的 serverId，清掉后 ensureServerId 才会重新上传
  localIds.forEach(cancelUpload)
  persist(sessionId)
  return true
}

/** 重传前的退避等待；停止生成时立即返回，由调用方按已停止收尾 */
const waitForRetry = (attempt: number, signal: AbortSignal) =>
  new Promise<void>((resolve) => {
    function onAbort() {
      clearTimeout(timer)
      resolve()
    }
    const timer = setTimeout(
      () => {
        signal.removeEventListener('abort', onAbort)
        resolve()
      },
      FILE_RETRY_BASE_DELAY * 2 ** attempt
    )
    signal.addEventListener('abort', onAbort, { once: true })
  })

/**
 * 请求并消费流：先补齐附件的 serverId，再发请求；流式增量按动画帧刷新内存，完成、失败或停止后落盘。
 * 补传失败时回复记为 upload 错误，可重试。
 * 服务端判定 file_id 失效时重新补传后重发，退避重试且次数有上限，超过则按原始报错收尾。
 */
const streamReply = async (
  sessionId: string,
  initial: AssistantMessage,
  request: Request,
  options: { draftSnapshot?: Draft } = {}
) => {
  const controller = new AbortController()
  // 令 #063：请求 id 幂等（重试不重复记），一次发送内保持不变
  const requestId = createId()
  let syncRetried = false
  if (!getSession(sessionId)?.title) {
    titleRequests.add(controller)
  }
  set((state) => ({ streaming: { ...state.streaming, [sessionId]: controller } }))
  let reply = initial
  let frame = 0
  let lastStreamPersist = 0
  let accepted = false
  let timedOut = false
  let lastEventAt = Date.now()
  // #137 W3：同一帧内多个 token 先攒批，flush 时一次拼接；避免长回答逐 token O(n²) 字符串复制。
  const blockIndexes = new Map<number, number>()
  const pendingDeltas = new Map<number, { kind: 'text' | 'thinking'; parts: string[] }>()
  const flushPending = () => {
    if (pendingDeltas.size === 0) {
      return
    }
    for (const [index, pending] of pendingDeltas) {
      const blockIndex = blockIndexes.get(index)
      if (blockIndex === undefined || pending.parts.length === 0) {
        continue
      }
      reply = appendBlockText(reply, blockIndex, pending.kind, pending.parts.join(''))
    }
    pendingDeltas.clear()
  }
  const flush = () => {
    cancelAnimationFrame(frame)
    frame = 0
    flushPending()
    updateReply(sessionId, reply)
  }
  streamFlushes.set(sessionId, flush)
  // 独立节拍：即使服务端长时间不再发事件（或流挂起），也把当前已收文本落库
  const persistTimer = window.setInterval(() => {
    if (getSession(sessionId)) {
      flush()
      persist(sessionId, true)
    }
  }, 500)
  // #137 W3：60s 无任何 SSE 事件判停滞；保留已收内容，按错误可重试收尾。
  const watchdog = window.setInterval(() => {
    if (!controller.signal.aborted && Date.now() - lastEventAt > 60_000) {
      timedOut = true
      requestServerStop(sessionId)
      controller.abort()
    }
  }, 5_000)

  try {
    for (let attempt = 0; ; attempt += 1) {
      blockIndexes.clear()
      pendingDeltas.clear()
      /** 附件补齐前出错属于上传失败，请求还没有发出 */
      let preparing = true
      let receivedContent = false
      try {
        const prepared = await prepareFiles(sessionId, request, controller.signal)
        preparing = false
        // P1-5/P1-6：本次实际请求的模型（台账结算用同一 id）
        const requestModel = (__JINGLIAO_EDITION__ === 'family'
          ? resolveRequestModel(MODEL)
          : initial.model ?? useSettings.getState().model ?? MODEL) as ChatModel
        // #194：上游 Pro 模型不支持 latest_reminder（实测 400 invalid_request_error），选 Pro 时不注入
        const includeLatestReminder = !/pro/i.test(requestModel)
        // 附件就绪后获取本轮信息；续写沿用原回答快照，重新生成的快照独立保存。
        const latestReminder = !includeLatestReminder
          ? undefined
          : prepared.prefix
            ? prepared.prefix.latestReminder
            : (__JINGLIAO_EDITION__ === 'family' ? true : useSettings.getState().userMeta)
              ? createLatestReminder(useSettings.getState())
              : undefined
        reply = { ...reply, latestReminder }
        updateReply(sessionId, reply)
        persist(sessionId)
        const messages = toRequestMessages(
          prepared.history,
          prepared.question,
          prepared.prefix,
          initial.thinking ?? false,
          latestReminder,
          includeLatestReminder,
          __JINGLIAO_EDITION__ === 'family' && getMode() === 'byok'
        )
        let lastUsage: MessageUsage | null = null
        const sessionVersion = isSyncV2() ? getSessionVersion(sessionId) : undefined
        const events = streamMessage(
          useSettings.getState().apiKey ?? '',
          {
            // Gravbit family：meta 驱动公开 id（平台发公开 id；BYOK 映射回官方 wire id）——
            // 服务端按公开 id 匹配，硬编码上游 id 失配会 fallback 首源导致静默错计费
            model: requestModel,
            system: SYSTEM_PROMPT,
            messages,
            thinking: { type: initial.thinking ? 'enabled' : 'disabled' },
            // Gravbit family：内容安全恒开（属主口径，无关闭入口）；自用线跟随开关
            ...((useSettings.getState().safetyCheck || __JINGLIAO_EDITION__ === 'family')
              ? { safety_check: SAFETY_CHECK }
              : {}),
            tools: serverTools(initial.search ?? false),
            ...(titleRequests.has(controller) ? { title: { enabled: true } } : {}),
          },
          controller.signal,
          sessionId,
          {
            version: sessionVersion,
            requestId,
            onVersion: (version) => setSessionVersion(sessionId, version),
          }
        )
        for await (const event of events) {
          lastEventAt = Date.now()
          // 服务端已开始产出（200 + 首个 SSE 事件）：此时才清本次发送的草稿快照
          if (!accepted) {
            accepted = true
            if (options.draftSnapshot) {
              clearSentDraftItems(sessionId, options.draftSnapshot)
            }
          }
          receivedContent ||= event.type === 'content_block_start'
          // #137 W3：text/thinking 增量先按块攒批，flush 时每块只拼一次。
          if (
            event.type === 'content_block_delta' &&
            (event.delta.type === 'text_delta' || event.delta.type === 'thinking_delta')
          ) {
            if (reply.status !== 'streaming') {
              reply = { ...reply, status: 'streaming' }
            }
            const kind = event.delta.type === 'text_delta' ? 'text' : 'thinking'
            const pending = pendingDeltas.get(event.index) ?? { kind, parts: [] }
            pending.parts.push(
              event.delta.type === 'text_delta' ? event.delta.text : event.delta.thinking
            )
            pendingDeltas.set(event.index, pending)
            if (document.visibilityState !== 'hidden') {
              frame ||= requestAnimationFrame(flush)
            }
            continue
          }
          // 其它事件改变块顺序/结构前，先把攒批正文落到 reply。
          flushPending()
          if (
            event.type === 'message_delta' &&
            (event.delta.stop_reason === 'end_turn' || event.delta.stop_reason === 'max_tokens') &&
            event.delta.title?.trim() &&
            titleRequests.has(controller) &&
            !controller.signal.aborted &&
            !get().importingHistory
          ) {
            const title = event.delta.title.trim()
            updateSession(sessionId, (session) => (session.title ? session : { ...session, title }))
            titleRequests.delete(controller)
          }
          const now = Date.now()
          reply = applyEvent(reply, event, now, blockIndexes)
          // P1-6（令 #054）：message_start 与 message_delta 都带 usage——只记录最后一次，循环结束后统一结算
          const usage = (event as { usage?: MessageUsage }).usage
          if (usage) lastUsage = usage
          // 流式中每 800ms 强制落一次已收文本；刷新/杀进程最多丢最近一个窗口。
          // #137 W2：后台标签也走同一时钟，不再每个 SSE 事件整会话读写 IDB；pagehide/visibilitychange 已有强存兜底。
          if (now - lastStreamPersist >= 800) {
            flush()
            persist(sessionId, true)
            lastStreamPersist = now
          }
          if (document.visibilityState !== 'hidden') {
            frame ||= requestAnimationFrame(flush)
          }
        }
        flushPending()
        if (lastUsage) {
          addUsage(sessionId, requestModel, lastUsage)
        }
        reply = settleReply(reply, 'done', Date.now())
        // 同步方向已定为「只拉不推」（管理端服务端累加接口设计中）：客户端不在回答结束后推送，
        // 维持现有周期同步直到接口切换（notifyReplyFinished 撤销）。
        break
      } catch (error) {
        flushPending()
        if (controller.signal.aborted) {
          reply = timedOut
            ? settleReply(reply, 'error', Date.now(), {
                kind: 'stream',
                message: '60 秒未收到响应，已保留已收内容',
              })
            : settleReply(reply, 'stopped', Date.now())
          break
        }
        if (preparing) {
          reply = settleReply(reply, 'error', Date.now(), {
            kind: 'upload',
            message: '',
            localMessage: describeUploadError(error),
            retryable: isRetryableApiError(error),
          })
          break
        }
        // 令 #063：409 duplicate=首请求其实已成功（服务端已登记 request id）→ 不重试，直接拉最新正文收尾。
        if (
          error instanceof ApiError &&
          error.status === 409 &&
          error.duplicate === true &&
          !receivedContent &&
          !controller.signal.aborted
        ) {
          const sync = await import('./syncRemote.js')
          await sync.pullConversationNow(sessionId)
          reply = settleReply(reply, 'done', Date.now())
          break
        }
        // 令 #063：同步冲突（版本落后）→ 拉最新会话，把本地新问题追加到最新历史后重试一次。
        if (
          error instanceof ApiError &&
          error.status === 409 &&
          error.code === 'SYNC_CONFLICT' &&
          !syncRetried &&
          !receivedContent &&
          !controller.signal.aborted
        ) {
          syncRetried = true
          const recovered = await recoverSyncConflict(
            sessionId,
            request.question,
            reply,
            error.serverVersion
          )
          if (recovered) {
            request = { ...request, history: recovered.history }
            reply = recovered.reply
            updateReply(sessionId, reply)
            persist(sessionId)
            continue
          }
        }
        // 附件失效：重新补传后重发。收到过内容块（含丢弃的客户端工具）后不自动重发。
        if (
          attempt < FILE_RETRY_LIMIT &&
          !receivedContent &&
          reuploadInvalidatedFiles(sessionId, request, error)
        ) {
          await waitForRetry(attempt, controller.signal)
          if (controller.signal.aborted) {
            reply = settleReply(reply, 'stopped', Date.now())
            break
          }
          continue
        }
        // P0（令 #117）：失败不再回滚新会话；保留 user 气泡 + assistant error + composer 原文
        if (error instanceof ApiError && error.kind === 'interrupted' && reply.stopReason) {
          // 已收到 message_delta 的结束原因，只是缺了结尾的 message_stop
          reply = settleReply(reply, 'done', Date.now())
        } else if (error instanceof ApiError) {
          // W-17：拥挤/繁忙类错误 → 输入框上方浮层（其余错误保持消息内提示）
          notifyBusyError({
            status: error.status,
            code: error.code,
            message: error.message,
            color: error.notice?.color,
            closePill: error.notice?.closePill,
          })
          reply = settleReply(reply, 'error', Date.now(), {
            kind: error.kind,
            message: error.message,
            status: error.status,
            localMessage: error.localMessage,
          })
        } else {
          const message = error instanceof Error ? error.message : String(error)
          notifyBusyError({ message })
          reply = settleReply(reply, 'error', Date.now(), {
            // 非 ApiError 的流读取失败多为底层网络/连接断开；给网络文案与重试入口
            kind: /network|fetch|connection|econn|networkerror|网络|断网/i.test(message)
              ? 'network'
              : 'protocol',
            message,
          })
        }
        break
      }
    }
  } finally {
    titleRequests.delete(controller)
    window.clearInterval(persistTimer)
    window.clearInterval(watchdog)
    streamFlushes.delete(sessionId)
    cancelAnimationFrame(frame)
    flushPending()
    updateReply(sessionId, reply)
    set((state) => ({
      streaming: Object.fromEntries(
        Object.entries(state.streaming).filter(([id]) => id !== sessionId)
      ),
    }))
    // 已接受后失败：恢复本次发送的原文/附件到同一会话 composer；错误气泡保留
    if (accepted && reply.status === 'error' && options.draftSnapshot) {
      restoreDraftItems(sessionId, options.draftSnapshot)
    }
    persist(sessionId, true)
    // 令 #063：发送后按版本拉齐（v2；服务端已记录本轮，拉回即本地对齐）
    // 用户停止/失败时不立即拉：旧 gate 仅 user turn 会覆盖本地错误或已生成部分。
    if (isSyncV2() && reply.status === 'done') {
      void import('./syncRemote.js').then((sync) => sync.syncAfterSend(sessionId)).catch(() => undefined)
    }
  }
}

/**
 * 令 #063：409 冲突恢复——先拉服务端最新会话，再把本轮新问题与回复占位追加到最新历史。
 * 返回可继续请求的历史（不含新问题本身；toRequestMessages 会再拼 question）。
 */
const recoverSyncConflict = async (
  sessionId: string,
  question: UserMessage,
  reply: AssistantMessage,
  serverVersion?: number
): Promise<{ history: Message[]; reply: AssistantMessage } | null> => {
  const sync = await import('./syncRemote.js')
  // v2：正文权威=服务端会话 turns；v1 或服务端无会话记录时回落到 zip chunk
  let pulled = await sync.pullConversationNow(sessionId, true)
  if (pulled === null) {
    pulled = await sync.pullSessionNow(sessionId)
  }
  if (pulled === null && serverVersion === undefined) {
    // 拉不到云端最新会话：不做盲目重试（模型可能看到过期上下文）
    return null
  }
  const version = serverVersion ?? pulled
  if (version !== null && version !== undefined) {
    setSessionVersion(sessionId, version)
  }
  const latest = await db.loadSession(sessionId)
  if (!latest) {
    return null
  }
  const normalized = normalizeSession(latest)
  const visible = getVisibleMessages(normalized)
  // 用云端最新快照替换本地会话（丢弃过期分支），再追加本轮问题与回复占位
  set((state) => ({
    sessionCache: { ...state.sessionCache, [sessionId]: normalized },
  }))
  // 极端情况：拉取没有覆盖本地（云端无该会话），本地已含本轮问题时不要重复追加
  const existingIndex = visible.findIndex((message) => message.id === question.id)
  if (existingIndex >= 0) {
    return { history: visible.slice(0, existingIndex), reply }
  }
  updateSession(sessionId, (session) => ({
    ...appendBranch(session, visible.at(-1)?.id ?? null, [question, reply]),
    updatedAt: Date.now(),
  }))
  persist(sessionId)
  return { history: visible, reply }
}
