import { create } from 'zustand'
import type { LinkedMessage, TranslationMessage } from '../i18n/index.js'
import { ApiError, uploadFile, uploadLocalFile } from './api/client.js'
import { classifyApiError, getUploadErrorInfo, isRetryableApiError } from './api/errors.js'
import type { FilePurpose } from './api/types.js'
import { getMode } from './family/byok.js'
import { useMeta } from './family/meta.js'
import { prepareImageForUploadParts, SLICE_COUNT_WARN } from './imagePrep.js'
import { ACCEPT_FILE_EXTS } from './uploadExts.js'

/** 允许上传的扩展名，按扩展名白名单过滤，清单见 uploadExts.ts */
export const ACCEPTED_EXTS = ACCEPT_FILE_EXTS
/** 选择文件对话框的过滤条件；末尾通配符仅为让“无扩展名”文件也能被选中，格式仍由 validateFiles 白名单拦截 */
export const ACCEPT = [...ACCEPTED_EXTS.map((ext) => `.${ext}`), '*/*'].join(',')
/** 上游 /files multipart 实测硬限 50MB；留 1MB 余量，预检按 49MB */
export const MAX_SIZE_MB = 49
/** 用户文案按上游 50MB 口径展示 */
export const MAX_SIZE_DISPLAY_MB = 50
/** #179：>49MB 且 ≤200MB 的版式文档走服务端拆分 */
export const MAX_SPLIT_SIZE_MB = 200
/** 按 user_data 上传的文件（纯文本、代码、表格、电子书）原文件上限更小 */
export const MAX_USER_DATA_SIZE_MB = 32
export const MAX_COUNT = 50
/** 同时上传的文件数 */
const MAX_CONCURRENT = 3

/** 文件扩展名（小写，不含点）；没有扩展名时为空 */
export const getFileExt = (name: string) => {
  const dot = name.lastIndexOf('.')
  return dot > 0 ? name.slice(dot + 1).toLowerCase() : ''
}

/** ZIP 与无扩展名文件允许选择，但只存 Gravbit 自有库，不送上游解析 */
export const isLocalOnlyName = (name: string) => {
  const ext = getFileExt(name)
  return ext === '' || ext === 'zip'
}

export const isAcceptedExt = (name: string) =>
  isLocalOnlyName(name) || ACCEPTED_EXTS.includes(getFileExt(name))

/** 跨端原件下载地址：同源相对路径，浏览器自动带 Cookie */
export const serverFileContentUrl = (serverId: string) =>
  `/api/v1/files/${encodeURIComponent(serverId)}/content`

/** 平台模式才有 Gravbit 自有文件库；BYOK 直连官方，不走该端点 */
export const canUseServerFileContent = () =>
  __JINGLIAO_EDITION__ === 'family' && getMode() === 'platform'

/** 需要服务端做版面解析的文档；其余非图片文件（纯文本、代码、表格、电子书）无需解析 */
const LAYOUT_RECOGNITION_EXTS = new Set(['pdf', 'doc', 'docx', 'ppt', 'pptx'])

/** 上传时的 purpose：图片不传，PDF 与 Word、PPT 做版面解析，其余按 user_data 上传 */
export const getUploadPurpose = (name: string, isImage: boolean): FilePurpose | null => {
  if (isImage) {
    return null
  }
  return LAYOUT_RECOGNITION_EXTS.has(getFileExt(name)) ? 'rich_layout_recognition' : 'user_data'
}

const mib = 1024 * 1024
const uploadLimitMB = (key: 'direct_max_bytes' | 'split_max_bytes', fallback: number) => {
  if (!canUseServerFileContent()) return fallback
  const config = useMeta.getState().config?.uploads as Record<string, unknown> | undefined
  const bytes = config?.[key]
  return typeof bytes === 'number' && Number.isSafeInteger(bytes) && bytes > 0 ? bytes / mib : fallback
}
const getDirectLimitMB = () => uploadLimitMB('direct_max_bytes', MAX_SIZE_MB)
const getSplitLimitMB = () => uploadLimitMB('split_max_bytes', MAX_SPLIT_SIZE_MB)

