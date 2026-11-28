// 文档上传进度：fetch 没有上传进度，改用 XHR upload.onprogress；图片仍走 fetch，不触发该路径。
export type UploadProgress = (loaded: number, total: number) => void

export class XhrNetworkError extends Error {
  constructor(message: string) {
    super(message)
    this.name = 'XhrNetworkError'
  }
}

export type XhrFormOptions = {
  headers?: HeadersInit
  signal?: AbortSignal
  onProgress?: UploadProgress
  /** 请求体发送完毕（服务端可能仍在处理） */
  onUploadComplete?: () => void
}

const readHeaders = (xhr: XMLHttpRequest): Headers => {
  const headers = new Headers()
  const raw = xhr.getAllResponseHeaders().trim()
  if (!raw) {
    return headers
  }
  for (const line of raw.split(/[\r\n]+/)) {
    const index = line.indexOf(':')
    if (index > 0) {
      headers.append(line.slice(0, index), line.slice(index + 1).trim())
    }
  }
  return headers
}

/** POST FormData，返回标准 Response；调用方沿用现有错误体解析与 401 处理。 */
export const postFormWithProgress = (
  url: string,
  form: FormData,
  options: XhrFormOptions = {}
): Promise<Response> =>
  new Promise((resolve, reject) => {
    const xhr = new XMLHttpRequest()
    const signal = options.signal
    let settled = false
    const cleanup = () => {
      signal?.removeEventListener('abort', abort)
    }
    const finish = (fn: () => void) => {
      if (settled) {
        return
      }
      settled = true
      cleanup()
      fn()
    }
    const abort = () => {
      xhr.abort()
    }
    if (signal?.aborted) {
      reject(signal.reason ?? new DOMException('Aborted', 'AbortError'))
      return
    }
    xhr.open('POST', url, true)
    for (const [key, value] of new Headers(options.headers ?? {}).entries()) {
      // FormData 的 multipart boundary 由浏览器生成，不能手写 Content-Type
      if (key.toLowerCase() !== 'content-type') {
        xhr.setRequestHeader(key, value)
      }
    }
    xhr.upload.onprogress = (event) => {
      if (event.lengthComputable && event.total > 0) {
        options.onProgress?.(event.loaded, event.total)
      }
    }
    xhr.upload.onload = () => {
      options.onUploadComplete?.()
    }
    xhr.onload = () => {
      finish(() => {
        if (xhr.status === 0) {
          reject(new XhrNetworkError('upload failed'))
          return
        }
        resolve(
          new Response(xhr.responseText, {
            status: xhr.status,
            statusText: xhr.statusText,
            headers: readHeaders(xhr),
          })
        )
      })
    }
    xhr.onerror = () => {
      finish(() => reject(new XhrNetworkError('upload failed')))
    }
    xhr.onabort = () => {
      finish(() => reject(signal?.reason ?? new DOMException('Aborted', 'AbortError')))
    }
    signal?.addEventListener('abort', abort, { once: true })
    xhr.send(form)
  })
