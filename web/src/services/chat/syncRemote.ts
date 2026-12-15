// 三端共享历史 · 增量同步 v2：会话级推拉（KB 级日常流量），全量底包仅首次/换机
// 数据格式完全复用官方归档（exportArchive 单会话 / importArchive 条目结构）
import { API_ORIGIN, isSyncOriginAllowed as syncOriginAllowed } from '../api/client.js'
import { getSessionVersion, isSyncV2, markSyncV2, setSessionVersion } from './syncSignals.js'
import { apiFetch, FamilyApiError, isFamilyEdition, redirectToLogin } from '../family/account.js'
import { getMode } from '../family/byok.js'
import { exportArchive } from './history/exportArchive.js'
import * as db from './db.js'
import { applyRemoteDeletes, useChatStore } from './store.js'
import { getVisibleMessages, normalizeSession } from './branches.js'
import { settleInterruptedSession } from './reply.js'
import type { FileAttachment, Message, Session, SplitFileSource } from './types.js'
import {
  setAutoSync,
  applySyncedLocale,
  setModel,
  setSafetyCheck,
  setSearch,
  setThemePreference,
  setThinking,
  setTtsVoice,
  setUserMeta,
  useSettings,
  type ChatModel,
  type ThemePreference,
} from '../settings.js'
import type { TtsVoice } from '../api/speech.js'
import { toLocalSession } from './history/toLocal.js'
import { readSessionFile } from './history/schema.js'
import { MANIFEST_PATH, INDEX_PATH, parseSessionPath } from './history/paths.js'
import { readArchive, skipEntry } from './history/zipReader.js'

const entryBlob = async (entry: { stream: AsyncIterable<Uint8Array> }): Promise<Blob> => {
  const parts: Uint8Array[] = []
  for await (const chunk of entry.stream) parts.push(chunk)
  return new Blob(parts as BlobPart[])
}

const KEY_MANIFEST = 'chat-demo:sync-manifest-v2'

// 同步端点跟随 API origin（funthrive.cn/deepseek 与 chatbot.funthrive.cn 两种部署布局均适用）
const SYNC_BASE = `${API_ORIGIN}/sync`

if (!syncOriginAllowed) {
  console.warn('[sync] 非自有同步域（安全闸）：自动同步已禁用')
}

type RemoteManifest = {
  version: number
  updatedAt: string | null
  sessions: Record<string, { updatedAt: number; at?: number; version?: number }>
  deleted: Record<string, number>
  sizes?: Record<string, number>
  fullAvailable?: boolean
  /** 同步 v2 能力标记（令 #063；兼容顶层 syncVersion/protocol 两种写法） */
  syncVersion?: number
  protocol?: number
  /** v2：服务端权威会话版本（含无 chunk 的 v2 会话） */
  session_versions?: Record<string, number>
  /** v2：会话级墓碑（版本号） */
  deleted_sessions?: Record<string, number>
}

const chunkVersion = (response: Response): number | null => {
  const raw = Number(response.headers.get('X-Gravbit-Session-Version'))
  return Number.isFinite(raw) && raw > 0 ? raw : null
}

/** 从 manifest 读取版本并落库；v2 能力只升不降 */
const noteManifestVersions = (remote: RemoteManifest): void => {
  const top = Number(remote.syncVersion ?? remote.protocol)
  const entries = Object.values(remote.sessions ?? {})
  const hasVersion = entries.some((info) => typeof info?.version === 'number')
  if ((Number.isFinite(top) && top >= 2) || hasVersion) {
    markSyncV2()
  }
  for (const [id, info] of Object.entries(remote.sessions ?? {})) {
    if (typeof info?.version === 'number') {
      setSessionVersion(id, info.version)
    }
  }
  for (const [id, version] of Object.entries(remote.session_versions ?? {})) {
    if (typeof version === 'number') {
      setSessionVersion(id, version)
    }
  }
}

const readCached = (): Record<string, number> => {
  try { return JSON.parse(localStorage.getItem(KEY_MANIFEST) ?? '{}') } catch { return {} }
}
const writeCached = (m: RemoteManifest) =>
  localStorage.setItem(KEY_MANIFEST, JSON.stringify(m.sessions ?? {}))

const fetchJSON = async (url: string, init?: RequestInit) => {
  const r = await fetch(url, init)
  if (!r.ok) {
    // 家人版：同步接口会话过期 → 整页跳登录页（自用线 gate 回 404 不触发）
    if (isFamilyEdition() && r.status === 401) {
      redirectToLogin()
    }
    throw new Error(`HTTP ${r.status}`)
  }
  return r.json()
}

/** 单会话导出为官方归档 ZIP（含该会话图片原件） */
const exportOneSession = async (sessionId: string): Promise<Blob> => {
  const { sessions, sessionCache } = useChatStore.getState()
  const summary = sessions.find((s) => s.id === sessionId)
  if (!summary) throw new Error('session vanished')
  const session = Object.hasOwn(sessionCache, sessionId)
    ? sessionCache[sessionId]
    : await db.loadSession(sessionId)
  if (!session) throw new Error('session unreadable')
  return exportArchive([{ ...session, ...summary }])
}

const KEY_TOMBSTONES = 'chat-demo:sync-tombstones'

/** P0-2：本地删除墓碑（只记"本机明确删除"的 id，pull 过滤+上报 delete-chunk） */
const readTombstones = (): Record<string, number> => {
  try {
    const raw = localStorage.getItem(KEY_TOMBSTONES)
    const parsed = raw ? (JSON.parse(raw) as unknown) : {}
    return parsed && typeof parsed === 'object' ? (parsed as Record<string, number>) : {}
  } catch {
    return {}
  }
}

/** P0-1（令 #054）：批量写墓碑并等待上报完成（清空全部会话前调用；上报失败墓碑保留待下轮） */
export const recordTombstonesAndFlush = async (ids: string[]): Promise<void> => {
  if (ids.length === 0) {
    return
  }
  const tombstones = readTombstones()
  for (const id of ids) {
    tombstones[id] = Date.now()
  }
  try {
    localStorage.setItem(KEY_TOMBSTONES, JSON.stringify(tombstones))
  } catch {
    // 存储不可用：尽力而为
  }
  await flushTombstones()
}

/** 批量写墓碑并后台上报，不阻塞本地清空（清空全部对话用；刷新由 tombstone purge 兜底） */
export const recordTombstones = (ids: string[]): void => {
  if (ids.length === 0) {
    return
  }
  const tombstones = readTombstones()
  for (const id of ids) {
    tombstones[id] = Date.now()
  }
  try {
    localStorage.setItem(KEY_TOMBSTONES, JSON.stringify(tombstones))
  } catch {
    // 存储不可用：尽力而为
  }
  void flushTombstones()
}

/** 供 store 删除会话时调用（platform 模式有效）：写墓碑并尝试立即上报 */
export const recordTombstone = (id: string): void => {
  const tombstones = readTombstones()
  tombstones[id] = Date.now()
  try {
    localStorage.setItem(KEY_TOMBSTONES, JSON.stringify(tombstones))
  } catch {
    // 存储不可用：仅本次会话内靠内存
  }
  void flushTombstones()
}

