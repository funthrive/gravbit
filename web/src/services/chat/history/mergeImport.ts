// Merge only validated entries, preserving sessions already on this device.
import * as db from '../db.js'
import { BackupError, fail } from './errors.js'
import type { Message, Session } from '../types.js'
import { MANIFEST_PATH, USER_PATH, parseSessionPath } from './paths.js'
import { checkManifest, readSessionFile } from './schema.js'
import { toLocalSession } from './toLocal.js'
import { ArchiveError, isZipFile, readArchive, readEntry, skipEntry, type ArchiveEntry } from './zipReader.js'

/** 从原件字节补充图片 MIME（与 importArchive 同规则）。 */
const imageType = (bytes: Uint8Array): string => {
  const startsWith = (...prefix: number[]) => prefix.every((byte, index) => bytes[index] === byte)
  const header = new TextDecoder('ascii').decode(bytes.subarray(0, 12))
  if (startsWith(0xff, 0xd8, 0xff)) {
    return 'image/jpeg'
  }
  if (startsWith(0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a)) {
    return 'image/png'
  }
  if (header.startsWith('GIF87a') || header.startsWith('GIF89a')) {
    return 'image/gif'
  }
  if (header.startsWith('RIFF') && header.slice(8, 12) === 'WEBP') {
    return 'image/webp'
  }
  return ''
}

const readJson = async (entry: ArchiveEntry): Promise<unknown> => {
  const text = await (await readEntry(entry)).text()
  try {
    return JSON.parse(text)
  } catch {
    return fail('backupInvalidJson')
  }
}

export type MergeImportResult = {
  /** 本地原本不存在的会话数 */
  newSessions: number
  /** 新增消息条数（新会话全量 + 已存在会话增量） */
  mergedMessages: number
  /** 按时间戳+角色去重跳过的消息条数（本地已有） */
  duplicateMessages: number
  /** 与本地合并过的已有会话数 */
  mergedSessions: number
  /** 单会话解析失败被跳过的数量（不中断整体） */
  skippedSessions: number
  /** 写入的图片原件数 */
  images: number
  /** W-6：本次变更（新增或合并）的会话 id，供导入后按需推送到服务器 */
  sessionIds: string[]
}

/** 消息文本（去重键的第三段取它的前 160 字符）：user=content；assistant=各 text 块拼接。 */
const messageText = (message: Message): string => {
  if (message.role === 'user') {
    return message.content
  }
  return (message as { blocks: { type: string; text?: string }[] }).blocks
    .filter((block) => block.type === 'text')
    .map((block) => block.text ?? '')
    .join('\n')
}

const sha1Hex = async (input: string): Promise<string> => {
  const digest = await crypto.subtle.digest('SHA-1', new TextEncoder().encode(input))
  return [...new Uint8Array(digest)].map((byte) => byte.toString(16).padStart(2, '0')).join('')
}

/**
 * W-5（令 #018，跨端统一键）：dedupe key = role + 时间戳(ms) + 文本前160字符的 sha1。
 * 与安卓同键同日实现（此前 web=ms+role、安卓=原始ISO串+160字，混合路径会重复）。
 */
const messageKey = async (message: Message): Promise<string> =>
  `${message.role}|${message.createdAt}|${await sha1Hex(messageText(message).slice(0, 160))}`

/**
 * 合并单会话：本地内容全部保留；导入消息按 (createdAt, role) 去重后追加。
 * id 冲突时对新增消息重映射（后缀 -mN），最后按 createdAt 线性重链（parentId/rootMessageId 重建）。
 */