/** 文件允许的最大体积（MB），按上传时的 purpose 区分 */
const getMaxSizeMB = (file: File) =>
  getUploadPurpose(file.name, isImage(resolveMimeType(file))) === 'user_data'
    ? MAX_USER_DATA_SIZE_MB
    : getDirectLimitMB()

/** >49MB 且 ≤200MB：交给服务端拆分（类型是否支持由 split API 判定） */
export const isFileSplitCandidate = (file: File): boolean => {
  const bytes = file.size
  return bytes > getDirectLimitMB() * mib && bytes <= getSplitLimitMB() * mib
}

/** 添加前校验：格式 → 大小 → 数量，任一不满足即整批不添加 */
export const validateFiles = (
  files: File[],
  currentCount: number,
  options?: { allowSplit?: boolean }
): TranslationMessage | null => {
  if (files.some((file) => !isAcceptedExt(file.name))) {
    return { key: 'uploadUnsupportedFormat' }
  }
  for (const file of files) {
    const limit = getMaxSizeMB(file)
    const splitLimit = getSplitLimitMB()
    if (options?.allowSplit && file.size > splitLimit * mib) {
      return { key: 'uploadSplitTooLarge', params: { size: splitLimit } }
    }
    if (file.size > limit * 1024 * 1024) {
      if (options?.allowSplit && isFileSplitCandidate(file)) {
        continue
      }
      return limit === MAX_SIZE_MB
        ? { key: 'uploadTooLargeUpstream' }
        : { key: 'uploadMaxMBSize', params: { size: limit } }
    }
  }
  if (currentCount + files.length > MAX_COUNT) {
    return { key: 'uploadMaxFiles', params: { count: MAX_COUNT } }
  }
  return null
}

/**
 * 上传失败在附件上显示的文案：与设计稿状态对应的用具体原因，其余统一「上传失败」。
 * 服务端原文多为英文且较长，不直接展示。
 */
export const describeUploadError = (error: unknown): TranslationMessage => {
  if (classifyApiError(error) === 'serverBusy') {
    return { key: 'uploadServerBusy' }
  }
  if (getUploadErrorInfo(error)?.code === 'parseFailed') {
    return { key: 'uploadParseFailed' }
  }
  if (getUploadErrorInfo(error)?.code === 'fileTooLarge') {
    return { key: 'uploadTooLargeUpstream' }
  }
  return { key: 'uploadFileStatusFailed' }
}

type NoticeListener = (notice: LinkedMessage) => void
const noticeListeners = new Set<NoticeListener>()

/** 订阅需要额外提示的上传失败（配额达到上限），由界面层转成 toast */
export const onUploadNotice = (listener: NoticeListener) => {
  noticeListeners.add(listener)
  return () => {
    noticeListeners.delete(listener)
  }
}

/** 上游不认该格式时降级为仅存储，提示一次模型不会读取 */
const notifyLocalOnlyFallback = () => {
  const notice: TranslationMessage = { key: 'uploadLocalOnlyFallback' }
  for (const listener of noticeListeners) {
    listener(notice)
  }
}

/** 删除已上传文件的接口文档 */
const DELETE_FILE_DOCS_URL = 'https://api-docs.deepseek.com/api/delete-file'

/** 文件数或存储空间达到上限：附件上只放得下「上传失败」，原因另用 toast 说明并引导删除旧文件 */
export const describeUploadQuota = (error: unknown): LinkedMessage | undefined => {
  const info = getUploadErrorInfo(error)
  if (info?.code === 'fileTooLarge') {
    const message = error instanceof ApiError ? error.message.trim() : ''
    return message && !/^HTTP\s+\d+/i.test(message)
      ? { type: 'error', key: 'uploadFileTooLarge', params: { message } }
      : { type: 'error', key: 'uploadTooLargeUpstream' }
  }
  // Gravbit family 构建：不挂官方文档外链（统括品牌口径），文案提示删文件即可
  const link = __JINGLIAO_EDITION__ === 'family'
    ? undefined
    : ({ key: 'uploadDeleteFiles', href: DELETE_FILE_DOCS_URL } as const)
  if (info?.code === 'fileCountLimit') {
    return { type: 'error', key: 'uploadFileCountLimit', params: { limit: info.limit ?? '' }, link }
  }
  if (info?.code === 'storageLimit') {
    return { type: 'error', key: 'uploadStorageLimit', params: { limit: info.limit ?? '' }, link }
  }
  return undefined
}

