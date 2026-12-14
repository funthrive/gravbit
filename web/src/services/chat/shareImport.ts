import { isWebUrl } from '../../utils/url.js'
import type {
  ChatMessage,
  ChatMessageStatus,
  Fragment,
  Iso8601Utc,
  SessionFile,
} from './history/format.js'

const SHARE_HOST = 'chat.deepseek.com'
const SHARE_ID = /^[A-Za-z0-9_-]{1,80}$/
const MAX_BYTES = 5 * 1024 * 1024
const MAX_MESSAGES = 1000
const MAX_FRAGMENTS = 10_000
const TIMEOUT_MS = 30_000
const UPSTREAM_RETRY_MS = 20_000
const STATUSES = new Set<ChatMessageStatus>([
  'WIP',
  'FINISHED',
  'CONTENT_FILTER',
  'FAILED',
  'INCOMPLETE',
  'CONTEXT_LENGTH_EXCEEDED',
  'TIMEOUT',
])

export type ShareImportErrorKind =
  | 'invalid'
  | 'notFound'
  | 'unavailable'
  | 'network'
  | 'timeout'
  | 'tooLarge'
  | 'invalidData'
  | 'login'
  | 'retry'
  | 'loadFailed'
  | 'scopeChanged'
  | 'importDeleted'
  | 'importReset'
  | 'upstreamBusy'
  | 'rateLimited'

export class ShareImportError extends Error {
  readonly kind: ShareImportErrorKind
  readonly retryAt: number | null

  constructor(kind: ShareImportErrorKind, retryAt: number | null = null) {
    super(kind)
    this.name = 'ShareImportError'
    this.kind = kind
    this.retryAt = retryAt
  }
}

type JsonObject = Record<string, unknown>
type ShareMessage = JsonObject & {
  message_id: number
  parent_id: number | null
  role: 'USER' | 'ASSISTANT'
  status: ChatMessageStatus
  inserted_at: number
  fragments: JsonObject[]
}

const object = (value: unknown): JsonObject | null =>
  value !== null && typeof value === 'object' && !Array.isArray(value)
    ? (value as JsonObject)
    : null

const text = (value: unknown): string | null => (typeof value === 'string' ? value : null)
const finite = (value: unknown): value is number =>
  typeof value === 'number' && Number.isFinite(value)
const nullableText = (value: unknown): string | null => (value === null ? null : text(value))
const webUrl = (value: unknown): string | null => {
  const url = text(value)
  return url && isWebUrl(url) ? url : null
}
const iso = (value: unknown): Iso8601Utc | null => {
  const ms =
    finite(value) && value > 0
      ? value * 1000
      : typeof value === 'string'
        ? Date.parse(value)
        : Number.NaN
  return Number.isFinite(ms) && ms > 0 ? new Date(ms).toISOString() : null
}
const milliseconds = (value: unknown): number | null => {
  const parsed = iso(value)
  return parsed === null ? null : Date.parse(parsed)
}
const invalid = (): never => {
  throw new ShareImportError('invalidData')
}

export const parseDeepSeekShareLink = (raw: string): string => {
  let url: URL
  try {
    url = new URL(raw.trim())
  } catch {
    throw new ShareImportError('invalid')
  }
  if (
    url.protocol !== 'https:' ||
    url.hostname !== SHARE_HOST ||
    url.port !== '' ||
    url.username !== '' ||
    url.password !== '' ||
    url.search !== '' ||
    url.hash !== ''
  ) {
    throw new ShareImportError('invalid')
  }
  const match = /^\/share\/([A-Za-z0-9_-]{1,80})$/.exec(url.pathname)
  const shareId = match?.[1]
  if (!shareId || !SHARE_ID.test(shareId)) {
    throw new ShareImportError('invalid')
  }
  return shareId
}

const businessError = (code: unknown): ShareImportError => {
  if (code === 1) {
    return new ShareImportError('notFound')
  }
  if (code === 2 || code === 3) {
    return new ShareImportError('unavailable')
  }
  return new ShareImportError('invalidData')
}

