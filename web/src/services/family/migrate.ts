// BYOK → 平台账号迁移（令 #063）：显式同意、统计、逐会话分片上传、合并不覆盖、成功清本地、失败续传。
// 只在 family 构建有意义；平台模式下由向导调用。BYOK 模式下本模块只做统计与意图登记。
import { API_ORIGIN } from '../api/client.js'
import * as db from '../chat/db.js'
import { exportArchive } from '../chat/history/exportArchive.js'

const KEY_INTENT = 'chat-demo:migrate-intent'
const KEY_PROGRESS = 'chat-demo:migrate-progress'

export type MigrationStats = { sessions: number; messages: number; images: number }

export type MigrationProgress = { done: string[]; failed: string[]; updatedAt: number }

export type MigrationIntent = { consentedAt: number }

const readJSON = <T>(key: string): T | null => {
  try {
    const raw = localStorage.getItem(key)
    if (!raw) {
      return null
    }
    return JSON.parse(raw) as T
  } catch {
    return null
  }
}

const writeJSON = (key: string, value: unknown | null) => {
  try {
    if (value === null) {
      localStorage.removeItem(key)
    } else {
      localStorage.setItem(key, JSON.stringify(value))
    }
  } catch {
    // 忽略
  }
}

export const getMigrationIntent = (): MigrationIntent | null => readJSON<MigrationIntent>(KEY_INTENT)

/** 显式同意后登记意图（下一步去登录）；登录回来即可继续。 */
export const beginMigration = (): void => {
  writeJSON(KEY_INTENT, { consentedAt: Date.now() } satisfies MigrationIntent)
  writeJSON(KEY_PROGRESS, null)
}

export const clearMigrationIntent = (): void => {
  writeJSON(KEY_INTENT, null)
  writeJSON(KEY_PROGRESS, null)
}

export const hasPendingMigration = (): boolean => getMigrationIntent() !== null

export const getMigrationProgress = (): MigrationProgress | null =>
  readJSON<MigrationProgress>(KEY_PROGRESS)

const saveProgress = (progress: MigrationProgress): void => {
  progress.updatedAt = Date.now()
  writeJSON(KEY_PROGRESS, progress)
}

/** 统计本机会话/消息/图片引用（在 BYOK 本地库上计算）。 */
export const collectMigrationStats = async (): Promise<MigrationStats> => {
  const summaries = await db.loadSessionSummaries()
  let messages = 0
  let images = 0
  for (const summary of summaries) {
    const session = await db.loadSession(summary.id)
    if (!session) {
      continue
    }
    messages += session.messages.length
    for (const message of session.messages) {
      if (message.role === 'user') {
        images += message.files.filter((file) => file.isImage).length
      }
    }
  }
  return { sessions: summaries.length, messages, images }
}

/**
 * 迁移登录（gate #062）：POST /api/v1/auth/login，服务端 Set-Cookie。
 * 不走 /login 表单跳转——那条路会触发 W-13 的本地清理，迁移数据还没上传就被删掉。
 */
export const loginForMigration = async (email: string, password: string): Promise<void> => {
  let response: Response
  try {
    response = await fetch('/api/v1/auth/login', {
      method: 'POST',
      credentials: 'same-origin',
      headers: { 'X-Client': 'web', 'Content-Type': 'application/json' },
      body: JSON.stringify({ email, password }),
    })
  } catch {
    throw new Error('网络异常，无法登录')
  }
  if (!response.ok) {
    let message = response.status === 429 ? '尝试过于频繁，请稍后再试' : '邮箱或密码不正确'
    try {
      const body = (await response.json()) as { error?: { message?: string } }
      if (body?.error?.message) {
        message = body.error.message
      }
    } catch {
      // 非 JSON 错误体保留默认文案
    }
    throw new Error(message)
  }
}

/**
 * 执行迁移：逐会话导出官方归档并 push-chunk（分片=单会话），
 * 服务端已有同版或更新版本则跳过（合并不覆盖）；每成功一个立即落进度，失败保留续传。
 */
export const runMigration = async (
  onProgress: (state: { done: number; total: number; current: string | null }) => void
): Promise<{ ok: boolean; done: number; total: number; failed: string[] }> => {
  const summaries = await db.loadSessionSummaries()
  const total = summaries.length
  const progress = getMigrationProgress() ?? { done: [], failed: [], updatedAt: Date.now() }
  const doneSet = new Set(progress.done)
  progress.failed = []
  const sync = await import('../chat/syncRemote.js')
  // 云端清单：判断哪些会话服务端已有更新版本（合并不覆盖，避免旧快照盖掉云端）
  const manifest = await sync.fetchServerManifest()
  let done = progress.done.length
  const failed: string[] = []
  for (const summary of summaries) {
    if (doneSet.has(summary.id)) {
      continue
    }
    onProgress({ done, total, current: summary.title || summary.id })
    const remote = manifest.sessions[summary.id]
    if (remote && remote.updatedAt >= summary.updatedAt) {
      // 云端已有同版或更新：不覆盖，视为已迁移
      doneSet.add(summary.id)
      progress.done = [...doneSet]
      saveProgress(progress)
      done += 1
      continue
    }
    try {
      const session = await db.loadSession(summary.id)
      if (!session) {
        doneSet.add(summary.id)
        progress.done = [...doneSet]
        saveProgress(progress)
        done += 1
        continue
      }
      const blob = await exportArchive([{ ...session, ...summary }])
      const response = await fetch(
        `${API_ORIGIN}/sync/push-chunk?id=${encodeURIComponent(summary.id)}&updatedAt=${session.updatedAt}`,
        { method: 'POST', headers: { 'Content-Type': 'application/zip' }, body: blob }
      )
      if (!response.ok) {
        throw new Error(`HTTP ${response.status}`)
      }
      doneSet.add(summary.id)
      progress.done = [...doneSet]
      saveProgress(progress)
      done += 1
    } catch {
      failed.push(summary.id)
      progress.failed = failed
      saveProgress(progress)
    }
  }
  onProgress({ done, total, current: null })
  return { ok: failed.length === 0, done, total, failed }
}
