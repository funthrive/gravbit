import { translate, type TranslationMessage } from '../../i18n/index.js'
import { redirectToLogin } from '../family/account.js'
import { getMode } from '../family/byok.js'
import { postFormWithProgress, XhrNetworkError, type UploadProgress } from '../xhr.js'
import { readMessageEvent } from './parseEvent.js'
import { readServerSentEvents } from './sse.js'
import type {
  ApiErrorBody,
  CreateMessageRequest,
  FileObject,
  FilePurpose,
  MessageStreamEvent,
} from './types.js'

/** 构建期 API 地址，默认 https://api.deepseek.com；本地开发支持开发服务器代理 */
export const API_ORIGIN = getApiOrigin()

/** 运行时按模式解析：Gravbit BYOK=用户 Key 直连官方；平台模式=构建期注入（chatbot 网关） */
function getApiOrigin(): string {
  if (__JINGLIAO_EDITION__ === 'family' && getMode() === 'byok') {
    return 'https://api.deepseek.com'
  }
  return __API_ORIGIN__ || window.location.origin
}
/**
 * 同步端点安全闸（令 #054 P1-7）：历史只允许同步到自有部署域。
 * 官方 api.deepseek.com 及任何 *.deepseek.com 一律禁用（防止构建漏配 origin 时把本地历史 POST 给官方）。
 */
export const isSyncOriginAllowed = ((): boolean => {
  try {
    const host = new URL(API_ORIGIN).hostname.toLowerCase()
    return host !== 'api.deepseek.com' && !host.endsWith('.deepseek.com')
  } catch {
    return false
  }
})()

/** Anthropic 兼容接口的前缀 */
const ANTHROPIC_BASE_URL = `${API_ORIGIN}/anthropic/v1`
/** 引用 Files API 上传的图片、调用 Anthropic 兼容 Files API 时必须携带 */
const FILES_BETA = 'files-api-2025-04-14'

export type ApiErrorKind =
  /** 非 2xx 响应 */
  | 'http'
  /** 流中返回的错误帧（如等待生成超时），随后连接关闭 */
  | 'stream'
  /** 请求没有到达服务端（断网、跨域被拦截等） */
  | 'network'
  /** 流在 message_stop 之前结束 */
  | 'interrupted'
  /** 响应不符合协议（如非 SSE 响应） */
  | 'protocol'

export class ApiError extends Error {
  readonly localMessage?: TranslationMessage

  constructor(
    readonly kind: ApiErrorKind,
    message: string | TranslationMessage,
    readonly status?: number,
    /** 服务端业务错误码（令 #063：409 时的 SYNC_CONFLICT 等） */
    readonly code?: string,
    /** 同步冲突时服务端当前会话版本 */
    readonly serverVersion?: number,
    /** 409 且首请求已成功登记（服务端 duplicate:true）：不要重试原请求 */
    readonly duplicate?: boolean,
    /** 发送方指定的提示条样式（error.notice.color / close_pill） */
    readonly notice?: { color?: 'gray' | 'green' | 'red' | 'yellow'; closePill?: boolean }
  ) {
    super(typeof message === 'string' ? message : translate(message.key, message.params))
    this.name = 'ApiError'
    this.localMessage = typeof message === 'string' ? undefined : message
  }
}

const isErrorBody = (value: unknown): value is ApiErrorBody =>
  typeof value === 'object' &&
  value !== null &&
  'error' in value &&
  typeof (value as ApiErrorBody).error?.message === 'string'