const readLimitedJson = async (response: Response): Promise<unknown> => {
  const length = Number(response.headers.get('Content-Length') ?? 0)
  if (length > MAX_BYTES) {
    await response.body?.cancel()
    throw new ShareImportError('tooLarge')
  }
  if (!response.body) {
    return invalid()
  }
  const reader = response.body.getReader()
  const decoder = new TextDecoder()
  let body = ''
  let total = 0
  try {
    for (;;) {
      const { done, value } = await reader.read()
      if (done) {
        break
      }
      total += value.byteLength
      if (total > MAX_BYTES) {
        await reader.cancel()
        throw new ShareImportError('tooLarge')
      }
      body += decoder.decode(value, { stream: true })
    }
    body += decoder.decode()
  } finally {
    reader.releaseLock()
  }
  try {
    return JSON.parse(body)
  } catch {
    return invalid()
  }
}

const shareRequest = async <T>(
  path: string,
  options: RequestInit,
  read: (response: Response) => Promise<T>,
): Promise<T> => {
  const controller = new AbortController()
  const timer = setTimeout(() => controller.abort(), TIMEOUT_MS)
  try {
    return await read(await fetch(path, {
      ...options,
      redirect: 'error',
      referrerPolicy: 'no-referrer',
      signal: controller.signal,
    }))
  } catch (error) {
    if (error instanceof ShareImportError) {
      throw error
    }
    if ((error as Error).name === 'AbortError') {
      throw new ShareImportError('timeout')
    }
    throw new ShareImportError('network')
  } finally {
    clearTimeout(timer)
  }
}

const shareHttpErrors: Partial<Record<number, ShareImportErrorKind>> = {
  400: 'invalid',
  401: 'login',
  404: 'notFound',
  410: 'unavailable',
  413: 'tooLarge',
  503: 'retry',
  504: 'timeout',
}

const retryAfterTime = (header: string | null, now: number): number | null => {
  const value = header?.trim() ?? ''
  if (!/^(?:\d+$|[A-Za-z])/.test(value)) {
    return null
  }
  const time = /^\d+$/.test(value) ? now + Number(value) * 1000 : Date.parse(value)
  return Number.isSafeInteger(time) ? time : null
}

const readShareResponse = async (response: Response): Promise<unknown> => {
  if (response.ok) {
    return readLimitedJson(response)
  }
  if (response.status === 409 || response.status === 429 || response.status === 502) {
    const now = Date.now()
    const body = object(await readLimitedJson(response).catch(() => null))
    const code = object(body?.error)?.code
    if (response.status === 429) {
      const retryAt = retryAfterTime(response.headers.get('Retry-After'), now)
      if (code === 'RATE_LIMITED') {
        throw new ShareImportError('rateLimited', retryAt)
      }
      if (code === 'UPSTREAM_BUSY' || !code) {
        throw new ShareImportError('upstreamBusy', retryAt ?? now + UPSTREAM_RETRY_MS)
      }
      throw new ShareImportError('retry', retryAt)
    }
    if (response.status === 409) {
      if (code === 'SHARE_IMPORT_DELETED') {
        throw new ShareImportError('importDeleted')
      }
      throw new ShareImportError(code === 'SHARE_IMPORT_RESET' ? 'importReset' : 'retry')
    }
    if (code === 'BAD_UPSTREAM') {
      throw new ShareImportError('invalidData')
    }
    if (code === 'UNAVAILABLE') {
      throw new ShareImportError('unavailable')
    }
    throw new ShareImportError('retry')
  }
  await response.body?.cancel()
  throw new ShareImportError(shareHttpErrors[response.status] ?? 'retry')
}

/** Read a public share through the same-origin proxy. BYOK omits all credentials. */
export const fetchDeepSeekShare = async (
  raw: string,
  credentials: 'omit' | 'same-origin' = 'omit',
): Promise<SessionFile> => {
  const shareId = parseDeepSeekShareLink(raw)
  return shareRequest(
    `/api/v1/share/content?share_id=${encodeURIComponent(shareId)}`,
    { method: 'GET', credentials, headers: { Accept: 'application/json' } },
    async (response) => {
      const payload = object(await readShareResponse(response))
      const data = object(payload?.data)
      if (payload?.code !== 0 || data?.biz_code !== 0) {
        throw businessError(data?.biz_code)
      }
      return parseDeepSeekShare(shareId, object(data.biz_data))
    },
  )
}