type Job = () => Promise<void>
const queue: Job[] = []
let running = 0

const next = () => {
  while (running < MAX_CONCURRENT) {
    const job = queue.shift()
    if (!job) {
      return
    }
    running++
    void job().finally(() => {
      running--
      next()
    })
  }
}

/** 排队上传，最多同时上传 MAX_CONCURRENT 个；排队期间中止的任务不会发出请求 */
const enqueueUpload = (
  apiKey: string,
  file: Blob,
  name: string,
  isImage: boolean,
  signal: AbortSignal,
  onProgress?: (loaded: number, total: number) => void
) =>
  new Promise<string>((resolve, reject) => {
    queue.push(async () => {
      if (signal.aborted) {
        reject(signal.reason)
        return
      }
      try {
        const body = file instanceof File ? file : new File([file], name, { type: file.type })
        resolve(
          (await uploadFile(apiKey, body, getUploadPurpose(name, isImage), signal, onProgress)).id
        )
      } catch (error) {
        reject(error)
      }
    })
    next()
  })

/** POST /api/v1/files/local：与上游上传共用并发队列，失败落到附件卡片 */
const enqueueLocalUpload = (
  file: Blob,
  name: string,
  signal: AbortSignal,
  onProgress?: (loaded: number, total: number) => void
) =>
  new Promise<string>((resolve, reject) => {
    queue.push(async () => {
      if (signal.aborted) {
        reject(signal.reason)
        return
      }
      try {
        const body = file instanceof File ? file : new File([file], name, { type: file.type })
        resolve((await uploadLocalFile(body, signal, onProgress)).id)
      } catch (error) {
        reject(error)
      }
    })
    next()
  })

/** 上游 400 明确说不支持该格式：降级到 local-only，不整批失败 */
const isUnsupportedUploadError = (error: unknown) =>
  error instanceof ApiError &&
  error.status === 400 &&
  /unsupported|not supported|unsupported media|invalid file type|file type .*not/i.test(error.message)

/**
 * 上传任务按附件的本地 id 登记：输入框选中即开始上传，全部成功后携带 serverId 发送，
 * 不会重复上传；导入的历史附件没有任务，发送前按本地原件补传。
 * 任务只在内存里，历史附件补传未完成时，刷新后会在下次请求前重新上传。
 * uploading 带 startedAt（耗时展示）与 phase（图片预处理/实际上传，契约 §5.1）。
 */
export type UploadTask =
  | {
      status: 'uploading'
      startedAt: number
      phase: 'preparing' | 'uploading' | 'chunking'
      /** 文档上传字节进度；图片不显示 */
      progress?: { loaded: number; total: number }
    }
  | {
      status: 'done'
      serverId: string
      /** W-4：长图切片各片 file_id（含首片） */
      sliceServerIds?: string[]
      /** ZIP/无后缀或上游不支持的格式：只存自有库，不进入模型请求 */
      localOnly?: boolean
    }
  | { status: 'error'; error: TranslationMessage; retryable: boolean }

type UploadState = { tasks: Record<string, UploadTask> }

export const useUploads = create<UploadState>(() => ({ tasks: {} }))

const setTask = (id: string, task: UploadTask | null) =>
  useUploads.setState((state) => ({
    tasks: task
      ? { ...state.tasks, [id]: task }
      : Object.fromEntries(Object.entries(state.tasks).filter(([key]) => key !== id)),
  }))