/** 上报墓碑（delete-chunk）；失败的墓碑保留待下轮 */
const flushTombstonesInner = async (): Promise<void> => {
  if (isFamilyEdition() && getMode() === 'byok') {
    return
  }
  const tombstones = readTombstones()
  const ids = Object.keys(tombstones)
  if (ids.length === 0) {
    return
  }
  let changed = false
  let cursor = 0
  const worker = async () => {
    for (;;) {
      const index = cursor
      cursor += 1
      if (index >= ids.length) {
        return
      }
      const id = ids[index]
      try {
        const r = await fetch(`${SYNC_BASE}/delete-chunk?id=${encodeURIComponent(id)}`, { method: 'POST' })
        if (r.ok || r.status === 404) {
          // v2：会话级墓碑在 /api/v1/me/conversations/:id（幂等），同步删除服务端会话正文
          if (isSyncV2() && isFamilyEdition()) {
            try {
              const { apiFetch } = await import('../family/account.js')
              await apiFetch(`me/conversations/${encodeURIComponent(id)}`, { method: 'POST' }, { silent: true })
            } catch {
              // 删除失败保留墓碑，下一轮再试
              continue
            }
          }
          delete tombstones[id]
          changed = true
        } else if (isFamilyEdition() && r.status === 401) {
          redirectToLogin()
          return
        }
      } catch {
        // 网络失败保留墓碑
      }
    }
  }
  await Promise.all(Array.from({ length: Math.min(4, ids.length) }, worker))
  if (changed) {
    try {
      localStorage.setItem(KEY_TOMBSTONES, JSON.stringify(tombstones))
    } catch {
      // 忽略
    }
  }
}

// 墓碑上报串行化：单删与清空并发时，旧 flush 不得用旧 map 覆盖新墓碑
let tombstoneFlushChain: Promise<void> = Promise.resolve()
const flushTombstones = (): Promise<void> => {
  tombstoneFlushChain = tombstoneFlushChain.then(() => flushTombstonesInner())
  return tombstoneFlushChain
}

/** 本地有墓碑但 DB 仍有会话时，启动/拉取前先清掉（刷新后不复活） */
const purgeTombstonedLocal = async (): Promise<void> => {
  const tombstones = readTombstones()
  const localIds = new Set(useChatStore.getState().sessions.map((session) => session.id))
  const ids = Object.keys(tombstones).filter((id) => localIds.has(id))
  if (ids.length === 0) {
    return
  }
  for (const id of ids) {
    try {
      await db.deleteSession(id)
    } catch {
      // 单条失败保留墓碑，下轮再试
    }
  }
  applyRemoteDeletes(ids)
}

/** 推送本地有改动的会话（与服务器清单比较）；返回推送数 */
const fetchManifest = async (): Promise<RemoteManifest> => {
  const remote = (await fetchJSON(`${SYNC_BASE}/manifest`)) as RemoteManifest
  noteManifestVersions(remote)
  return remote
}

const pushChanged = async (): Promise<number> => {
  const remote = await fetchManifest()
  const sessions = useChatStore.getState().sessions
  const cached = readCached()
  let pushed = 0
  for (const s of sessions) {
    const known = remote.sessions[s.id]?.updatedAt ?? cached[s.id] ?? 0
    if (s.updatedAt > known) {
      const blob = await exportOneSession(s.id)
      const r = await fetch(
        `${SYNC_BASE}/push-chunk?id=${encodeURIComponent(s.id)}&updatedAt=${s.updatedAt}`,
        { method: 'POST', headers: { 'Content-Type': 'application/zip' }, body: blob },
      )
      if (!r.ok) {
        if (isFamilyEdition() && r.status === 401) redirectToLogin()
        throw new Error(`push HTTP ${r.status}`)
      }
      pushed++
    }
  }
  // P0-2（令 #037）：**禁止**用"远端有、本地无"推断删除（B 首次同步会删光 A 的会话）。
  // 删除只走本地墓碑集合：仅对墓碑内 id 发 delete-chunk，成功后移出墓碑。
  await flushTombstones()
  writeCached(remote)
  return pushed
}

/** 把一个官方单会话 ZIP 合并进本地库（新覆盖旧；图片原件入 files 表） */
const mergeChunk = async (
  zipBlob: Blob,
  expectedId: string,
  assertCurrent?: () => void,
): Promise<'applied' | 'stale'> => {
  let sawSession = false
  let local: Awaited<ReturnType<typeof toLocalSession>> | null = null
  const imageBlobs: { id: string; blob: Blob }[] = []
  for await (const entry of readArchive(new File([zipBlob], 'chunk.zip'))) {
    const { path } = entry
    // P0-1（令 #037）：zip 流必须消费每个条目——manifest/index 需 skipEntry，否则下一次 next 抛 ArchiveError
    if (path === MANIFEST_PATH || path === INDEX_PATH) {
      await skipEntry(entry)
      continue
    }
    const sessionId = parseSessionPath(path)
    if (sessionId !== null) {
      const file = readSessionFile(JSON.parse(await (await entryBlob(entry)).text()))
      const converted = toLocalSession(file)
      if (converted.session.id !== expectedId) throw new Error('chunk id mismatch')
      local = converted
      sawSession = true
      continue
    }
    // 图片条目：chat_sessions/<id>_files/<fileId>_<name>
    if (local) {
      const fileId = local.images.get(path)
      if (fileId !== undefined) {
        imageBlobs.push({ id: fileId, blob: await entryBlob(entry) })
      }
    }
  }
  if (!sawSession || !local) throw new Error('chunk missing session')
  assertCurrent?.()
  if (assertCurrent && local.session.messages.length === 0) {
    throw new Error('Imported session cannot be applied')
  }
  const existing = await db.loadSession(expectedId)
  if (
    existing &&
    (existing.updatedAt >= local.session.updatedAt ||
      (assertCurrent && Object.hasOwn(useChatStore.getState().streaming, expectedId)))
  ) {
    return 'stale'
  }
  let session = local.session
  if (existing && assertCurrent) {
    const { mergeSession } = await import('./history/mergeImport.js')
    const [merged] = await mergeSession(existing, session)
    session = merged
  }
  if (assertCurrent) {
    await db.saveSession(session, imageBlobs, assertCurrent)
    return 'applied'
  }
  if (imageBlobs.length) await db.saveFiles(imageBlobs)
  await db.saveSession(session, [])
  return 'applied'
}