const readErrorResponse = async (
  response: Response,
  kind: 'http' | 'protocol' = 'http',
  fallback = response.statusText
): Promise<ApiError> => {
  const text = await response.text().catch(() => '')
  let message = text || fallback
  let code: string | undefined
  let serverVersion: number | undefined
  let duplicate: boolean | undefined
  let notice: ApiError['notice']
  try {
    const body: unknown = JSON.parse(text)
    if (isErrorBody(body)) {
      message = body.error.message
    }
    if (typeof body === 'object' && body !== null) {
      const record = body as Record<string, unknown>
      const error = (record.error ?? {}) as Record<string, unknown>
      const rawCode = record.code ?? error.code
      if (typeof rawCode === 'string') {
        code = rawCode
      }
      // 令 #063 同步 v2：409 冲突体带服务端当前会话版本（兼容 snake/camel 两种写法）
      const rawVersion = record.server_version ?? record.serverVersion ?? error.server_version ?? error.serverVersion
      if (typeof rawVersion === 'number' && Number.isFinite(rawVersion)) {
        serverVersion = rawVersion
      }
      if (record.duplicate === true) {
        duplicate = true
      }
      // 提示条样式由发送方下发：error.notice = { color, close_pill }（兼容顶层 notice / camelCase）
      const rawNotice = error.notice ?? error.busy_notice ?? record.notice ?? record.busy_notice
      if (rawNotice && typeof rawNotice === 'object') {
        const source = rawNotice as Record<string, unknown>
        const color = source.color
        const pill = source.close_pill ?? source.closePill
        const validColor =
          color === 'gray' || color === 'green' || color === 'red' || color === 'yellow' ? color : undefined
        if (validColor || typeof pill === 'boolean') {
          notice = { ...(validColor ? { color: validColor } : {}), ...(typeof pill === 'boolean' ? { closePill: pill } : {}) }
        }
      }
    }
  } catch {
    // 非 JSON 响应体直接展示原文
  }
  return new ApiError(kind, message, response.status, code, serverVersion, duplicate, notice)
}

export const request = async (url: string, init: RequestInit): Promise<Response> => {
  let response: Response
  try {
    response = await fetch(url, init)
  } catch (error) {
    if (init.signal?.aborted) {
      throw error
    }
    throw new ApiError('network', error instanceof Error ? error.message : String(error))
  }
  if (!response.ok) {
    // 家人版平台模式：会话过期（401）整页跳后端渲染的登录页；
    // BYOK 模式 401=Key 问题不跳登录；自用线 gate 对无 Cookie 回 404 不触发
    if (__JINGLIAO_EDITION__ === 'family' && response.status === 401 && getMode() === 'platform') {
      redirectToLogin()
    }
    throw await readErrorResponse(response)
  }
  return response
}

/** 带上传进度的 POST FormData；响应/401/错误体处理与 request 一致。 */
const requestWithUploadProgress = async (
  url: string,
  init: RequestInit,
  onProgress: UploadProgress
): Promise<Response> => {
  let response: Response
  try {
    response = await postFormWithProgress(url, init.body as FormData, {
      headers: init.headers,
      signal: init.signal ?? undefined,
      onProgress,
    })
  } catch (error) {
    if (error instanceof XhrNetworkError) {
      throw new ApiError('network', error.message)
    }
    throw error
  }
  if (!response.ok) {
    if (__JINGLIAO_EDITION__ === 'family' && response.status === 401 && getMode() === 'platform') {
      redirectToLogin()
    }
    throw await readErrorResponse(response)
  }
  return response
}

const anthropicHeaders = (apiKey: string, beta: boolean): Record<string, string> => ({
  // DeepSeek 兼容接口的鉴权方式，也可使用 Authorization: Bearer。
  'x-api-key': apiKey,
  // Files API 和通过 file_id 引用图片时必传；纯文本聊天无需携带。
  ...(beta ? { 'anthropic-beta': FILES_BETA } : {}),
})

/** 用 GET /models 校验 API Key（不产生费用） */
export const verifyApiKey = async (apiKey: string, signal?: AbortSignal): Promise<void> => {
  await request(`${API_ORIGIN}/models`, {
    method: 'GET',
    headers: { Authorization: `Bearer ${apiKey}` },
    signal,
  })
}

/**
 * POST /anthropic/v1/files 上传附件（不设过期时间，会话里的历史附件一直可用）。
 * purpose 为 null 时不传该字段（图片）；purpose 必须排在 file 之前。
 */
export const uploadFile = async (
  apiKey: string,
  file: File,
  purpose: FilePurpose | null,
  signal?: AbortSignal,
  onProgress?: UploadProgress
): Promise<FileObject> => {
  const form = new FormData()
  if (purpose) {
    form.append('purpose', purpose)
  }
  form.append('file', file)
  const init: RequestInit = {
    method: 'POST',
    headers: anthropicHeaders(apiKey, true),
    body: form,
    signal,
  }
  const response = onProgress
    ? await requestWithUploadProgress(`${ANTHROPIC_BASE_URL}/files`, init, onProgress)
    : await request(`${ANTHROPIC_BASE_URL}/files`, init)
  return (await response.json()) as FileObject
}