/** 文档分块等预处理阶段：附件卡显示"分块处理中…"（不发起上传，调用方随后替换或回落上传） */
export const markChunking = (id: string) =>
  setTask(id, { status: 'uploading', startedAt: Date.now(), phase: 'chunking' })

/** 服务端已拆分的 part：直接登记 done，附件卡/发送流程沿用 file_id，不再重复上传 */
export const markPreuploaded = (id: string, serverId: string) =>
  setTask(id, { status: 'done', serverId })

const pending = new Map<string, { promise: Promise<string>; controller: AbortController }>()

/** 开始（或复用进行中的）上传，返回服务端 file_id；失败时任务记为 error 并抛出原错误。
 * 图片先经 prepareImageForUpload 生成上行副本（超分辨率才缩放重编码），本地原图不动。 */
export const uploadAttachment = (
  apiKey: string,
  id: string,
  blob: Blob,
  name: string,
  isImage: boolean,
  imageCount = 0
): Promise<string> => {
  const current = pending.get(id)
  if (current) {
    return current.promise
  }
  const controller = new AbortController()
  const startedAt = Date.now()
  // 文档显示总大小与上传百分比；图片沿用缩略图遮罩，不显示大小/进度。
  const initialProgress = isImage ? undefined : { loaded: 0, total: blob.size }
  const setUploadingPhase = (
    phase: 'preparing' | 'uploading',
    progress?: { loaded: number; total: number }
  ) =>
    setTask(id, {
      status: 'uploading',
      startedAt,
      phase,
      ...(progress ? { progress } : {}),
    })
  const onProgress = isImage
    ? undefined
    : (loaded: number, total: number) => setUploadingPhase('uploading', { loaded, total })
  setUploadingPhase('preparing', initialProgress)
  // BYOK 不碰 gate 自有库：ZIP/无后缀仍按原路径尝试上游，失败则显示上传失败
  const localOnlyCandidate = isLocalOnlyName(name) && canUseServerFileContent()
  type Prepared = {
    parts: Blob[]
    meta?: { count: number; width: number; height: number; sliceHeight: number; overlap: number }
    localOnly: boolean
  }
  const source: Promise<Prepared> = localOnlyCandidate
    ? Promise.resolve({ parts: [blob], localOnly: true })
    : isImage
      ? prepareImageForUploadParts(blob instanceof File ? blob : new File([blob], name, { type: blob.type }), imageCount)
          .then((prepared) => {
            setUploadingPhase('uploading')
            return { ...prepared, localOnly: false }
          })
          .catch(() => {
            // 预处理失败原样上传
            setUploadingPhase('uploading')
            return { parts: [blob], localOnly: false }
          })
      : Promise.resolve({ parts: [blob] }).then((prepared) => {
          setUploadingPhase('uploading', initialProgress)
          return { ...prepared, localOnly: false }
        })
  const promise = source
    .then(async (prepared) => {
      if (prepared.localOnly) {
        setUploadingPhase('uploading', initialProgress)
      }
      // W-4（契约 §5.1）：长图切片逐片独立上传；普通图=单件
      if (prepared.meta) {
        // 令 #014 第 5 条：日志证明片数/每片尺寸/重叠
        console.info(
          '[image-slices]',
          JSON.stringify({
            count: prepared.meta.count,
            width: prepared.meta.width,
            height: prepared.meta.height,
            sliceHeight: prepared.meta.sliceHeight,
            overlap: prepared.meta.overlap,
          })
        )
        if (prepared.meta.count > SLICE_COUNT_WARN) {
          const notice: TranslationMessage = { key: 'imageSlicesMany', params: { count: prepared.meta.count } }
          for (const listener of noticeListeners) {
            listener(notice)
          }
        }
      }
      const ids: string[] = []
      // ZIP/无后缀：直接落自有库，不做图片预处理、不送上游
      if (prepared.localOnly) {
        ids.push(await enqueueLocalUpload(blob, name, controller.signal, onProgress))
        return { ids, localOnly: true }
      }
      for (let index = 0; index < prepared.parts.length; index++) {
        const part = prepared.parts[index]!
        const partName =
          prepared.parts.length > 1
            ? name.replace(/(\.[^./\\]+)?$/, (ext) => `-p${index + 1}${ext ?? ''}`)
            : name
        try {
          ids.push(await enqueueUpload(apiKey, part, partName, isImage, controller.signal, onProgress))
        } catch (error) {
          // 上游明确不支持该格式：整份原件转存自有库，避免整批失败
          if (!isImage && canUseServerFileContent() && isUnsupportedUploadError(error)) {
            ids.length = 0
            ids.push(await enqueueLocalUpload(blob, name, controller.signal, onProgress))
            notifyLocalOnlyFallback()
            return { ids, localOnly: true }
          }
          throw error
        }
      }
      return { ids, localOnly: false }
    })
    .then(({ ids: serverIds, localOnly }) => {
      setTask(id, {
        status: 'done',
        serverId: serverIds[0]!,
        ...(serverIds.length > 1 ? { sliceServerIds: serverIds } : {}),
        ...(localOnly ? { localOnly: true } : {}),
      })
      return serverIds[0]!
    })
    .catch((error: unknown) => {
      if (controller.signal.aborted) {
        setTask(id, null)
      } else {
        setTask(id, {
          status: 'error',
          error: describeUploadError(error),
          retryable: isRetryableApiError(error),
        })
        const notice = describeUploadQuota(error)
        if (notice) {
          for (const listener of noticeListeners) {
            listener(notice)
          }
        }
      }
      throw error
    })
    .finally(() => pending.delete(id))
  pending.set(id, { promise, controller })
  return promise
}