/** 与服务器清单比对，拉取缺失/更新的会话；应用远端墓碑删除。返回拉取数 */
const pullChanged = async (): Promise<number> => {
  await purgeTombstonedLocal()
  const remote = await fetchManifest()
  const local = useChatStore.getState().sessions
  const byId = new Map(local.map((s) => [s.id, s]))
  let pulled = 0
  const tombstones = readTombstones()
  for (const [id, info] of Object.entries(remote.sessions)) {
    if (tombstones[id] !== undefined) {
      continue // 本地已删（墓碑待上报）：不拉回
    }
    const mine = byId.get(id)
    if (!mine || mine.updatedAt < info.updatedAt) {
      const r = await fetch(`${SYNC_BASE}/chunk?id=${encodeURIComponent(id)}`)
      if (!r.ok) {
        if (isFamilyEdition() && r.status === 401) redirectToLogin()
        continue // 单会话失败不阻塞整体
      }
      const version = chunkVersion(r)
      if (version !== null) {
        setSessionVersion(id, version)
      }
      try {
        if ((await mergeChunk(await r.blob(), id)) === 'applied') {
          pulled++
          // P0-3（令 #054）：已加载的会话同步写入后必须刷新内存缓存，否则后续编辑会用旧快照覆盖新库
          const cached = useChatStore.getState().sessionCache
          if (Object.hasOwn(cached, id)) {
            const fresh = await db.loadSession(id)
            if (fresh) {
              useChatStore.setState((state) => ({ sessionCache: { ...state.sessionCache, [id]: fresh } }))
            }
          }
        }
      } catch (error) {
        // P0-1：单会话损坏跳过，不阻塞整体（保留一行诊断，便于线上定位）
        console.info('[sync-merge]', JSON.stringify({ id, ok: false, error: String(error) }))
        continue
      }
    }
  }
  for (const id of Object.keys(remote.deleted)) {
    const mine = byId.get(id)
    if (mine && (remote.deleted[id] ?? 0) > mine.updatedAt) {
      await db.deleteSession(id)
      // P0-2b（令 #054）：远端墓碑必须同步清内存（列表残留/点开报加载失败/草稿与 activeId 悬挂）
      applyRemoteDeletes([id])
    }
  }
  // 令 #063（v2）：/api/v1/me/conversations/:id 删除写入的是会话级墓碑（版本号）
  for (const [id, version] of Object.entries(remote.deleted_sessions ?? {})) {
    const mine = byId.get(id)
    if (mine && version > getSessionVersion(id)) {
      await db.deleteSession(id)
      applyRemoteDeletes([id])
      setSessionVersion(id, version)
    }
  }
  if (pulled > 0) {
    const summaries = await db.loadSessionSummaries()
    useChatStore.setState((state) => ({
      sessions: summaries.slice().sort((a, b) => b.updatedAt - a.updatedAt),
      activeId: state.activeId,
    }))
  }
  writeCached(remote)
  return pulled
}

const KEY_SET_PUSH = 'chat-demo:sync-settings-push'
const KEY_SET_APPLIED = 'chat-demo:sync-settings-applied'
const SETTING_KEYS = ['themePreference', 'ttsVoice', 'thinking', 'search', 'safetyCheck', 'userMeta', 'autoSync', 'model'] as const

/** 收集本机偏好类设置（不含 API Key/位置/侧栏折叠——这些本机化更合理） */
const collectSettingsBlob = (): Record<string, unknown> => {
  const s = useSettings.getState()
  // The existing wire property accepts only zh-CN/en-US. Never turn a system
  // default into a fixed preference on a different device or older client.
  const out: Record<string, unknown> = s.localePreference === 'system' ? {} : { locale: s.localePreference }
  for (const k of SETTING_KEYS) out[k] = s[k]
  return out
}

/** 应用远端设置 blob：只动清单里的键，各 setter 自己维护存储与响应式状态 */
const applySettingsBlob = (blob: Record<string, unknown>): void => {
  const apply: Record<string, (v: unknown) => void> = {
    locale: applySyncedLocale,
    themePreference: (v) => setThemePreference(v as ThemePreference),
    ttsVoice: (v) => setTtsVoice(v as TtsVoice),
    thinking: (v) => setThinking(v === true),
    search: (v) => setSearch(v === true),
    safetyCheck: (v) => setSafetyCheck(v === true),
    userMeta: (v) => setUserMeta(v === true),
    autoSync: (v) => setAutoSync(v === true),
    model: (v) => setModel(v as ChatModel),
  }
  for (const [k, fn] of Object.entries(apply)) {
    if (k in blob) fn(blob[k])
  }
}

/** 设置同步：本地改过先推；远端有新 blob 再应用（blob 级后保存者胜） */
const settingsSyncStep = async (): Promise<'pushed' | 'applied' | 'uptodate'> => {
  const localBlob = collectSettingsBlob()
  const localStr = JSON.stringify(localBlob)
  if (localStr !== localStorage.getItem(KEY_SET_PUSH)) {
    const r = await fetch(`${SYNC_BASE}/settings`, {
      method: 'POST', headers: { 'Content-Type': 'application/json' }, body: localStr,
    })
    if (!r.ok) {
      if (isFamilyEdition() && r.status === 401) redirectToLogin()
      throw new Error('HTTP ' + r.status)
    }
    const j = await r.json()
    localStorage.setItem(KEY_SET_PUSH, localStr)
    localStorage.setItem(KEY_SET_APPLIED, j.updatedAt)
    return 'pushed'
  }
  const remote = (await fetchJSON(`${SYNC_BASE}/settings`)) as { updatedAt: string | null; blob: Record<string, unknown> | null }
  if (remote.blob != null && remote.updatedAt !== localStorage.getItem(KEY_SET_APPLIED)) {
    applySettingsBlob(remote.blob)
    localStorage.setItem(KEY_SET_APPLIED, remote.updatedAt ?? '')
    localStorage.setItem(KEY_SET_PUSH, JSON.stringify(remote.blob))
    return 'applied'
  }
  return 'uptodate'
}

export type SyncResult = 'pushed' | 'pulled' | 'uptodate' | 'skipped' | 'failed'

let syncing = false
let lastSyncedAt = 0
let initialSyncStarted = false
/** 立即同步与 3s 首次 tick 的去重窗口：一次完成后的 5s 内不再自动重复拉 */
const SYNC_DEDUPE_MS = 5000
let autoSyncStopped = false
/** W-14（令 #052）：停用自动同步（删除数据/注销后防止 30s tick 把本地会话推回服务器；整页跳转后自然重置） */
export const stopAutoSync = (): void => {
  autoSyncStopped = true
}

const runSync = async (force: boolean): Promise<SyncResult> => {
  if (!syncOriginAllowed) return 'skipped'
  if (autoSyncStopped) return 'skipped'
  // BYOK 模式无服务器同步（历史全本地）
  if (isFamilyEdition() && getMode() === 'byok') return 'skipped'
  // P1-1（令 #037）：family 平台模式=登录态（Cookie）判定，不再依赖 apiKey（family 下 apiKey 恒空=同步永 no-op）；
  // main 自用线仍要求 apiKey。
  if (!isFamilyEdition() && !useSettings.getState().apiKey) return 'skipped'
  // force=用户主动 syncNow：即使关闭自动同步也执行；账号模式自动同步恒开
  if (!force && !isFamilyEdition() && !useSettings.getState().autoSync) return 'skipped'
  if (!useChatStore.getState().ready) return 'skipped'
  if (syncing) return 'skipped'
  if (!force && Date.now() - lastSyncedAt < SYNC_DEDUPE_MS) return 'skipped'
  syncing = true
  try {
    // 账号模式先拉会话清单/正文（/me/conversations），避免 manifest 后的 chunk 下载把
    // 「ready 后 1s 内出现 conversations 请求」拖慢；随后再拉 manifest/chunks 合并
    const pulledConversations = isFamilyEdition() ? await pullConversationsV2() : 0
    // P0-2：先 pull 后 push（新设备先拿到远端，避免误判冲突）
    const pulled = await pullChanged()
    // 令 #063（同步 v2）：普通聊天由服务端记录，禁止周期性 push；只剩导入/元数据变更主动上传
    const pushed = isSyncV2() ? 0 : await pushChanged()
    try {
      await settingsSyncStep()
    } catch { /* 设置同步失败不影响会话同步 */ }
    if (pushed > 0) return 'pushed'
    if (pulled > 0 || pulledConversations > 0) return 'pulled'
    return 'uptodate'
  } catch {
    // 最外层吞掉：单轮失败不影响后续 tick
    return 'failed'
  } finally {
    syncing = false
    lastSyncedAt = Date.now()
  }
}

