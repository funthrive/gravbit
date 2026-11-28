// 文档自动分块（属主定案：对齐官方网页大文件体验，规避上游文件解析 32K token 上限）
// 范围（属主定案"PDF/Word/其他/TXT 都要"）：PDF（文本型 pdfjs / 扫描件转图≤50 页走视觉）、
// DOCX（mammoth）、XLSX（SheetJS→文本）、PPTX（jszip+xml）、TXT/MD/CSV 直读；
// 老 .doc/.xls/.ppt 无法可靠解析 → 明确提示"请另存为 DOCX/XLSX"。
// 触发：提取文本按混合语言估算 > 上游 32K token 上限附近即分块；块目标 ≤20K tokens（中英混合估算）；
// 块间重叠 ~300 字；命名「原名-第i块-共n块.txt」，每块头部注明"同一文档分块，请合并理解"；
// 只生成上行副本，用户本地原文件不动；pdfjs/mammoth/jszip/xlsx 全部动态加载（不进主包）。
import { getFileExt } from '../attachments.js'

/** 上游单文件解析上限（tokens）；块目标为其 ~60%，留余量 */
const UPSTREAM_FILE_TOKEN_LIMIT = 32_000
/** 单块 token 目标 */
export const CHUNK_SIZE_TOKENS = 20_000
/** 块间重叠字符数 */
export const CHUNK_OVERLAP_CHARS = 300
/** 触发阈值：估算 token 数超过上游上限即分块（同估算口径） */
export const CHUNK_TRIGGER_TOKENS = UPSTREAM_FILE_TOKEN_LIMIT - 12_000
/** 单页文本少于该字符数视为无文本层页面（扫描件特征） */
const SCAN_TEXT_PER_PAGE_MIN = 50
/** 扫描件转图上限页数 */
export const SCAN_IMAGE_MAX_PAGES = 50

const CHUNKABLE_EXTS = new Set(['pdf', 'docx', 'pptx', 'xlsx', 'txt', 'md', 'csv'])
/** 老格式：无法可靠解析，提示用户转换后重试 */
const LEGACY_EXTS: Record<string, string> = {
  doc: 'DOCX',
  xls: 'XLSX',
  ppt: 'PPTX',
}

export const isChunkableDoc = (name: string) => CHUNKABLE_EXTS.has(getFileExt(name))
export const legacyHint = (name: string): string | null => {
  const target = LEGACY_EXTS[getFileExt(name)]
  return target ? `请将文件另存为 ${target} 后重新上传（旧格式无法自动解析）` : null
}

export type ChunkProgress = (message: string) => void

export type ChunkPlanResult =
  | { kind: 'none' }
  | { kind: 'chunks'; files: File[] }
  | { kind: 'images'; files: File[]; note: 'scanned' }

type ExtractResult = { text: string; pages?: number; scannedImages?: File[] }

/** 混合语言 token 估算：ASCII≈4 字符/token，非 ASCII（中日韩）≈1 字符/token */
export const estimateTokens = (text: string): number => {
  let ascii = 0
  let wide = 0
  for (const ch of text) {
    if (ch.codePointAt(0)! > 0x2e7f) {
      wide++
    } else {
      ascii++
    }
  }
  return Math.ceil(ascii / 4 + wide)
}

const extractTextFile = async (file: File): Promise<ExtractResult> => ({ text: await file.text() })

