import { toBlob } from 'html-to-image'
import type { CSSProperties } from 'react'
import { flushSync } from 'react-dom'
import { createRoot } from 'react-dom/client'
import JSZip from 'jszip'
import { translate } from '../../i18n/index.js'
import { ensureKatex } from '../markdown/katex.js'
import { showToast } from '../../components/base/toastState.js'
import { ShareCard } from '../../components/share/ShareCard.js'
import cardStyles from '../../components/share/ShareCard.module.css'
import type { ShareDocument, ShareSession } from '../../components/share/shareTypes.js'

const EXPORT_WIDTH = 1080
const MAX_CARD_HEIGHT = 1600
const MAX_PAGES = 400

const SHARE_THEME_SOURCES = {
  '--share-bg': '--dsw-alias-bg-base',
  '--share-surface': '--dsw-alias-bg-layer-2',
  '--share-text': '--dsw-alias-label-primary',
  '--share-secondary': '--dsw-alias-label-secondary',
  '--share-muted': '--dsw-alias-label-secondary',
  '--share-border': '--dsw-alias-border-l2',
  '--share-brand': '--dsw-alias-brand-text',
  '--share-question': '--dsw-specific-bubble',
  '--share-question-text': '--dsw-alias-label-primary',
  '--share-chip-bg': '--dsw-alias-markdown-tag',
  '--share-chip-text': '--dsw-alias-label-primary',
  '--share-font': '--dsw-font-family',
} as const

const freezeShareTheme = (): CSSProperties => {
  const probe = document.createElement('div')
  probe.style.cssText = 'position:fixed;left:-100000px;top:0;visibility:hidden;pointer-events:none;'
  document.body.append(probe)
  const snapshot: Record<string, string> = {}
  try {
    for (const [target, source] of Object.entries(SHARE_THEME_SOURCES)) {
      probe.style.setProperty('--share-theme-probe', `var(${source})`)
      const value = getComputedStyle(probe).getPropertyValue('--share-theme-probe').trim()
      if (!value) {
        throw new Error(`Share theme token is unavailable: ${source}`)
      }
      snapshot[target] = value
    }
  } finally {
    probe.remove()
  }
  return snapshot as CSSProperties
}

const nextFrame = () =>
  new Promise<void>((resolve) => {
    requestAnimationFrame(() => requestAnimationFrame(() => resolve()))
  })

const settleRender = async () => {
  await ensureKatex()
  await globalThis.document.fonts.ready
  await Promise.all(
    [...globalThis.document.images].map((image) =>
      image.decode ? image.decode().catch(() => undefined) : Promise.resolve()
    )
  )
  await nextFrame()
}

const textNodes = (node: Node) => {
  const walker = globalThis.document.createTreeWalker(node, NodeFilter.SHOW_TEXT)
  const nodes: Text[] = []
  let current = walker.nextNode()
  while (current) {
    nodes.push(current as Text)
    current = walker.nextNode()
  }
  return nodes
}

const extractSlice = (source: Node, start: number, end: number) => {
  const clone = source.cloneNode(true)
  const nodes = textNodes(clone)
  let remainingStart = start
  let remainingEnd = end
  const range = globalThis.document.createRange()
  range.selectNodeContents(clone)
  for (const node of nodes) {
    const length = node.data.length
    if (remainingStart >= length) {
      remainingStart -= length
      remainingEnd -= length
      continue
    }
    range.setStart(node, remainingStart)
    if (remainingEnd <= length) {
      range.setEnd(node, remainingEnd)
      return range.extractContents()
    }
    remainingEnd -= length
    remainingStart = 0
  }
  range.selectNodeContents(clone)
  return range.extractContents()
}

const wrapSlice = (source: Node, start: number, end: number) => {
  const fragment = extractSlice(source, start, end)
  if (source.nodeType === Node.TEXT_NODE) {
    return fragment
  }
  const wrapper = source.cloneNode(false) as Element
  wrapper.append(fragment)
  return wrapper
}

