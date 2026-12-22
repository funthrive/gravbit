import { needsUprightEncoding } from './photoOrientation.js'

// 附件图片预处理（CONTRACT.md §5.1）：吃满 DeepSeek 视觉能力，不预先降质。
// 只处理上行副本，用户本地原图不动；仅当超过分辨率上限时缩放+重编码（WebP q90，不支持则 JPEG q90）。
// 分辨率（令 #016 终版，契约 §5.1）：**非长图单边 >2048 → 缩到 2048 + WebP q90**（全部适用；
// 2048 远超模型视觉采样上限≈1300px，照片含小字也不糊）；小图不放大（交给官方放大）。
// W-4（令 #014，契约 §5.1 超长图条款）：长图（长宽比>2.5 或 高>4096）不再压糊——纵向切分：
// 每片高 ≤4096（片高=min(4096, 宽×3)），片间重叠 60px 防切字，宽度保持原分辨率；每片独立上行。
// 长图切片仅对宽度 ≤8192 的图生效（更宽的超大图仍走 2048 缩放兜底）。

/** 非长图单边压缩目标（令 #016：统一 2048，不设截图特殊位） */
const MAX_EDGE_NORMAL = 2048
/** 长图切片允许的最大宽度（更宽的超大图走缩放兜底） */
const MAX_SLICE_WIDTH = 8192
/** @deprecated 令 #016 后不再影响压缩（统一 2048）；保留导出避免外部引用中断 */
export const MANY_IMAGES_THRESHOLD = 15
/** 重编码质量（WebP/JPEG 通用） */
const QUALITY = 0.9

/** 长图切分参数（契约 §5.1 / 令 #014） */
export const SLICE_RATIO_THRESHOLD = 2.5
export const SLICE_MAX_HEIGHT = 4096
export const SLICE_OVERLAP = 60
/** 切片数超过该值时提示 token 预算 */
export const SLICE_COUNT_WARN = 20

export type SliceMeta = {
  /** 切片总数 */
  count: number
  /** 原图尺寸 */
  width: number
  height: number
  /** 每片目标高度（末片可能更矮） */
  sliceHeight: number
  /** 片间重叠像素 */
  overlap: number
}

export type PreparedImage = {
  /** 上行副本：普通图 1 个；长图 N 个切片 */
  parts: Blob[]
  /** 仅长图切分时存在（片数/尺寸/重叠，供日志与提示） */
  meta?: SliceMeta
}

const toBlobOf = (
  canvas: HTMLCanvasElement,
  type: string
): Promise<Blob | null> =>
  new Promise((resolve) => canvas.toBlob(resolve, type, QUALITY))

/** 首选 WebP q90；导出结果不是 webp（Safari 等忽略类型参数）时 JPEG q90 兜底 */
const encodeCanvas = async (canvas: HTMLCanvasElement): Promise<Blob | null> => {
  const webp = await toBlobOf(canvas, 'image/webp')
  if (webp && webp.type === 'image/webp') {
    return webp
  }
  return toBlobOf(canvas, 'image/jpeg')
}

/**
 * 长图切分（W-4 / 契约 §5.1）：
 * 触发=长宽比>2.5 或 高>4096；纵向切片，每片高=min(4096, 宽×3)，片间重叠 60px，
 * 宽度保持原分辨率不缩；末片向上对齐保证覆盖图尾。
 */
const sliceTallImage = async (bitmap: ImageBitmap): Promise<PreparedImage | null> => {
  const { width, height } = bitmap
  const tall = height > SLICE_MAX_HEIGHT || height / width > SLICE_RATIO_THRESHOLD
  if (!tall || width > MAX_SLICE_WIDTH) {
    // 超高但更超宽的场景交给原有缩放逻辑；这里只处理"细长"图
    return null
  }
  const sliceHeight = Math.min(SLICE_MAX_HEIGHT, Math.max(1, width * 3))
  const step = Math.max(1, sliceHeight - SLICE_OVERLAP)
  const parts: Blob[] = []
  for (let sy = 0; sy < height; sy += step) {
    const sh = Math.min(sliceHeight, height - sy)
    const canvas = document.createElement('canvas')
    canvas.width = width
    canvas.height = sh
    const context = canvas.getContext('2d')
    if (!context) {
      return null
    }
    context.imageSmoothingQuality = 'high'
    context.drawImage(bitmap, 0, sy, width, sh, 0, 0, width, sh)
    const blob = await encodeCanvas(canvas)
    if (!blob) {
      return null
    }
    parts.push(blob)
    if (sy + sh >= height) {
      break
    }
  }
  return {
    parts,
    meta: { count: parts.length, width, height, sliceHeight, overlap: SLICE_OVERLAP },
  }
}

/**
 * 生成图片的上行副本（可能多片）：
 * - 非图片、无法解码 → 原样 1 个，零损失；
 * - 长图（W-4）→ 纵向切片 N 个（宽度不缩、重叠 60px、每片 ≤4096 高）；
 * - 其余超单边上限 → 等比缩放+WebP q90（JPEG 兜底）；未超上限原样。
 * imageCount 仅保留签名兼容（令 #016 后所有非长图统一 2048，不再分档）。
 */
export const prepareImageForUploadParts = async (
  file: File,
  // 令 #016 后不再影响阈值，仅保留签名兼容（调用方无需改动）
  imageCount: number
): Promise<PreparedImage> => {
  void imageCount
  if (!file.type.startsWith('image/') || file.type === 'image/gif') {
    // 动图重编码会丢动画；非图片原样
    return { parts: [file] }
  }
  let bitmap: ImageBitmap
  try {
    bitmap = await createImageBitmap(file, { imageOrientation: 'from-image' })
  } catch {
    return { parts: [file] }
  }
  try {
    const sliced = await sliceTallImage(bitmap)
    if (sliced) {
      return sliced
    }
    // 令 #016：非长图统一 2048（imageCount 参数保留兼容，不再影响阈值）
    const edgeLimit = MAX_EDGE_NORMAL
    const edge = Math.max(bitmap.width, bitmap.height)
    if (edge <= edgeLimit && !(await needsUprightEncoding(file))) {
      return { parts: [file] }
    }
    const scale = Math.min(1, edgeLimit / edge)
    const width = Math.max(1, Math.round(bitmap.width * scale))
    const height = Math.max(1, Math.round(bitmap.height * scale))
    const canvas = document.createElement('canvas')
    canvas.width = width
    canvas.height = height
    const context = canvas.getContext('2d')
    if (!context) {
      return { parts: [file] }
    }
    context.imageSmoothingQuality = 'high'
    context.drawImage(bitmap, 0, 0, width, height)
    const blob = await encodeCanvas(canvas)
    // 令 #015/#016 自证：缩放证据（源尺寸→目标尺寸/编码类型）
    console.info(
      '[image-resize]',
      JSON.stringify({ from: [bitmap.width, bitmap.height], to: [width, height], type: (blob ?? file).type })
    )
    return { parts: [blob ?? file] }
  } finally {
    bitmap.close()
  }
}

/**
 * 兼容单副本入口（旧签名）：返回首片；长图切分请用 prepareImageForUploadParts。
 */
export const prepareImageForUpload = async (
  file: File,
  imageCount: number
): Promise<Blob> => {
  const { parts } = await prepareImageForUploadParts(file, imageCount)
  return parts[0] ?? file
}