/** PDF：pdfjs 提取每页文本；无文本层（扫描件）时渲染页面为 JPEG 图片 */
const extractPdf = async (
  file: File,
  progress?: ChunkProgress
): Promise<ExtractResult> => {
  progress?.('pdf loading')
  const pdfjs = await import('pdfjs-dist')
  pdfjs.GlobalWorkerOptions.workerSrc = new URL('../../assets/pdf/worker.mjs', import.meta.url).href
  const data = new Uint8Array(await file.arrayBuffer())
  const doc = await pdfjs.getDocument({ data }).promise
  try {
    const pageTexts: string[] = []
    for (let index = 1; index <= doc.numPages; index++) {
      progress?.(`pdf page ${index}/${doc.numPages}`)
      const page = await doc.getPage(index)
      const content = await page.getTextContent()
      const text = content.items
        .map((item) => ('str' in item ? item.str : ''))
        .join(' ')
        .trim()
      pageTexts.push(text)
      page.cleanup()
    }
    const total = pageTexts.join('\n\n')
    const scanned = pageTexts.every((text) => text.length < SCAN_TEXT_PER_PAGE_MIN)
    if (!scanned) {
      return { text: total, pages: doc.numPages }
    }
    // 扫描件：渲染页面为图片（走视觉，≤上限页）
    const pages = Math.min(doc.numPages, SCAN_IMAGE_MAX_PAGES)
    const images: File[] = []
    const base = file.name.replace(/\.[^.]+$/, '')
    for (let index = 1; index <= pages; index++) {
      progress?.(`pdf render ${index}/${pages}`)
      const page = await doc.getPage(index)
      const viewport = page.getViewport({ scale: 2 })
      const canvas = document.createElement('canvas')
      canvas.width = Math.ceil(viewport.width)
      canvas.height = Math.ceil(viewport.height)
      const context = canvas.getContext('2d')
      if (!context) {
        continue
      }
      await page.render({ canvas, canvasContext: context, viewport }).promise
      const blob = await new Promise<Blob | null>((resolve) =>
        canvas.toBlob(resolve, 'image/jpeg', 0.85)
      )
      if (blob) {
        images.push(new File([blob], `${base}-第${index}页.jpg`, { type: 'image/jpeg' }))
      }
      page.cleanup()
    }
    return { text: '', pages: doc.numPages, scannedImages: images }
  } finally {
    void (doc as unknown as { cleanup?: () => void }).cleanup?.()
  }
}

const extractDocx = async (file: File, progress?: ChunkProgress): Promise<ExtractResult> => {
  progress?.('docx loading')
  const mammoth = await import('mammoth')
  const result = await mammoth.extractRawText({ arrayBuffer: await file.arrayBuffer() })
  return { text: result.value }
}

const extractXlsx = async (file: File, progress?: ChunkProgress): Promise<ExtractResult> => {
  progress?.('xlsx loading')
  // 0.20.3 维护分支（SheetJS API 兼容）；不使用 npm 0.18.5 CVE 版本
  const XLSX = await import('@e965/xlsx')
  const workbook = XLSX.read(await file.arrayBuffer(), { type: 'array' })
  const parts: string[] = []
  for (const name of workbook.SheetNames) {
    const sheet = workbook.Sheets[name]
    if (!sheet) {
      continue
    }
    const csv = XLSX.utils.sheet_to_csv(sheet)
    if (csv.trim()) {
      parts.push(`【工作表：${name}】\n${csv}`)
    }
  }
  return { text: parts.join('\n\n') }
}

const extractPptx = async (file: File, progress?: ChunkProgress): Promise<ExtractResult> => {
  progress?.('pptx loading')
  const JSZip = (await import('jszip')).default
  const zip = await JSZip.loadAsync(await file.arrayBuffer())
  const slides = Object.keys(zip.files)
    .filter((path) => /^ppt\/slides\/slide\d+\.xml$/.test(path))
    .sort((a, b) => Number(a.match(/\d+/)?.[0] ?? 0) - Number(b.match(/\d+/)?.[0] ?? 0))
  const parts: string[] = []
  for (const path of slides) {
    const xml = await zip.files[path].async('string')
    const texts = [...xml.matchAll(/<a:t>([^<]*)<\/a:t>/g)].map((match) => match[1])
    if (texts.length > 0) {
      parts.push(texts.join('\n'))
    }
  }
  return { text: parts.join('\n\n') }
}