export const mergeSession = async (local: Session, incoming: Session): Promise<[Session, number, number]> => {
  const seen = new Map<string, Message>()
  for (const message of local.messages) {
    seen.set(await messageKey(message), message)
  }
  const usedIds = new Set(local.messages.map((message) => message.id))
  const additions: Message[] = []
  let duplicates = 0
  for (const message of incoming.messages) {
    const key = await messageKey(message)
    if (seen.has(key)) {
      duplicates++
      continue
    }
    let id = message.id
    let suffix = 0
    while (usedIds.has(id)) {
      suffix++
      id = `${message.id}-m${suffix}`
    }
    usedIds.add(id)
    additions.push({ ...message, id } as Message)
    seen.set(key, message)
  }
  if (additions.length === 0) {
    return [{ ...local, updatedAt: Math.max(local.updatedAt, incoming.updatedAt) }, 0, duplicates]
  }
  const merged = [...local.messages, ...additions].sort((a, b) => a.createdAt - b.createdAt)
  const rootId = merged[0]!.id
  const chained = merged.map((message, index) => ({
    ...message,
    parentId: index === 0 ? null : merged[index - 1]!.id,
    selectedChildId: index < merged.length - 1 ? merged[index + 1]!.id : undefined,
  }))
  return [
    {
      ...local,
      title: local.title || incoming.title,
      messages: chained,
      rootMessageId: rootId,
      updatedAt: Math.max(local.updatedAt, incoming.updatedAt, merged[merged.length - 1]!.createdAt),
    },
    additions.length,
    duplicates,
  ]
}

/**
 * 合并导入官方归档 zip：逐会话读取 → 与本地整合 → 写库。
 * 格式错误（manifest/非 zip）整体失败；会话内容错误仅跳过该会话。
 */
export const importArchiveMerged = async (file: File): Promise<MergeImportResult> => {
  if (!(await isZipFile(file))) {
    fail('backupUnrecognized')
  }
  const result: MergeImportResult = {
    newSessions: 0,
    mergedMessages: 0,
    duplicateMessages: 0,
    mergedSessions: 0,
    skippedSessions: 0,
    images: 0,
    sessionIds: [],
  }
  const seenSessions = new Set<string>()
  /** ZIP 条目名(NFC) → 本地文件 id */
  const images = new Map<string, string>()
  const pending: { session: Session; previous?: Session }[] = []
  const originals = new Map<string, db.StoredFile>()
  let manifest = false

  try {
    for await (const entry of readArchive(file)) {
      const { path } = entry
      const sessionId = parseSessionPath(path)
      if (!manifest) {
        if (path !== MANIFEST_PATH) {
          fail('backupUnrecognized')
        }
        checkManifest(await readJson(entry))
        manifest = true
        continue
      }
      if (path === MANIFEST_PATH) fail('backupIncomplete')
      if (path === USER_PATH) {
        await skipEntry(entry)
        continue
      }
      if (sessionId !== null) {
        if (seenSessions.has(sessionId)) {
          await skipEntry(entry)
          continue
        }
        seenSessions.add(sessionId)
        let incoming: Session
        try {
          const local = toLocalSession(readSessionFile(await readJson(entry)))
          incoming = local.session
          if (!incoming.id || incoming.id !== sessionId) {
            result.skippedSessions++
            continue
          }
          for (const [imagePath, id] of local.images) {
            images.set(imagePath.normalize('NFC'), id)
          }
        } catch (error) {
          if (!(error instanceof BackupError)) throw error
          result.skippedSessions++
          continue
        }
        const existing = await db.loadSession(incoming.id)
        if (!existing) {
          pending.push({ session: incoming })
          result.sessionIds.push(incoming.id)
          result.newSessions++
          result.mergedMessages += incoming.messages.length
        } else {
          const [merged, added, duplicates] = await mergeSession(existing, incoming)
          if (added > 0) {
            pending.push({ session: merged, previous: existing })
            result.sessionIds.push(incoming.id)
          }
          result.mergedSessions++
          result.mergedMessages += added
          result.duplicateMessages += duplicates
        }
        continue
      }
      if (/_files\//.test(path)) {
        const match = /^chat_sessions\/([^/]+)_files\//.exec(path)
        const mapped = match && seenSessions.has(match[1]!) ? images.get(path.normalize('NFC')) : undefined
        if (mapped === undefined) {
          await skipEntry(entry)
        } else if (!originals.has(mapped)) {
          const data = await readEntry(entry)
          const type = imageType(new Uint8Array(await data.slice(0, 16).arrayBuffer()))
          originals.set(mapped, { id: mapped, blob: new Blob([data], { type }) })
        } else {
          await skipEntry(entry)
        }
        continue
      }
      // 其余条目（index 等）忽略
      await skipEntry(entry)
    }
  } catch (error) {
    throw error instanceof ArchiveError ? new BackupError('backupIncomplete') : error
  }
  if (!manifest) {
    fail('backupUnrecognized')
  }
  result.images = await db.commitMergedHistory(pending, [...originals.values()])
  return result
}