/** 打开时对齐一次；此后每 30 秒与回到前台时：先拉远端更新。 */
export const autoSyncOnce = (): Promise<SyncResult> => runSync(false)

/** 用户主动同步：跳过自动开关与 5s 去重，直接 manifest + conversations */
export const syncNow = (): Promise<SyncResult> => runSync(true)

/**
 * ready（登录/刷新后 store 初始化完成）立即拉一次，不等 3s/30s；
 * 失败 2s 后重试一次。账号模式同步恒开（旧 localStorage false 在此迁移），自用线仍尊重开关。
 */
export const syncOnReady = (): void => {
  if (initialSyncStarted) return
  if (!syncOriginAllowed) return
  if (autoSyncStopped) return
  if (isFamilyEdition() && getMode() === 'byok') return
  if (isFamilyEdition()) {
    // 账号模式恒开：把旧的 localStorage false 迁移为 true
    setAutoSync(true)
  }
  if (!useSettings.getState().autoSync) return
  if (!useChatStore.getState().ready) return
  initialSyncStarted = true
  const attempt = async (retried: boolean): Promise<void> => {
    const result = await syncNow()
    if (result === 'failed' && !retried) {
      window.setTimeout(() => void attempt(true), 2000)
    }
  }
  void attempt(false)
}

let started = false
export const startAutoSync = (): void => {
  // BYOK 模式零服务器同步：不挂载任何定时器（防 manifest/chunk 请求外泄）
  if (isFamilyEdition() && getMode() === 'byok') return
  if (started) return
  started = true
  const tick = () => { void autoSyncOnce() }
  setTimeout(tick, 3000)
  setInterval(tick, 30_000)
  document.addEventListener('visibilitychange', () => {
    if (document.visibilityState === 'visible') setTimeout(tick, 500)
  })
}

const KEY_UNSYNCED = 'chat-demo:unsynced-imports'

/** 读取"导入后未同步"会话 id（失败重试耗尽时记下，供手动重试入口展示） */
export const readUnsyncedImports = (): string[] => {
  try {
    const raw = localStorage.getItem(KEY_UNSYNCED)
    const parsed = raw ? (JSON.parse(raw) as unknown) : []
    return Array.isArray(parsed) ? parsed.filter((id): id is string => typeof id === 'string') : []
  } catch {
    return []
  }
}

const writeUnsyncedImports = (ids: string[]): void => {
  try {
    if (ids.length === 0) {
      localStorage.removeItem(KEY_UNSYNCED)
    } else {
      localStorage.setItem(KEY_UNSYNCED, JSON.stringify(ids))
    }
  } catch {
    // 存储不可用时仅本会话内失效
  }
}

/**
 * W-6（令 #019）：导入完成后对变更会话一次性推送（不做周期推送依赖）。
 * 仅 platform 模式且已登录（apiKey 存在）；逐会话 POST /sync/push-chunk?id=&updatedAt=，
 * 每会话最多重试 3 次（退避 1s/2s）；重试耗尽记入"未同步"清单（手动重试入口读取）。
 */
export const pushImportedSessions = async (
  ids: string[]
): Promise<{ pushed: number; failed: string[] }> => {
  if (ids.length === 0) return { pushed: 0, failed: [] }
  if (!syncOriginAllowed) return { pushed: 0, failed: [] }
  if (isFamilyEdition() && getMode() === 'byok') return { pushed: 0, failed: [] }
  // P1-1 同修：family 平台模式=登录态判定；main 需 apiKey
  if (!isFamilyEdition() && !useSettings.getState().apiKey) return { pushed: 0, failed: [] }
  const failed: string[] = []
  let pushed = 0
  for (const id of ids) {
    let done = false
    for (let attempt = 0; attempt < 3 && !done; attempt++) {
      try {
        const session = await db.loadSession(id)
        if (!session) {
          done = true
          break
        }
        const summary = useChatStore.getState().sessions.find((s) => s.id === id)
        const blob = await exportArchive([{ ...session, ...(summary ?? {}) }])
        const r = await fetch(
          `${SYNC_BASE}/push-chunk?id=${encodeURIComponent(id)}&updatedAt=${session.updatedAt}`,
          { method: 'POST', headers: { 'Content-Type': 'application/zip' }, body: blob }
        )
        if (r.ok) {
          pushed++
          done = true
          console.info('[import-sync]', JSON.stringify({ id, ok: true, attempt: attempt + 1 }))
          break
        }
        if (isFamilyEdition() && r.status === 401) {
          redirectToLogin()
          done = true
          break
        }
      } catch {
        // 网络错误同样重试
      }
      await new Promise((resolve) => setTimeout(resolve, attempt === 0 ? 1000 : 2000))
    }
    if (!done) {
      failed.push(id)
      console.info('[import-sync]', JSON.stringify({ id, ok: false }))
    }
  }
  const merged = [...new Set([...readUnsyncedImports().filter((id) => !ids.includes(id)), ...failed])]
  writeUnsyncedImports(merged)
  return { pushed, failed }
}

/** 手动重试入口：重新推送未同步清单 */
export const retryUnsyncedImports = async (): Promise<{ pushed: number; failed: string[] }> => {
  const pending = readUnsyncedImports()
  return pushImportedSessions(pending)
}

// —— v2 会话正文（服务端权威）：GET /api/v1/me/conversations[/:id] ——
type WireAttachment = {
  type: 'image' | 'document'
  file_id: string
  name?: string
  mime?: string
  size?: number
  /** 仅存储、不送模型；兼容 snake/camel 与 file-local- 前缀推断 */
  local_only?: boolean
  localOnly?: boolean
}
type TurnContentPart =
  | { type: 'text'; text: string }
  | ({ type: 'image' | 'document'; source: { type: 'file'; file_id: string } } & Omit<
      WireAttachment,
      'type' | 'file_id'
    >)
type ConversationTurn = {
  role: string
  text: string
  at?: string
  id?: string
  content?: TurnContentPart[]
  attachments?: WireAttachment[]
  stopped?: boolean
}
type ConversationDoc = {
  id: string
  title?: string | null
  updated_at?: string | null
  pinned?: boolean
  turns?: ConversationTurn[]
  /** 服务端按会话汇总 token；缺省=服务端暂无该会话用量 */
  tokens_total?: number
  tokens_display?: string
}
type ConversationItem = {
  id: string
  title?: string | null
  updated_at?: string | null
  pinned?: boolean
  turns?: number
  /** 服务端按会话汇总 token；缺省=服务端暂无该会话用量 */
  tokens_total?: number
  tokens_display?: string
}