const splitTextNode = (node: Node) => {
  const length = textNodes(node).reduce((sum, item) => sum + item.data.length, 0)
  if (length < 2) {
    return null
  }
  const middle = Math.floor(length / 2)
  return [wrapSlice(node, 0, middle), wrapSlice(node, middle, length)]
}

const splitElement = (node: Element): Node[] => {
  const tag = node.tagName.toLowerCase()
  if (tag === 'table') {
    const header = node.querySelector('thead')?.cloneNode(true)
    const rows = [...(node as HTMLTableElement).querySelectorAll('tr')].filter((row) => row.parentElement?.tagName !== 'THEAD')
    return rows.map((row) => {
      const table = node.cloneNode(false) as HTMLTableElement
      if (header) {
        table.append(header.cloneNode(true))
      }
      const body = globalThis.document.createElement('tbody')
      body.append(row.cloneNode(true))
      table.append(body)
      return table
    })
  }
  if (tag === 'ul' || tag === 'ol') {
    return [...node.children].map((child) => child.cloneNode(true))
  }
  if (node.classList.contains('markdown-table-wrapper')) {
    return [...node.children].map((child) => child.cloneNode(true))
  }
  if (node.children.length > 0 && !['p', 'pre', 'blockquote', 'h1', 'h2', 'h3', 'h4', 'h5', 'h6'].includes(tag)) {
    return [...node.children].map((child) => child.cloneNode(true))
  }
  return splitTextNode(node) ?? []
}

const cloneShell = (source: HTMLElement, page: number, pageCount: number) => {
  const card = source.cloneNode(false) as HTMLElement
  const header = source.querySelector<HTMLElement>('[data-share-card] > header')?.cloneNode(true)
  const sourceBody = source.querySelector<HTMLElement>('[data-share-body]')
  const footerNode = source.querySelector<HTMLElement>('[data-share-card] > footer')?.cloneNode(true)
  const footer = footerNode instanceof HTMLElement ? footerNode : undefined
  if (!sourceBody || !header || !footer) {
    throw new Error('Share card shell is incomplete')
  }
  const body = sourceBody.cloneNode(false) as HTMLElement
  body.replaceChildren()
  const pageNumber = footer.querySelector<HTMLElement>('[data-share-page]')
  if (pageNumber) {
    pageNumber.textContent = translate('sharePageNumber', { page, count: pageCount })
  }
  card.append(header, body, footer)
  return { card, body }
}

const paginate = (source: HTMLElement, host: HTMLElement) => {
  const sourceBody = source.querySelector<HTMLElement>('[data-share-body]')
  if (!sourceBody) {
    throw new Error('Share card body is missing')
  }
  const sourceChildren = [...sourceBody.children].map((node) => node.cloneNode(true))
  const pages: { card: HTMLElement; body: HTMLElement }[] = []
  let current: { card: HTMLElement; body: HTMLElement } | null = null
  const ensurePage = () => {
    if (!current) {
      current = cloneShell(source, pages.length + 1, 1)
      pages.push(current)
      host.append(current.card)
    }
    return current
  }
  const fits = (page: { card: HTMLElement; body: HTMLElement }, node: Node) => {
    page.body.append(node)
    const fits = page.card.offsetHeight <= MAX_CARD_HEIGHT
    node.parentNode?.removeChild(node)
    return fits
  }
  const pending = [...sourceChildren]
  while (pending.length > 0) {
    const node = pending.shift()
    if (!node) {
      continue
    }
    let page = ensurePage()
    if (fits(page, node)) {
      page.body.append(node)
      continue
    }
    if (page.body.childElementCount > 0) {
      current = null
      page = ensurePage()
      if (fits(page, node)) {
        page.body.append(node)
        continue
      }
    }
    const parts =
      (node.nodeType === Node.ELEMENT_NODE ? splitElement(node as Element) : splitTextNode(node)) ?? []
    if (parts.length < 2) {
      page.body.append(node)
      continue
    }
    pending.unshift(...parts)
  }
  for (const [index, page] of pages.entries()) {
    const pageNumber = page.card.querySelector<HTMLElement>('[data-share-page]')
    if (pageNumber) {
      pageNumber.textContent = translate('sharePageNumber', { page: index + 1, count: pages.length })
    }
  }
  if (pages.length > MAX_PAGES) {
    throw new Error('Share document exceeds the safe page limit')
  }
  return pages.map((page) => page.card)
}

