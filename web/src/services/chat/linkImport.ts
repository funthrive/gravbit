// W-3（令 #006）：官方预签名下载链接导入（免先下载再上传）。
// 安全：https only + 域名 allowlist（*.myhuaweicloud.com=DeepSeek 导出域）；超时 30s；大小上限 200MB（Content-Length 预检+流式累计）。
// CORS：OBS 预签名直连取决于对象存储 CORS 配置；被拦时抛 LinkCorsError，UI 降级提示（上传 zip / App 导入），不扩服务端。
const ALLOWED_SUFFIX = '.myhuaweicloud.com'
const MAX_BYTES = 200 * 1024 * 1024
const TIMEOUT_MS = 30_000

export class LinkImportError extends Error {
  readonly kind: 'invalid' | 'expired' | 'forbidden' | 'cors' | 'tooLarge' | 'network'
  constructor(kind: LinkImportError['kind'], message: string) {
    super(message)
    this.name = 'LinkImportError'
    this.kind = kind
  }
}

/** 校验链接形态：https + 域名白名单 */
export const validateImportLink = (raw: string): URL => {
  let url: URL
  try {
    url = new URL(raw.trim())
  } catch {
    throw new LinkImportError('invalid', '链接格式不正确')
  }
  if (url.protocol !== 'https:' || !url.hostname.toLowerCase().endsWith(ALLOWED_SUFFIX)) {
    throw new LinkImportError('invalid', '仅支持 DeepSeek 官方的历史导出链接')
  }
  return url
}

/**
 * 令 #063（同步 v2）：服务端拉取链接导入。
 * 客户端只提交链接与轮询任务，不再自己下载再上传；完成后按云端清单拉齐结果。
 */
export const importFromLinkServer = async (
  raw: string
): Promise<{ newSessions: number; mergedMessages: number }> => {
  // 先做本地 allowlist/形态校验，错误立即反馈，不发无效请求
  validateImportLink(raw)
  const { apiFetch, FamilyApiError } = await import('../family/account.js')
  const number = (value: unknown): number =>
    typeof value === 'number' && Number.isFinite(value) ? value : 0
  let taskId: string
  try {
    const submitted = (await apiFetch('import/link', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ url: raw.trim() }),
    })) as { taskId?: unknown; id?: unknown; task_id?: unknown }
    const id = submitted.taskId ?? submitted.id ?? submitted.task_id
    if (typeof id !== 'string' || !id) {
      throw new LinkImportError('network', '服务端未返回导入任务编号')
    }
    taskId = id
  } catch (error) {
    if (error instanceof FamilyApiError) {
      throw new LinkImportError(
        error.status === 401 || error.status === 403 ? 'expired' : 'forbidden',
        error.message || '提交导入任务失败，请稍后重试'
      )
    }
    throw error
  }

  const started = Date.now()
  let task: Record<string, unknown> = {}
  for (;;) {
    if (Date.now() - started > 10 * 60_000) {
      throw new LinkImportError('network', '服务端导入超时，请稍后在同步结果中查看')
    }
    try {
      task = (await apiFetch(`import/link/${encodeURIComponent(taskId)}`)) as Record<string, unknown>
    } catch (error) {
      if (error instanceof FamilyApiError && error.status !== 0) {
        throw new LinkImportError('forbidden', error.message || '查询导入任务失败，请稍后重试')
      }
      throw new LinkImportError('network', '查询导入进度失败，请检查网络后重试')
    }
    const status = String(task.status ?? '').toLowerCase()
    if (['done', 'succeeded', 'success', 'completed'].includes(status)) {
      break
    }
    if (['failed', 'error', 'canceled', 'cancelled'].includes(status)) {
      const rawError = task.error ?? task.reason ?? task.message
      const reason =
        typeof rawError === 'string'
          ? rawError
          : typeof (rawError as { message?: unknown })?.message === 'string'
            ? String((rawError as { message: string }).message)
            : '服务端导入失败'
      throw new LinkImportError('forbidden', reason)
    }
    await new Promise((resolve) => setTimeout(resolve, 2000))
  }

  // 云端已合并完成：按清单/会话正文拉齐本地（gate #062：stats={sessions,messages,skipped}）
  const sync = await import('./syncRemote.js')
  await sync.pullCloudNow()
  const stats = (task.stats ?? {}) as Record<string, unknown>
  const sessions = stats.sessions ?? task.sessions ?? task.session_count ?? task.sessionCount
  const messages = stats.messages ?? task.messages ?? task.message_count ?? task.messageCount
  return { newSessions: number(sessions), mergedMessages: number(messages) }
}

/** 拉取预签名链接为 File（供导入管道）；CORS 被拦=kind cors */
export const downloadFromLink = async (raw: string): Promise<File> => {
  const url = validateImportLink(raw)
  const controller = new AbortController()
  const timer = setTimeout(() => controller.abort(), TIMEOUT_MS)
  let response: Response
  try {
    response = await fetch(url, { mode: 'cors', signal: controller.signal, credentials: 'omit' })
  } catch (error) {
    if ((error as Error).name === 'AbortError') {
      throw new LinkImportError('network', '下载超时，请检查网络后重试')
    }
    // fetch 跨域被拦（无 CORS 头）在浏览器侧统一表现为 TypeError
    throw new LinkImportError('cors', '浏览器直连该链接被跨域拦截，请改用上传 zip 或 App 导入')
  } finally {
    clearTimeout(timer)
  }
  if (!response.ok) {
    if (response.status === 403 || response.status === 401) {
      throw new LinkImportError('expired', '链接已过期，请在 DeepSeek 重新导出')
    }
    throw new LinkImportError('forbidden', '下载失败，请检查网络后重试')
  }
  const length = Number(response.headers.get('Content-Length') ?? 0)
  if (length > MAX_BYTES) {
    throw new LinkImportError('tooLarge', '历史文件超过 200MB 上限')
  }
  const blob = await response.blob()
  if (blob.size > MAX_BYTES) {
    throw new LinkImportError('tooLarge', '历史文件超过 200MB 上限')
  }
  return new File([blob], 'deepseek-link-import.zip', { type: 'application/zip' })
}