const conversationApi = async <T>(path: string): Promise<T | null> => {
  if (!isFamilyEdition() || getMode() === 'byok') {
    return null
  }
  try {
    const { apiFetch } = await import('../family/account.js')
    return (await apiFetch(path, undefined, { silent: true })) as T
  } catch {
    return null
  }
}

/** 服务端会话清单（v2；items 含 updated_at，不含正文） */
export const listServerConversations = async (): Promise<ConversationItem[] | null> => {
  const body = await conversationApi<{ items?: ConversationItem[] }>('me/conversations')
  return Array.isArray(body?.items) ? body.items : null
}

type SessionTokenUsage = { tokensTotal: number; tokensDisplay?: string }

/** 服务端按会话 token 汇总（新 gate：GET /api/v1/me/usage/sessions）；旧 gate 返回 null */
const listServerSessionUsage = async (): Promise<Map<string, SessionTokenUsage> | null> => {
  const body = await conversationApi<{
    sessions?: Record<string, { tokens_total?: unknown; tokens_display?: unknown }>
  }>('me/usage/sessions')
  if (!body?.sessions || typeof body.sessions !== 'object') {
    return null
  }
  const out = new Map<string, SessionTokenUsage>()
  for (const [id, value] of Object.entries(body.sessions)) {
    if (!id || !value) {
      continue
    }
    const tokens = serverTokens(value)
    if (tokens.tokensTotal !== undefined) {
      out.set(id, {
        tokensTotal: tokens.tokensTotal,
        ...(tokens.tokensDisplay ? { tokensDisplay: tokens.tokensDisplay } : {}),
      })
    }
  }
  return out
}

/** 服务端 turns 的附件（content 内 image/document + attachments）还原为本地 files */
const attachmentsOf = (turn: ConversationTurn): FileAttachment[] => {
  const out: FileAttachment[] = []
  const seen = new Set<string>()
  const push = (
    type: 'image' | 'document',
    fileId: string,
    meta?: {
      name?: string
      mime?: string
      size?: number
      local_only?: boolean
      localOnly?: boolean
    }
  ) => {
    if (!fileId || seen.has(fileId)) {
      return
    }
    seen.add(fileId)
    const localOnly =
      meta?.local_only === true || meta?.localOnly === true || fileId.startsWith('file-local-')
    out.push({
      id: fileId,
      serverId: fileId,
      name: meta?.name || (type === 'image' ? '图片' : '附件'),
      size: meta?.size ?? 0,
      isImage: type === 'image',
      mimeType: meta?.mime ?? '',
      ...(localOnly ? { localOnly: true } : {}),
    })
  }
  for (const part of turn.content ?? []) {
    if (part.type === 'image' || part.type === 'document') {
      push(part.type, part.source?.file_id, part)
    }
  }
  for (const item of turn.attachments ?? []) {
    push(item.type, item.file_id, item)
  }
  return out
}

const turnText = (turn: ConversationTurn): string =>
  turn.text ||
  (turn.content ?? [])
    .filter((part): part is { type: 'text'; text: string } => part.type === 'text')
    .map((part) => part.text)
    .join(String.fromCharCode(10))

const visibleTexts = (session: Session): string[] =>
  getVisibleMessages(normalizeSession(session)).map((message) =>
    message.role === 'user'
      ? message.content
      : message.blocks
          .filter((block) => block.type === 'text')
          .map((block) => (block.type === 'text' ? block.text : ''))
          .join(String.fromCharCode(10))
  )

/** #141：服务端续跑完成时，把缺少的后缀补到本地最后一条 assistant 的最后一个文本块，保留思考/搜索/引用。 */
const appendAssistantSuffix = (message: Message, suffix: string): Message => {
  if (message.role !== 'assistant') {
    return message
  }
  const blocks = message.blocks.slice()
  let lastText = -1
  for (let i = blocks.length - 1; i >= 0; i -= 1) {
    if (blocks[i].type === 'text') {
      lastText = i
      break
    }
  }
  if (lastText >= 0) {
    const block = blocks[lastText]
    if (block.type === 'text') {
      blocks[lastText] = { ...block, text: block.text + suffix }
    }
  } else {
    blocks.push({ type: 'text', text: suffix })
  }
  return { ...message, status: 'done', blocks }
}

const turnTexts = (turns: ConversationTurn[]): string[] =>
  turns.map((turn) => turnText(turn)).filter((text) => !!text)

const sameTexts = (existing: Session, turns: ConversationTurn[]): boolean => {
  const texts = turnTexts(turns)
  const local = visibleTexts(existing)
  return texts.length > 0 && texts.length === local.length && texts.every((text, index) => text === local[index])
}

/** 服务端按会话 token 字段（刷新拉取；0/缺省不写入，保留本机台账回退） */
const serverTokens = (src: { tokens_total?: unknown; tokens_display?: unknown }): Partial<Session> => {
  const total = Number(src.tokens_total)
  if (!Number.isFinite(total) || total <= 0) {
    return {}
  }
  return {
    tokensTotal: Math.floor(total),
    ...(typeof src.tokens_display === 'string' && src.tokens_display.trim()
      ? { tokensDisplay: src.tokens_display.trim() }
      : {}),
  }
}

/** 把服务端 turns 还原成本地会话树（线性、角色交替、单一选中路径）；本地已有相同文本时保留富结构 */
const sessionFromConversation = (
  doc: ConversationDoc,
  existing: Session | null
): Session => {
  // gate 的 turns 会把 latest_reminder 等辅助角色也记进来（请求里的角色原样落盘）：
  // 只有 user/assistant 属于用户可见对话，其余角色丢弃；纯附件 turn 也保留
  const turns = (doc.turns ?? []).filter(
    (turn) =>
      (turn.role === 'user' || turn.role === 'assistant') &&
      (!!turnText(turn) || attachmentsOf(turn).length > 0)
  )
  const serverAt = Date.parse(doc.updated_at ?? '') || 0
  if (existing && sameTexts(existing, turns)) {
    // 文本一致：保留本地的图片/工具块等富信息，只对齐标题/置顶/停止状态与时间
    // 服务端标题非空时以服务端为准（同 updatedAt 时本地旧标题也应被回写）
    const serverTitle = (doc.title ?? '').trim()
    let messages = existing.messages
    const lastAssistantStopped =
      [...turns].reverse().find((turn) => turn.role === 'assistant')?.stopped === true
    if (lastAssistantStopped) {
      const index = messages.map((message) => message.role).lastIndexOf('assistant')
      if (index >= 0 && messages[index].role === 'assistant' && messages[index].status !== 'stopped') {
        messages = messages.map((message, i) =>
          i === index ? { ...message, status: 'stopped' as const } : message
        )
      }
    }
    return {
      ...existing,
      title: serverTitle || existing.title || '',
      pinned: doc.pinned ?? existing.pinned,
      updatedAt: Math.max(existing.updatedAt, serverAt || existing.updatedAt),
      ...serverTokens(doc),
      ...(messages === existing.messages ? {} : { messages }),
    }
  }
  // 云端按分片记录文件；同一会话重新对齐时保留本机已有的附件分组。
  const splitSources = new Map<string, SplitFileSource>()
  for (const message of existing?.messages ?? []) {
    if (message.role !== 'user') continue
    for (const file of message.files) {
      if (file.serverId && file.splitSource) splitSources.set(file.serverId, file.splitSource)
    }
  }
  const messages: Message[] = []
  let parentId: string | null = null
  turns.forEach((turn, index) => {
    const at = Date.parse(turn.at ?? '') || serverAt || Date.now()
    const id = turn.id ? `srv-${turn.id}` : `srv-${index}-${turn.role}`
    const text = turnText(turn)
    if (turn.role === 'user') {
      messages.push({
        id,
        role: 'user',
        content: text,
        files: attachmentsOf(turn).map((file) => {
          const splitSource = file.serverId ? splitSources.get(file.serverId) : undefined
          return splitSource ? { ...file, splitSource } : file
        }),
        createdAt: at,
        parentId,
      })
    } else {
      messages.push({
        id,
        role: 'assistant',
        status: turn.stopped ? 'stopped' : 'done',
        createdAt: at,
        parentId,
        model: null,
        prefix: false,
        thinking: false,
        search: false,
        blocks: [{ type: 'text', text }],
      })
    }
    if (parentId) {
      const parent = messages.find((message) => message.id === parentId)
      if (parent) {
        parent.selectedChildId = id
      }
    }
    parentId = id
  })
  return {
    id: doc.id,
    title: doc.title ?? '',
    pinned: doc.pinned === true,
    createdAt: messages[0]?.createdAt ?? serverAt ?? Date.now(),
    updatedAt: serverAt || Date.now(),
    rootMessageId: messages[0]?.id ?? null,
    messages,
    ...serverTokens(doc),
  }
}