/** 按混合语言 token 估算切到目标预算内：优先段落边界，块间保留重叠 */
export const splitIntoChunksByTokens = (text: string, sizeTokens = CHUNK_SIZE_TOKENS): string[] => {
  const chunks: string[] = []
  let start = 0
  while (start < text.length) {
    let end = Math.min(start + text.length, text.length)
    // 目标窗口（估算 ≤sizeTokens），按字符近似推进
    let windowEnd = start
    let budget = sizeTokens
    let lastBreak = start
    while (windowEnd < text.length) {
      const ch = text[windowEnd]
      const cost = ch.codePointAt(0)! > 0x2e7f ? 1 : 0.25
      budget -= cost
      windowEnd++
      if (ch === '\n') {
        lastBreak = windowEnd
      }
      if (budget <= 0) {
        break
      }
    }
    end = windowEnd
    if (end < text.length) {
      // 在目标窗口末尾 2000 字符内找最近的段落/换行边界
      const boundaryWindow = text.slice(Math.max(start, end - 2000), end)
      const paraBreak = Math.max(boundaryWindow.lastIndexOf('\n\n'), boundaryWindow.lastIndexOf('\n'))
      if (paraBreak > 0) {
        end = Math.max(start, end - 2000) + paraBreak + 1
      }
    }
    if (end <= start) {
      end = start + 1
    }
    if (lastBreak > start && lastBreak < end - 100) {
      end = lastBreak
    }
    chunks.push(text.slice(start, end))
    if (end >= text.length) {
      break
    }
    // 重叠：回退 ~300 字符（按估算预算）
    let overlapStart = end
    let overlapBudget = CHUNK_OVERLAP_CHARS
    while (overlapStart > start && overlapBudget > 0) {
      overlapStart--
      overlapBudget -= text[overlapStart].codePointAt(0)! > 0x2e7f ? 1 : 0.25
    }
    // 令 #136 W1：尾部剩余不足重叠窗口时 overlapStart 可能回到 start，必须强制前进，
    // 否则会无限生成同一短块（大 XLSX 触发页面卡死）。
    start = overlapStart > start ? overlapStart : end
  }
  return chunks
}

/**
 * 判定并生成文档分块方案：
 * - 不需要分块/非文档 → { kind: 'none' }（走现有原文件上传路径）
 * - 文本超阈值 → 多块文本文件（每块头部注明合并理解）
 * - 扫描 PDF → 页面图片文件组 + note（调用方提示走视觉）
 */
export const planDocumentChunks = async (
  file: File,
  progress?: ChunkProgress
): Promise<ChunkPlanResult> => {
  if (!isChunkableDoc(file.name)) {
    return { kind: 'none' }
  }
  const ext = getFileExt(file.name)
  let extracted: ExtractResult
  try {
    if (ext === 'pdf') {
      extracted = await extractPdf(file, progress)
    } else if (ext === 'docx') {
      extracted = await extractDocx(file, progress)
    } else if (ext === 'xlsx') {
      extracted = await extractXlsx(file, progress)
    } else if (ext === 'pptx') {
      extracted = await extractPptx(file, progress)
    } else {
      extracted = await extractTextFile(file)
    }
  } catch {
    // 提取失败（损坏/加密/不支持）→ 走原路径，由服务端判定
    return { kind: 'none' }
  }
  if (extracted.scannedImages && extracted.scannedImages.length > 0) {
    return { kind: 'images', files: extracted.scannedImages, note: 'scanned' }
  }
  if (estimateTokens(extracted.text) < CHUNK_TRIGGER_TOKENS) {
    return { kind: 'none' }
  }
  progress?.('chunking')
  const parts = splitIntoChunksByTokens(extracted.text)
  const base = file.name.replace(/\.[^.]+$/, '')
  const total = parts.length
  const files = parts.map(
    (part, index) =>
      new File(
        [`【《${file.name}》第 ${index + 1}/${total} 块】同一文档分块，请合并理解。\n\n${part}`],
        `${base}-第${index + 1}块-共${total}块.txt`,
        { type: 'text/plain' }
      )
  )
  return { kind: 'chunks', files }
}