export const saveDeepSeekShareToAccount = async (raw: string) => {
  const shareId = parseDeepSeekShareLink(raw)
  return shareRequest(
    '/api/v1/share/import',
    {
      method: 'POST',
      credentials: 'same-origin',
      headers: { Accept: 'application/json', 'Content-Type': 'application/json' },
      body: JSON.stringify({ share_id: shareId }),
    },
    async (response) => {
      const body = object(await readShareResponse(response))
      const id = text(body?.session_id)
      const added = body?.added_messages
      if (
        !id ||
        (shareId.length <= 65 ? id !== `deepseek-share-${shareId}` : !/^deepseek-sharehash-[a-f0-9]{61}$/.test(id)) ||
        typeof body?.changed !== 'boolean' ||
        !finite(added) || !Number.isSafeInteger(added) || added < 0
      ) {
        return invalid()
      }
      return { sessionId: id, changed: body.changed, addedMessages: added }
    },
  )
}

type SearchSource = { url: string; title: string | null; snippet: string }

const parseResults = (value: unknown): Extract<Fragment, { type: 'TOOL_SEARCH' }>['results'] => {
  if (!Array.isArray(value) || value.length > 500) {
    return invalid()
  }
  return value.map((entry) => {
    const result = object(entry)
    const url = webUrl(result?.url)
    const title = text(result?.title)
    const snippet = text(result?.snippet)
    const publishedAt = iso(result?.published_at)
    if (!result || !url || title === null || snippet === null) {
      return invalid()
    }
    return {
      url,
      title,
      snippet,
      published_at: publishedAt,
      site_name: nullableText(result.site_name),
      site_icon: webUrl(result.site_icon),
    }
  })
}

type ImportedFragment = Fragment & { references?: unknown }

const parseFragments = (value: unknown): ImportedFragment[] => {
  if (!Array.isArray(value) || value.length > 1000) {
    return invalid()
  }
  return value.flatMap((entry): ImportedFragment[] => {
    const fragment = object(entry)
    if (!fragment) {
      return invalid()
    }
    switch (fragment.type) {
      case 'REQUEST': {
        const content = text(fragment.content)
        if (content === null) {
          return invalid()
        }
        return [{ type: 'REQUEST', content }]
      }
      case 'RESPONSE':
      case 'TEMPLATE_RESPONSE': {
        const content = text(fragment.content)
        if (content === null) {
          return invalid()
        }
        if (fragment.type === 'TEMPLATE_RESPONSE') {
          return [{ type: 'TEMPLATE_RESPONSE', content }]
        }
        return [{ type: 'RESPONSE', content, references: fragment.references }]
      }
      case 'THINK': {
        const content = text(fragment.content)
        if (
          content === null ||
          (fragment.elapsed_secs !== null && !finite(fragment.elapsed_secs))
        ) {
          return invalid()
        }
        return [
          {
            type: 'THINK',
            content,
            elapsed_secs: finite(fragment.elapsed_secs) ? fragment.elapsed_secs : null,
          },
        ]
      }
      case 'TOOL_SEARCH': {
        if (!Array.isArray(fragment.queries) || fragment.queries.length > 100) {
          return invalid()
        }
        const queries = fragment.queries.map((query) => {
          const value = text(query) ?? text(object(query)?.query)
          if (value === null) {
            return invalid()
          }
          return value
        })
        const status = fragment.status ?? 'FINISHED'
        if (status !== 'WIP' && status !== 'FINISHED' && status !== 'FAILED') {
          return invalid()
        }
        return [{ type: 'TOOL_SEARCH', queries, results: parseResults(fragment.results), status }]
      }
      case 'TOOL_OPEN': {
        const result = object(fragment.result)
        const status = fragment.status ?? 'FINISHED'
        if (!result || (status !== 'WIP' && status !== 'FINISHED' && status !== 'FAILED')) {
          return invalid()
        }
        const url = webUrl(result.url)
        if (status === 'FINISHED' && !url) {
          return invalid()
        }
        return [
          {
            type: 'TOOL_OPEN',
            status,
            url,
            title: nullableText(result.title),
            snippet: nullableText(result.snippet),
            site_name: nullableText(result.site_name),
            published_at: iso(result.published_at),
          },
        ]
      }
      case 'FILE': {
        if (!Array.isArray(fragment.files) || fragment.files.length > 100) {
          return invalid()
        }
        return [
          {
            type: 'FILE',
            files: fragment.files.map((entry) => {
              const file = object(entry)
              const id = text(file?.id)
              const name = text(file?.file_name)
              const insertedAt = iso(file?.inserted_at)
              if (
                !file ||
                !id ||
                !SHARE_ID.test(`f-${id}`) ||
                name === null ||
                insertedAt === null ||
                !finite(file.file_size) ||
                file.file_size < 0
              ) {
                return invalid()
              }
              return {
                id: `share-${id}`,
                file_name: name,
                file_size: file.file_size,
                token_usage: finite(file.token_usage) ? file.token_usage : null,
                inserted_at: insertedAt,
                export_path: null,
                is_image: file.is_image === true,
                width: finite(file.width) ? file.width : null,
                height: finite(file.height) ? file.height : null,
              }
            }),
          },
        ]
      }
      case 'TIP':
      case 'CONTENT_RISK': {
        const content = text(fragment.content)
        const style = fragment.style ?? 'INFO'
        if (content === null || (style !== 'INFO' && style !== 'WARNING' && style !== 'CAUTION')) {
          return invalid()
        }
        return [{ type: fragment.type, content, style }]
      }
      default:
        return []
    }
  })
}