/** 应用服务端会话正文到本地（turns 权威；同文本保留本地富结构）；返回是否落库 */
export const applyConversation = async (
  doc: ConversationDoc,
  force = false,
  assertCurrent?: () => void
): Promise<boolean> => {
  if (autoSyncStopped) {
    return false // 删除数据/注销后已停同步：禁止任何迟到拉取回写
  }
  const streaming = useChatStore.getState().streaming
  if (!force && Object.hasOwn(streaming, doc.id)) {
    return false // 本机正在生成，避免覆盖流式内容（409 恢复显式 force）
  }
  const existingRaw = await db.loadSession(doc.id)
  const wasInterrupted =
    !!existingRaw &&
    existingRaw.messages.some(
      (message) =>
        message.role === 'assistant' &&
        (message.status === 'pending' || message.status === 'streaming')
    )
  // 刷新/重载后先把本地 pending 半条标 stopped，再做服务端对齐，避免 pending 卡死
  const existing = existingRaw ? settleInterruptedSession(existingRaw) : null
  const next = sessionFromConversation(doc, existing ?? null)
  // 详情接口暂未带 token 时，保留列表已拉到的服务端汇总
  if (existing && next.tokensTotal === undefined && existing.tokensTotal !== undefined) {
    next.tokensTotal = existing.tokensTotal
    next.tokensDisplay = existing.tokensDisplay
  }
  // #141：网页关标签后 gate 继续生成，重开时服务端 assistant 比本地 stopped 前缀更长且前缀一致：
  // 补后缀并保留本地思考/搜索/引用，不整条替换。
  const lastLocalForContinuation = existing?.messages[existing.messages.length - 1]
  const serverAssistants = (doc.turns ?? []).filter(
    (turn) => turn.role === 'assistant' && !!turnText(turn)
  )
  const serverLastAssistant = serverAssistants[serverAssistants.length - 1]
  if (
    existing &&
    lastLocalForContinuation?.role === 'assistant' &&
    lastLocalForContinuation.status === 'stopped' &&
    serverLastAssistant
  ) {
    const serverUsers = (doc.turns ?? []).filter((turn) => turn.role === 'user').length
    const localUsers = existing.messages.filter((message) => message.role === 'user').length
    const localText = visibleTexts(existing).at(-1) ?? ''
    const serverText = turnText(serverLastAssistant)
    if (
      serverUsers <= localUsers &&
      serverText.length > localText.length &&
      serverText.startsWith(localText)
    ) {
      const suffix = serverText.slice(localText.length)
      const merged: Session = {
        ...existing,
        messages: existing.messages.map((message) =>
          message.id === lastLocalForContinuation.id
            ? appendAssistantSuffix(message, suffix)
            : message
        ),
        ...serverTokens(doc),
        title: next.title || existing.title,
        pinned: doc.pinned === undefined ? existing.pinned : doc.pinned === true,
        updatedAt: Math.max(existing.updatedAt, next.updatedAt),
      }
      assertCurrent?.()
      await db.saveSession(merged, [])
      const summaries = await db.loadSessionSummaries()
      assertCurrent?.()
      useChatStore.setState((state) => ({
        sessions: summaries.slice().sort((a, b) => b.updatedAt - a.updatedAt),
        sessionCache: Object.hasOwn(state.sessionCache, doc.id)
          ? { ...state.sessionCache, [doc.id]: merged }
          : state.sessionCache,
        activeId: state.activeId,
      }))
      return true
    }
  }
  // P0 停止生成：本地最后一条是 stopped assistant 时，服务端同轮（无新 user turn）
  // 的完整回答/仅 user turn 都不得覆盖本地已生成部分；只允许标题/置顶/时间对齐。
  const lastLocal = existing?.messages[existing.messages.length - 1]
  if (
    existing &&
    lastLocal?.role === 'assistant' &&
    (lastLocal.status === 'stopped' || lastLocal.status === 'error')
  ) {
    const serverUsers = (doc.turns ?? []).filter((turn) => turn.role === 'user').length
    const localUsers = existing.messages.filter((message) => message.role === 'user').length
    // 刷新恢复的 pending：服务端已有完整 assistant 时按服务端对齐；error 则保留本地错误条。
    const serverHasAssistant = (doc.turns ?? []).some(
      (turn) => turn.role === 'assistant' && (!!turnText(turn) || attachmentsOf(turn).length > 0)
    )
    const preserveLocal =
      lastLocal.status === 'error' || !wasInterrupted || !serverHasAssistant
    if (serverUsers <= localUsers && preserveLocal) {
      const merged: Session = {
        ...existing,
        ...serverTokens(doc),
        title: next.title || existing.title,
        pinned: doc.pinned === undefined ? existing.pinned : doc.pinned === true,
        updatedAt: Math.max(existing.updatedAt, next.updatedAt),
      }
      if (
        merged.title === existing.title &&
        merged.pinned === existing.pinned &&
        merged.updatedAt === existing.updatedAt &&
        merged.tokensTotal === existing.tokensTotal &&
        merged.tokensDisplay === existing.tokensDisplay
      ) {
        return false
      }
      assertCurrent?.()
      await db.saveSession(merged, [])
      const summaries = await db.loadSessionSummaries()
      assertCurrent?.()
      useChatStore.setState((state) => ({
        sessions: summaries.slice().sort((a, b) => b.updatedAt - a.updatedAt),
        sessionCache: Object.hasOwn(state.sessionCache, doc.id)
          ? { ...state.sessionCache, [doc.id]: merged }
          : state.sessionCache,
        activeId: state.activeId,
      }))
      return true
    }
  }
  const titleChanged = !!existing && next.title !== existing.title
  const pinnedChanged = !!existing && doc.pinned !== undefined && doc.pinned !== !!existing.pinned
  const statusChanged = !!existing && next.messages !== existing.messages
  const incomingTokens = serverTokens(doc)
  const tokensChanged =
    !!existing &&
    ((incomingTokens.tokensTotal ?? existing.tokensTotal) !== existing.tokensTotal ||
      (incomingTokens.tokensDisplay ?? existing.tokensDisplay) !== existing.tokensDisplay)
  if (
    existing &&
    existing.updatedAt >= next.updatedAt &&
    sameTexts(existing, doc.turns ?? []) &&
    !titleChanged &&
    !pinnedChanged &&
    !statusChanged &&
    !tokensChanged
  ) {
    return false
  }
  assertCurrent?.()
  await db.saveSession(next, [])
  const summaries = await db.loadSessionSummaries()
  assertCurrent?.()
  useChatStore.setState((state) => ({
    sessions: summaries.slice().sort((a, b) => b.updatedAt - a.updatedAt),
    sessionCache: Object.hasOwn(state.sessionCache, doc.id)
      ? { ...state.sessionCache, [doc.id]: next }
      : state.sessionCache,
    activeId: state.activeId,
  }))
  return true
}