const renderSource = async (
  shareDocument: ShareDocument,
  host: HTMLElement,
  themeSnapshot: CSSProperties
) => {
  const mount = document.createElement('div')
  host.append(mount)
  const root = createRoot(mount)
  flushSync(() => {
    root.render(
      <div className={cardStyles.shareExportStage}>
        <ShareCard document={shareDocument} themeSnapshot={themeSnapshot} />
      </div>
    )
  })
  await settleRender()
  const source = mount.querySelector<HTMLElement>('[data-share-card]')
  if (!source) {
    root.unmount()
    throw new Error('Share card did not render')
  }
  return {
    source,
    dispose: () => {
      root.unmount()
      mount.remove()
    },
  }
}

const safeName = (title: string) =>
  title
    .replace(/[\\/:*?"<>|]/g, '-')
    .replace(/\s+/g, ' ')
    .trim()
    .slice(0, 60) || 'Gravbit'

const capture = async (card: HTMLElement, title: string, index: number, count: number) => {
  await nextFrame()
  const height = Math.max(1, Math.ceil(card.scrollHeight))
  const blob = await toBlob(card, {
    width: EXPORT_WIDTH,
    height,
    cacheBust: false,
    skipAutoScale: true,
    pixelRatio: 1,
    style: { transform: 'none', margin: '0' },
  })
  if (!blob) {
    throw new Error('Image export returned an empty blob')
  }
  const suffix = count > 1 ? `-${index + 1}` : ''
  return new File([blob], `${safeName(title)}${suffix}.png`, { type: 'image/png' })
}

const downloadFile = (file: Blob, name: string) => {
  const url = URL.createObjectURL(file)
  const anchor = globalThis.document.createElement('a')
  anchor.href = url
  anchor.download = name
  anchor.click()
  setTimeout(() => URL.revokeObjectURL(url), 30_000)
}

const downloadFiles = async (files: File[], title: string) => {
  if (files.length === 1) {
    downloadFile(files[0], files[0].name)
    return
  }
  const zip = new JSZip()
  files.forEach((file) => zip.file(file.name, file))
  const blob = await zip.generateAsync({ type: 'blob' })
  downloadFile(blob, `${safeName(title)}.zip`)
}

export const exportShareDocument = async (
  shareDocument: ShareDocument,
  action: 'save' | 'share'
) => {
  const themeSnapshot = freezeShareTheme()
  const host = globalThis.document.createElement('div')
  host.className = cardStyles.shareExportStage
  host.style.cssText =
    'position:fixed;left:-100000px;top:0;width:1080px;max-height:none;overflow:visible;pointer-events:none;'
  globalThis.document.body.append(host)
  try {
    const documents: ShareDocument[] =
      shareDocument.kind === 'sessions'
        ? shareDocument.sessions.map((session: ShareSession) => ({
            kind: 'sessions',
            title: session.title,
            sessions: [session],
          }))
        : [shareDocument]
    const cards: HTMLElement[] = []
    for (const item of documents) {
      const { source, dispose } = await renderSource(item, host, themeSnapshot)
      source.remove()
      cards.push(...paginate(source, host))
      dispose()
    }
    const files: File[] = []
    for (const [index, card] of cards.entries()) {
      files.push(await capture(card, shareDocument.title, index, cards.length))
      card.remove()
    }
    if (action === 'share' && files.length > 0 && navigator.canShare?.({ files })) {
      try {
        await navigator.share({ files, title: shareDocument.title })
        return
      } catch (error) {
        if (error instanceof DOMException && error.name === 'AbortError') {
          return
        }
      }
    }
    await downloadFiles(files, shareDocument.title)
    if (action === 'share') {
      showToast({ key: 'shareFallbackDownloaded' })
    } else if (files.length > 1) {
      showToast({ key: 'shareSavedPages', params: { count: files.length } })
    }
  } finally {
    host.remove()
  }
}
