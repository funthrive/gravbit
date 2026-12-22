import { formatDate } from '../../utils/format.js'
import { ACCOUNT_DATA_EPOCH_KEY, getMode } from '../family/byok.js'
import * as db from './db.js'
import { mergeIntoHistory, replaceHistory, selectSession, useChatStore } from './store.js'
import type { Session } from './types.js'

import { BackupError } from './history/errors.js'
export { BackupError }

// 导入、导出与全部删除串行处理，避免读取归档时数据被清空或两个替换事务交错。
let backupQueue: Promise<unknown> = Promise.resolve()

const enqueueBackup = <T>(run: () => Promise<T>): Promise<T> => {
  const task = backupQueue.then(run)
  backupQueue = task.catch(() => {})
  return task
}

const backupFileName = (date: Date) => `deepseek_data-${formatDate(date)}.zip`

/** 导出为历史会话导出格式的 ZIP，可再次导入。 */
export const exportHistory = (): Promise<{ name: string; blob: Blob }> =>
  enqueueBackup(async () => {
    // 列表和已加载内容保留导出开始时的快照；未打开的会话逐条读取，不填满详情缓存。
    // The key setup page can request an export before the chat UI has mounted.
    const state = useChatStore.getState()
    const sessions = state.ready ? state.sessions : await db.loadSessionSummaries()
    const sessionCache = state.sessionCache
    if (sessions.length === 0) throw new BackupError('historyExportEmpty')
    async function* readSessions(): AsyncGenerator<Session> {
      for (const summary of sessions) {
        const session = Object.hasOwn(sessionCache, summary.id)
          ? sessionCache[summary.id]
          : await db.loadSession(summary.id)
        if (!session) {
          throw new Error(`History session disappeared during export: ${summary.id}`)
        }
        // 详情读取期间可能重命名，归档标题与开始时的列表保持一致。
        yield { ...session, ...summary }
      }
    }
    const { exportArchive } = await import('./history/exportArchive.js')
    const now = new Date()
    const blob = await exportArchive(readSessions())
    return { name: backupFileName(now), blob }
  })

/**
 * 确认覆盖后调用：先检查 ZIP 格式与版本，校验失败时保留正在生成的回答；
 * 通过后从 ZIP 流式写入暂存，成功才替换原有会话与图片原件。返回导入的会话数。
 */
export const importHistory = (file: File): Promise<number> =>
  enqueueBackup(async () => {
    const { checkArchiveFormat, importArchive } = await import('./history/importArchive.js')
    await checkArchiveFormat(file)
    return replaceHistory(() => importArchive(file))
  })

/**
 * W-3（令 #006）：合并导入——本地保留、同会话按时间戳合并去重、新会话追加。
 * 与 importHistory（覆盖）不同：不替换本地数据，返回合并统计。
 */
export const importHistoryMerged = (
  file: File
): Promise<import('./history/mergeImport.js').MergeImportResult> =>
  enqueueBackup(async () => {
    const { checkArchiveFormat } = await import('./history/importArchive.js')
    await checkArchiveFormat(file)
    const { importArchiveMerged } = await import('./history/mergeImport.js')
    const result = await mergeIntoHistory(() => importArchiveMerged(file))
    // W-6（令 #019）：platform 模式导入完成后对变更会话一次性推送（BYOK/未登录在实现内跳过；失败重试 3 次+未同步清单）
    if (result.sessionIds.length > 0) {
      const { pushImportedSessions } = await import('./syncRemote.js')
      void pushImportedSessions(result.sessionIds)
    }
    return result
  })

/** W-3：链接导入——下载官方预签名 zip 后走同一合并导入管道。 */
export const importHistoryFromLink = async (rawUrl: string) => {
  // 令 #063：family 平台模式 + 服务端 v2 → 服务端拉取链接（客户端只提交+轮询）
  if (__JINGLIAO_EDITION__ === 'family') {
    const { getMode } = await import('../family/byok.js')
    const { isSyncV2 } = await import('./syncSignals.js')
    if (getMode() === 'platform' && isSyncV2()) {
      const { importFromLinkServer } = await import('./linkImport.js')
      return importFromLinkServer(rawUrl)
    }
  }
  const { downloadFromLink } = await import('./linkImport.js')
  const file = await downloadFromLink(rawUrl)
  return importHistoryMerged(file)
}

/** 平台由 Gate 入库；BYOK 与自用线导入到本地历史。 */
export const importDeepSeekShare = async (rawUrl: string) => {
  const family = __JINGLIAO_EDITION__ === 'family'
  const mode = family ? getMode() : null
  const epoch = family ? localStorage.getItem(ACCOUNT_DATA_EPOCH_KEY) : null
  const { fetchDeepSeekShare, saveDeepSeekShareToAccount, ShareImportError } = await import('./shareImport.js')
  const assertCurrent = family ? () => {
    if (getMode() !== mode || localStorage.getItem(ACCOUNT_DATA_EPOCH_KEY) !== epoch) {
      throw new ShareImportError('scopeChanged')
    }
  } : undefined
  if (mode === 'platform' && assertCurrent) {
    return enqueueBackup(async () => {
      assertCurrent()
      const result = await saveDeepSeekShareToAccount(rawUrl)
      const { pullImportedSession } = await import('./syncRemote.js')
      try {
        await pullImportedSession(result.sessionId, assertCurrent)
      } catch (error) {
        if (error instanceof ShareImportError) {
          throw error
        }
        throw new ShareImportError('loadFailed')
      }
      assertCurrent()
      selectSession(result.sessionId)
      return result
    })
  }
  assertCurrent?.()
  const file = await fetchDeepSeekShare(rawUrl, family ? 'omit' : 'same-origin')
  return enqueueBackup(async () => {
    const { toLocalSession } = await import('./history/toLocal.js')
    const { mergeSession } = await import('./history/mergeImport.js')
    const incoming = toLocalSession(file).session
    const result = await mergeIntoHistory(async () => {
      const existing = await db.loadSession(incoming.id)
      if (!existing) {
        await db.saveSession(incoming, [], assertCurrent)
        return { sessionId: incoming.id, addedMessages: incoming.messages.length, changed: true }
      }
      const [merged, added] = await mergeSession(existing, incoming)
      if (added > 0) {
        await db.saveSession(merged, [], assertCurrent)
      }
      return { sessionId: incoming.id, addedMessages: added, changed: added > 0 }
    }, assertCurrent)
    if (!family && result.changed) {
      const { pushImportedSessions } = await import('./syncRemote.js')
      void pushImportedSessions([result.sessionId])
    }
    assertCurrent?.()
    selectSession(result.sessionId)
    return result
  })
}

/** 确认删除后调用：以空历史原子替换全部本地会话与附件，保留 API Key 和其他设置。 */
export const clearHistory = (): Promise<void> =>
  enqueueBackup(async () => {
    // P0-1（令 #054）：清空全部会话前先对全部本地 id 写墓碑并上报 delete-chunk，
    // 否则 30 秒同步会把远端全部拉回（清空被撤销）。
    const ids = useChatStore.getState().sessions.map((s) => s.id)
    if (ids.length > 0) {
      const sync = await import('./syncRemote.js')
      sync.stopAutoSync()
      // 墓碑写入后立即后台并行上报，不阻塞本地清空；刷新时 tombstone purge 保证不复活
      sync.recordTombstones(ids)
    }
    await replaceHistory(async () => {})
  })