export const cancelUpload = (id: string) => {
  pending.get(id)?.controller.abort()
  setTask(id, null)
}

/** 各扩展名对应的 MIME：部分系统（如 Windows）给不出 file.type，按扩展名补齐 */
const MIME_BY_EXT: Record<string, string> = {
  png: 'image/png',
  jpg: 'image/jpeg',
  jpeg: 'image/jpeg',
  gif: 'image/gif',
  webp: 'image/webp',
}

const VIEW_MIME_BY_EXT: Record<string, string> = {
  ...MIME_BY_EXT,
  apng: 'image/png',
  jpe: 'image/jpeg',
  jfif: 'image/jpeg',
  pjp: 'image/jpeg',
  pjpeg: 'image/jpeg',
  bmp: 'image/bmp',
  dib: 'image/bmp',
  ico: 'image/x-icon',
  cur: 'image/x-icon',
  avif: 'image/avif',
  avifs: 'image/avif',
  tif: 'image/tiff',
  tiff: 'image/tiff',
  heic: 'image/heic',
  heif: 'image/heif',
  svg: 'image/svg+xml',
  pdf: 'application/pdf',
}

/** 展示附件时只按后缀确定类型。 */
export const getFileViewType = (name: string) => {
  const ext = getFileExt(name)
  return Object.hasOwn(VIEW_MIME_BY_EXT, ext) ? VIEW_MIME_BY_EXT[ext] : ''
}

/** 取文件的 MIME：优先用浏览器给出的类型，缺失时按扩展名推断 */
export const resolveMimeType = (file: File) => file.type || MIME_BY_EXT[getFileExt(file.name)] || ''

export const isImage = (mimeType: string) => mimeType.startsWith('image/')

/** 文件扩展名（大写），用于卡片元信息 */
export const getExtension = (name: string) => {
  const dot = name.lastIndexOf('.')
  return dot > 0 ? name.slice(dot + 1).toUpperCase() : ''
}

export const formatSize = (bytes: number) => {
  if (bytes < 1024) {
    return `${bytes} B`
  }
  const units = ['KB', 'MB', 'GB']
  let value = bytes / 1024
  let unit = 0
  while (value >= 1024 && unit < units.length - 1) {
    value /= 1024
    unit++
  }
  return `${value < 10 ? value.toFixed(1) : Math.round(value)} ${units[unit]}`
}