const markdownUrl = (url: string): string =>
  url.replace(/[<>()\s]/g, (char) => encodeURIComponent(char))

const withReferences = (
  fragments: ImportedFragment[],
  sources: Map<number, SearchSource>
): Fragment[] =>
  fragments.map((fragment) => {
    if (fragment.type !== 'RESPONSE' || !Array.isArray(fragment.references)) {
      return fragment
    }
    const references = fragment.references
    if (references.length > 500) {
      return invalid()
    }
    const citations: NonNullable<Extract<Fragment, { type: 'RESPONSE' }>['citations']> = []
    let content = ''
    let cursor = 0
    let referenceIndex = 0
    for (const match of fragment.content.matchAll(/\[reference:(\d+)\]/g)) {
      const start = match.index ?? 0
      content += fragment.content.slice(cursor, start)
      const reference = object(references[referenceIndex])
      const sourceId = reference?.id
      const urls = Array.isArray(reference?.urls) ? reference.urls : []
      const source =
        finite(sourceId) && reference?.type === 'TOOL_OPEN'
          ? sources.get(sourceId)
          : finite(sourceId) && reference?.type === 'TOOL_SEARCH'
            ? urls.map(webUrl).find((url): url is string => url !== null)
            : null
      const url = typeof source === 'string' ? source : source?.url
      if (url) {
        content += `[${Number(match[1]) + 1}](${markdownUrl(url)})`
        citations.push({
          type: 'web_search_result_location',
          url,
          title: typeof source === 'string' ? null : (source?.title ?? null),
          cited_text: fragment.content.slice(0, start).trim(),
          encrypted_index: '',
        })
      } else {
        content += match[0]
      }
      cursor = start + match[0].length
      referenceIndex++
    }
    content += fragment.content.slice(cursor)
    return { ...fragment, content, ...(citations.length > 0 ? { citations } : {}) }
  })

