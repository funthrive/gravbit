// 令 #179：大文件服务端拆分（>49MB ≤200MB）。解析不预扣，实际发送时按次计费。
import type { TranslationMessage } from '../../i18n/index.js'
import { apiFetch, FamilyApiError } from './account.js'

export type SplitPart = {
  fileId: string
  filename: string
  sizeBytes: number
  pages?: number
}

export type SplitResult = {
  jobId: string
  count: number
  feeMicro: number
  priceDisplay: string
  parts: SplitPart[]
}

const readString = (value: unknown): string => (typeof value === 'string' ? value : '')
const readNumber = (value: unknown, fallback = 0): number => {
  const number = Number(value)
  return Number.isFinite(number) ? number : fallback
}

export type SplitProgressHandlers = {
  onProgress?: (loaded: number, total: number) => void
  /** 文件字节已发完，服务端开始转 PDF/分片 */
  onUploadComplete?: () => void
}

/** POST /api/v1/files/split（multipart file，Cookie）；文档上传走 XHR 以获取进度。 */
export const splitLargeFile = async (
  file: File,
  progress?: SplitProgressHandlers
): Promise<SplitResult> => {
  const form = new FormData()
  form.append('file', file, file.name)
  const body = (await apiFetch(
    'files/split',
    { method: 'POST', body: form },
    {
      onUploadProgress: progress?.onProgress,
      onUploadComplete: progress?.onUploadComplete,
    }
  )) as {
    job_id?: unknown
    count?: unknown
    fee_micro?: unknown
    price_display?: unknown
    parts?: unknown
  }
  const parts = Array.isArray(body.parts)
    ? body.parts
        .filter((part): part is Record<string, unknown> => !!part && typeof part === 'object')
        .map((part) => ({
          fileId: readString(part.file_id),
          filename: readString(part.filename),
          sizeBytes: readNumber(part.size_bytes),
          ...(Number.isFinite(Number(part.pages)) ? { pages: readNumber(part.pages) } : {}),
        }))
        .filter((part) => part.fileId && part.filename)
    : []
  if (parts.length === 0) {
    throw new FamilyApiError('SPLIT_FAILED', '拆分结果为空', 500)
  }
  const feeMicro = readNumber(body.fee_micro)
  const rawPrice = readString(body.price_display).trim()
  const priceDisplay = rawPrice
    ? /^[¥￥]/.test(rawPrice)
      ? rawPrice
      : `￥${rawPrice}`
    : feeMicro > 0
      ? `￥${(feeMicro / 1_000_000).toFixed(2)}`
      : ''
  return {
    jobId: readString(body.job_id),
    count: readNumber(body.count, parts.length),
    feeMicro,
    priceDisplay,
    parts,
  }
}

const SPLIT_ERROR_KEYS: Record<string, string> = {
  FILE_TOO_LARGE: 'uploadSplitTooLarge',
  UNSUPPORTED_TYPE: 'uploadSplitUnsupported',
  RATE_LIMITED: 'uploadSplitRateLimited',
  SPLIT_FAILED: 'uploadSplitFailed',
}

export const splitErrorText = (error: unknown): TranslationMessage => {
  const code = error instanceof FamilyApiError ? error.code : ''
  const key = SPLIT_ERROR_KEYS[code]
  return { key: (key ?? 'uploadSplitFailed') as TranslationMessage['key'] }
}