/** 拉取单个服务端会话正文（409 恢复 / 发送后拉齐）；返回服务端已知版本或 null */
export const pullConversationNow = async (id: string, force = false): Promise<number | null> => {
  const doc = await conversationApi<ConversationDoc>(`me/conversations/${encodeURIComponent(id)}`)
  if (!doc) {
    return null
  }
  await applyConversation(doc, force)
  const remote = await fetchManifest()
  const version = remote.session_versions?.[id] ?? remote.sessions[id]?.version ?? getSessionVersion(id)
  return version ?? 0
}

type TokenChange = { id: string; tokensTotal: number; tokensDisplay?: string }

const applyTokenChanges = async (changes: Map<string, TokenChange>): Promise<void> => {
  if (changes.size === 0) {
    return
  }
  await Promise.all(
    [...changes.values()].map((change) =>
      db.updateSessionTokens(change.id, change.tokensTotal, change.tokensDisplay).catch(() => undefined)
    )
  )
  useChatStore.setState((state) => ({
    sessions: state.sessions.map((session) => {
      const change = changes.get(session.id)
      return change
        ? {
            ...session,
            tokensTotal: change.tokensTotal,
            tokensDisplay: change.tokensDisplay,
          }
        : session
    }),
  }))
}

/** 周期性 v2 拉取：清单过滤后并发拉正文（最多 6 路），返回落库数 */
const pullConversationsV2Inner = async (): Promise<number> => {
  await purgeTombstonedLocal()
  const [items, usage] = await Promise.all([listServerConversations(), listServerSessionUsage()])
  if (!items && !usage) {
    return 0
  }
  const tombstones = readTombstones()
  const local = new Map(useChatStore.getState().sessions.map((session) => [session.id, session]))
  // 服务端 token 优先（usage/sessions 汇总 + 会话清单加法字段）；不重拉正文也刷新列表
  const tokenChanges = new Map<string, TokenChange>()
  const considerTokens = (id: string, tokens: Partial<Session>) => {
    if (!id || tombstones[id] !== undefined || tokens.tokensTotal === undefined) {
      return
    }
    const mine = local.get(id)
    if (mine && mine.tokensTotal === tokens.tokensTotal && mine.tokensDisplay === tokens.tokensDisplay) {
      return
    }
    tokenChanges.set(id, {
      id,
      tokensTotal: tokens.tokensTotal,
      ...(tokens.tokensDisplay ? { tokensDisplay: tokens.tokensDisplay } : {}),
    })
  }
  for (const [id, tokens] of usage ?? []) {
    considerTokens(id, { tokensTotal: tokens.tokensTotal, ...(tokens.tokensDisplay ? { tokensDisplay: tokens.tokensDisplay } : {}) })
  }
  for (const item of items ?? []) {
    considerTokens(item.id, serverTokens(item))
  }
  await applyTokenChanges(tokenChanges)
  if (!items) {
    return 0
  }
  const pending: string[] = []
  for (const item of items) {
    const id = item.id
    if (!id || tombstones[id] !== undefined) {
      continue
    }
    const serverAt = Date.parse(item.updated_at ?? '') || 0
    const mine = local.get(id)
    if (mine && serverAt > 0 && mine.updatedAt > serverAt) {
      continue
    }
    if (mine && serverAt > 0 && mine.updatedAt === serverAt) {
      // 同毫秒：正文不重拉，但服务端标题/置顶不同时必须继续拉取并回写
      const serverTitle = (item.title ?? '').trim()
      const serverPinned = item.pinned === undefined ? !!mine.pinned : item.pinned === true
      if ((!serverTitle || serverTitle === mine.title) && serverPinned === !!mine.pinned) {
        continue
      }
    }
    pending.push(id)
  }
  let pulled = 0
  let cursor = 0
  const worker = async () => {
    for (;;) {
      const index = cursor
      cursor += 1
      if (index >= pending.length) {
        return
      }
      const id = pending[index]
      const doc = await conversationApi<ConversationDoc>(`me/conversations/${encodeURIComponent(id)}`)
      if (doc && (await applyConversation(doc))) {
        pulled += 1
      }
    }
  }
  await Promise.all(Array.from({ length: Math.min(6, pending.length) }, worker))
  // 正文新拉回的会话也要带上服务端 token 汇总
  await applyTokenChanges(tokenChanges)
  return pulled
}

let conversationsPull: Promise<number> | null = null
/** 单飞：ready 拉与周期拉重叠时共享同一次会话正文拉取，避免双池并发 */
export const pullConversationsV2 = (): Promise<number> => {
  if (conversationsPull) {
    return conversationsPull
  }
  conversationsPull = pullConversationsV2Inner().finally(() => {
    conversationsPull = null
  })
  return conversationsPull
}

const applySessionChunk = async (response: Response, id: string, assertCurrent?: () => void) => {
  const version = chunkVersion(response)
  if (!assertCurrent && version !== null) {
    setSessionVersion(id, version)
  }
  await mergeChunk(await response.blob(), id, assertCurrent).catch((error) => {
    if (assertCurrent) {
      throw error
    }
  })
  assertCurrent?.()
  if (assertCurrent && version !== null) {
    setSessionVersion(id, version)
  }
  // 已加载会话：库/缓存同步刷新（与 pullChanged 同一纪律）
  const { sessionCache, streaming } = useChatStore.getState()
  if (Object.hasOwn(sessionCache, id) && (!assertCurrent || !Object.hasOwn(streaming, id))) {
    const fresh = await db.loadSession(id)
    assertCurrent?.()
    if (fresh) {
      useChatStore.setState((state) => ({
        sessionCache: { ...state.sessionCache, [id]: fresh },
      }))
    }
  }
  const summaries = await db.loadSessionSummaries()
  assertCurrent?.()
  useChatStore.setState((state) => ({
    sessions: summaries.slice().sort((a, b) => b.updatedAt - a.updatedAt),
    activeId: state.activeId,
  }))
  return version
}