/**
 * POST /api/v1/files/local：仅存储到 Gravbit 自有库，不送上游、不被模型解析。
 * 返回 file-local-… 作为 serverId，供同账号跨设备通过 content 端点取回。
 */
export const uploadLocalFile = async (
  file: File,
  signal?: AbortSignal,
  onProgress?: UploadProgress
): Promise<{ id: string }> => {
  const form = new FormData()
  form.append('file', file)
  const init: RequestInit = {
    method: 'POST',
    headers: { 'X-Client': 'web' },
    body: form,
    signal,
  }
  const response = onProgress
    ? await requestWithUploadProgress('/api/v1/files/local', init, onProgress)
    : await request('/api/v1/files/local', init)
  const body = (await response.json()) as {
    id?: unknown
    file_id?: unknown
    file?: { id?: unknown; file_id?: unknown }
  }
  const raw = body.id ?? body.file_id ?? body.file?.id ?? body.file?.file_id
  const id = typeof raw === 'string' ? raw.trim() : ''
  if (!id) {
    throw new ApiError('protocol', 'local file upload did not return an id')
  }
  return { id }
}

/** DELETE /anthropic/v1/files/{file_id} */
export const deleteFile = async (apiKey: string, fileId: string): Promise<void> => {
  await request(`${ANTHROPIC_BASE_URL}/files/${encodeURIComponent(fileId)}`, {
    method: 'DELETE',
    headers: anthropicHeaders(apiKey, true),
  })
}

const hasFile = (body: CreateMessageRequest) =>
  body.messages.some(
    (message) =>
      typeof message.content !== 'string' &&
      message.content.some((block) => block.type === 'image' || block.type === 'document')
  )

/**
 * POST /anthropic/v1/messages（stream: true），逐个产出流式事件，收到 message_stop 时结束。
 * ping、保活注释与无法解析的内容不产出；中止请求时抛出 signal 的 AbortError。
 */
/**
 * 同步 v2（令 #063）：随聊天请求携带会话版本与请求 id；服务端接受后把新版本回在响应头，
 * 供客户端落库（拉齐/下一次请求使用）。
 */
export type StreamSyncOptions = {
  version?: number
  requestId?: string
  onVersion?: (version: number) => void
}

export async function* streamMessage(
  apiKey: string,
  body: CreateMessageRequest,
  signal: AbortSignal,
  sessionId?: string,
  sync?: StreamSyncOptions
): AsyncGenerator<MessageStreamEvent> {
  const response = await request(`${ANTHROPIC_BASE_URL}/messages`, {
    method: 'POST',
    headers: {
      ...anthropicHeaders(apiKey, hasFile(body)),
      ...(sessionId ? { 'X-Jingliao-Session': sessionId } : {}),
      ...(sync?.version !== undefined
        ? { 'X-Gravbit-Session-Version': String(sync.version) }
        : {}),
      ...(sync?.requestId ? { 'X-Gravbit-Request-Id': sync.requestId } : {}),
      // #141：平台模式断连续跑；显式停止由 store 调 /api/v1/chat/stop。
      'X-Gravbit-Continue-On-Disconnect': '1',
      'Content-Type': 'application/json',
      Accept: 'text/event-stream',
    },
    body: JSON.stringify({ ...body, stream: true }),
    signal,
  })
  if (sync?.onVersion !== undefined) {
    const raw = Number(response.headers.get('X-Gravbit-Session-Version'))
    if (Number.isFinite(raw) && raw > 0) {
      sync.onVersion(raw)
    }
  }
  const contentType = response.headers.get('Content-Type') ?? ''
  if (!response.body || !contentType.includes('text/event-stream')) {
    throw await readErrorResponse(response, 'protocol', '')
  }
  for await (const { event: eventName, data } of readServerSentEvents(response.body, signal)) {
    let payload: unknown
    try {
      payload = JSON.parse(data)
    } catch {
      if (eventName !== 'error') {
        continue
      }
    }
    if (isErrorBody(payload)) {
      throw new ApiError('stream', payload.error.message)
    }
    if (eventName === 'error') {
      throw new ApiError('stream', data)
    }
    const event = readMessageEvent(payload)
    if (!event) {
      continue
    }
    yield event
    if (event.type === 'message_stop') {
      return
    }
  }
  // 服务端没有提供错误内容时保持为空，不推测断流原因。
  throw new ApiError('interrupted', '')
}