export const parseDeepSeekShare = (shareId: string, payload: unknown): SessionFile => {
  if (!SHARE_ID.test(shareId)) {
    throw new ShareImportError('invalid')
  }
  const data = object(payload)
  const rawMessages = data?.messages
  if (
    !data ||
    !Array.isArray(rawMessages) ||
    rawMessages.length === 0 ||
    rawMessages.length > MAX_MESSAGES
  ) {
    return invalid()
  }
  const byId = new Map<number, ShareMessage>()
  const children = new Map<number, ShareMessage[]>()
  const validated: ShareMessage[] = []
  let fragmentCount = 0
  for (const entry of rawMessages) {
    const message = object(entry)
    const id = message?.message_id
    const parentId = message?.parent_id
    const insertedAt = milliseconds(message?.inserted_at)
    if (
      !message ||
      !finite(id) ||
      !Number.isSafeInteger(id) ||
      byId.has(id) ||
      (parentId !== null && (!finite(parentId) || !Number.isSafeInteger(parentId))) ||
      (message.role !== 'USER' && message.role !== 'ASSISTANT') ||
      !STATUSES.has(message.status as ChatMessageStatus) ||
      insertedAt === null ||
      !Array.isArray(message.fragments)
    ) {
      return invalid()
    }
    fragmentCount += message.fragments.length
    if (fragmentCount > MAX_FRAGMENTS) {
      return invalid()
    }
    const typed = message as ShareMessage
    validated.push(typed)
    byId.set(id, typed)
    if (parentId !== null) {
      const siblings = children.get(parentId) ?? []
      siblings.push(typed)
      children.set(parentId, siblings)
    }
  }
  const roots = validated.filter(
    (message) => message.parent_id === null || !byId.has(message.parent_id)
  )
  const root = roots[0]
  if (roots.length !== 1 || root?.role !== 'USER') {
    return invalid()
  }
  const path: ShareMessage[] = []
  const visited = new Set<number>()
  let current: ShareMessage | undefined = root
  while (current) {
    if (visited.has(current.message_id)) {
      return invalid()
    }
    visited.add(current.message_id)
    path.push(current)
    current = children.get(current.message_id)?.[0]
  }
  if (path.length > MAX_MESSAGES || path.at(-1)?.role !== 'ASSISTANT') {
    return invalid()
  }
  for (const [index, message] of path.entries()) {
    if (message.role !== (index % 2 === 0 ? 'USER' : 'ASSISTANT')) {
      return invalid()
    }
  }

  const sources = new Map<number, SearchSource>()
  for (const message of path) {
    for (const fragment of message.fragments) {
      if (!finite(fragment.id)) {
        continue
      }
      if (fragment.type === 'TOOL_OPEN') {
        const result = object(fragment.result)
        const url = webUrl(result?.url)
        if (url) {
          sources.set(fragment.id, {
            url,
            title: nullableText(result?.title),
            snippet: text(result?.snippet) ?? '',
          })
        }
      } else if (fragment.type === 'TOOL_SEARCH' && Array.isArray(fragment.results)) {
        for (const entry of fragment.results) {
          const result = object(entry)
          const url = webUrl(result?.url)
          if (url) {
            sources.set(fragment.id, {
              url,
              title: text(result?.title),
              snippet: text(result?.snippet) ?? '',
            })
          }
        }
      }
    }
  }

  let previous = 0
  let title = ''
  const messages: ChatMessage[] = path.map((message, index): ChatMessage => {
    const fragments = withReferences(parseFragments(message.fragments), sources)
    if (message.role === 'USER' && index === 0) {
      title = fragments
        .filter(
          (fragment): fragment is Extract<Fragment, { type: 'REQUEST' }> =>
            fragment.type === 'REQUEST'
        )
        .map((fragment) => fragment.content)
        .join(' ')
        .trim()
        .replace(/\s+/g, ' ')
        .slice(0, 120)
    }
    const rawTime = milliseconds(message.inserted_at)
    if (rawTime === null) {
      return invalid()
    }
    const createdAt = Math.max(rawTime, previous + 1)
    previous = createdAt
    return {
      id: index + 1,
      parent_id: index === 0 ? null : index,
      role: message.role,
      status: message.status,
      thinking_enabled: message.thinking_enabled === true,
      search_enabled: message.search_enabled === true,
      accumulated_token_usage: finite(message.accumulated_token_usage)
        ? message.accumulated_token_usage
        : 0,
      inserted_at: new Date(createdAt).toISOString(),
      fragments,
    }
  })
  const first = messages[0]
  const last = messages.at(-1)
  if (!first || !last) {
    return invalid()
  }
  return {
    id: `deepseek-share-${shareId}`,
    title,
    pinned: false,
    current_message_id: messages.length,
    inserted_at: first.inserted_at,
    updated_at: last.inserted_at,
    messages,
  }
}