/** Restore a private share copy before creating its deterministic ID on this device. */
export const restoreShareFork = async (
  id: string,
  signal: AbortSignal,
  assertCurrent: () => void
): Promise<void> => {
  const assertCanApply = () => {
    assertCurrent()
    if (autoSyncStopped) {
      throw new Error('Share conversation cannot be applied')
    }
  }
  const options: RequestInit = { cache: 'no-store', signal }
  const encodedId = encodeURIComponent(id)
  assertCanApply()
  const doc = await apiFetch(`me/conversations/${encodedId}`, options).catch((error: unknown) => {
    if (error instanceof FamilyApiError && error.status === 404) {
      return null
    }
    throw error
  }) as ConversationDoc | null
  assertCanApply()
  if (doc !== null) {
    if (doc.id !== id || !Array.isArray(doc.turns) || doc.turns.length === 0) {
      throw new Error('Invalid share conversation')
    }
    await applyConversation(doc, false, assertCanApply)
  } else {
    // A fork without a follow-up can exist only in the sync archive.
    const response = await fetch(`${SYNC_BASE}/chunk?id=${encodedId}`, options)
    assertCanApply()
    if (response.status === 404) {
      const remote = (await fetchJSON(`${SYNC_BASE}/manifest`, options)) as RemoteManifest
      assertCanApply()
      if (Object.hasOwn(remote.sessions, id) || Object.hasOwn(remote.session_versions ?? {}, id)) {
        throw new Error('Share conversation listed without content')
      }
      return
    }
    if (response.status === 401) {
      redirectToLogin()
      throw new FamilyApiError('UNAUTHORIZED', '', 401)
    }
    if (!response.ok) {
      throw new Error('Share conversation archive unavailable')
    }
    await applySessionChunk(response, id, assertCanApply)
  }
  assertCanApply()
  if (!(await db.loadSession(id))) {
    throw new Error('Share conversation unavailable in local history')
  }
}

/** Read and apply the confirmed import body before opening it. */
export const pullImportedSession = async (id: string, assertCurrent: () => void): Promise<void> => {
  const assertCanApply = () => {
    assertCurrent()
    if (autoSyncStopped) {
      throw new Error('Imported session cannot be applied')
    }
  }
  assertCanApply()
  const response = await fetch(`${SYNC_BASE}/chunk?id=${encodeURIComponent(id)}`, {
    cache: 'no-store',
    signal: AbortSignal.timeout(30_000),
  })
  if (!response.ok) {
    throw new Error('Imported session content unavailable')
  }
  assertCanApply()
  await applySessionChunk(response, id, assertCanApply)
  if (!useChatStore.getState().sessions.some((session) => session.id === id)) {
    throw new Error('Imported session unavailable in local history')
  }
}

/**
 * 令 #063（同步 v2）：强制拉取单个会话（409 冲突恢复 / 发送后拉齐 / 元数据上传前对齐）。
 * 返回服务端当前版本；失败返回 null（调用方按现状继续，不阻塞本地操作）。
 */
export const pullSessionNow = async (id: string): Promise<number | null> => {
  try {
    const r = await fetch(`${SYNC_BASE}/chunk?id=${encodeURIComponent(id)}`)
    const version = r.ok ? await applySessionChunk(r, id) : null
    if (version !== null) {
      return version
    }
    const remote = await fetchManifest()
    const info = remote.sessions[id]
    // 只有云端确实有该会话才回版本；未知会话回 null（409 恢复据此判断是否真的拉到内容）
    return info ? (info.version ?? 0) : null
  } catch {
    return null
  }
}

/**
 * 令 #063：元数据变更（重命名/置顶）主动上传。
 * v2 下先拉齐云端内容，再把本地元数据重新盖上并推送，避免旧快照覆盖云端新增消息。
 */
export const pushSessionMeta = async (
  id: string,
  meta: { title?: string; pinned?: boolean }
): Promise<void> => {
  if (!isSyncV2()) {
    return
  }
  try {
    // v2 正文权威=服务端 turns；先拉齐再盖元数据（v1 无 conversations，自然返回 null）
    const synced = await pullConversationNow(id)
    if (synced === null) {
      await pullSessionNow(id)
    }
    const { applySessionMeta } = await import('./store.js')
    applySessionMeta(id, meta)
    const blob = await exportOneSession(id)
    const session = await db.loadSession(id)
    if (!session) {
      return
    }
    const r = await fetch(
      `${SYNC_BASE}/push-chunk?id=${encodeURIComponent(id)}&updatedAt=${session.updatedAt}`,
      { method: 'POST', headers: { 'Content-Type': 'application/zip' }, body: blob }
    )
    if (!r.ok && isFamilyEdition() && r.status === 401) {
      redirectToLogin()
    }
  } catch (error) {
    console.info('[sync-meta]', JSON.stringify({ id, ok: false, error: String(error) }))
  }
}

/** 令 #063：发送完成后按版本拉齐（v2；服务端会话为正文权威，拉 turns 即本地对齐） */
export const syncAfterSend = (id: string): void => {
  if (!isSyncV2()) {
    return
  }
  void pullConversationNow(id)
}

/** 令 #063：服务端导入完成/需要立即对齐时，强制跑一轮「拉取云端变化」 */
export const pullCloudNow = async (): Promise<number> => {
  if (!syncOriginAllowed) {
    return 0
  }
  const chunks = await pullChanged()
  const conversations = isSyncV2() ? await pullConversationsV2() : 0
  return chunks + conversations
}

/** 供服务端导入/迁移查询云端清单（带 v2 协议探测副作用） */
export const fetchServerManifest = async (): Promise<{
  sessions: Record<string, { updatedAt: number; at?: number; version?: number }>
  deleted: Record<string, number>
}> => {
  const remote = await fetchManifest()
  return { sessions: remote.sessions ?? {}, deleted: remote.deleted ?? {} }
}

/** 手动按钮（保留 v1 全量语义，用于整体备份/换机恢复） */
export const pushRemote = async (): Promise<number> => {
  if (!syncOriginAllowed) {
    throw new Error('同步未启用：当前部署未配置自有同步域')
  }
  if (isFamilyEdition() && getMode() === 'byok') {
    throw new Error('BYOK 模式无服务器同步')
  }
  const { exportHistory } = await import('./backup.js')
  const { blob } = await exportHistory()
  const r = await fetch(`${SYNC_BASE}/push`, { method: 'POST', headers: { 'Content-Type': 'application/zip' }, body: blob })
  if (!r.ok) {
    if (isFamilyEdition() && r.status === 401) redirectToLogin()
    throw new Error('HTTP ' + r.status)
  }
  return (await r.json()).version
}
export const pullRemote = async (): Promise<{ count: number }> => {
  if (!syncOriginAllowed) {
    throw new Error('同步未启用：当前部署未配置自有同步域')
  }
  if (isFamilyEdition() && getMode() === 'byok') {
    throw new Error('BYOK 模式无服务器同步')
  }
  const { importHistory } = await import('./backup.js')
  const r = await fetch(`${SYNC_BASE}/pull`)
  if (!r.ok) {
    if (isFamilyEdition() && r.status === 401) redirectToLogin()
    throw new Error('HTTP ' + r.status)
  }
  const count = await importHistory(new File([await r.blob()], 'sync.zip'))
  return { count }
}
