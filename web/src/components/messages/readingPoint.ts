/** A transient reference to rendered text, not a stored copy of the conversation. */
export type ReadingPoint = {
  node: Node
  offset: number
  inset: number
}

const lineTop = (node: Node, offset: number): number | undefined => {
  if (node.nodeType !== Node.TEXT_NODE) {
    return node instanceof HTMLElement ? node.getBoundingClientRect().top : undefined
  }
  const length = node.textContent?.length ?? 0
  if (!length) return
  const range = document.createRange()
  const start = Math.min(offset, length - 1)
  range.setStart(node, start)
  range.setEnd(node, start + 1)
  const box = range.getBoundingClientRect()
  return box.height > 0 ? box.top : undefined
}

type CaretDocument = Document & {
  caretPositionFromPoint?: (x: number, y: number) => { offsetNode: Node; offset: number } | null
}

/** Find a line at the reading edge. Keep a DOM reference, so changing line widths can
 * relocate the same character without guessing from a percentage of scrollHeight. */
export function rememberReadingPoint(track: HTMLElement, content: HTMLElement): ReadingPoint | undefined {
  const viewport = track.getBoundingClientRect()
  const textArea = content.getBoundingClientRect()
  const top = Math.max(0, viewport.top)
  const bottom = Math.min(window.innerHeight, viewport.bottom)
  const left = Math.max(0, viewport.left, textArea.left)
  const right = Math.min(window.innerWidth, viewport.right, textArea.right)
  if (right - left < 32 || bottom - top < 24) return

  const doc = document as CaretDocument
  for (const distance of [6, 20, 44, 80]) {
    const y = top + distance
    if (y >= bottom) break
    for (const x of [left + 30, left + (right - left) / 2]) {
      const caret = doc.caretPositionFromPoint?.(x, y)
      const legacy = caret ? undefined : document.caretRangeFromPoint?.(x, y)
      const node = caret?.offsetNode ?? legacy?.startContainer
      const offset = caret?.offset ?? legacy?.startOffset ?? 0
      if (node?.nodeType !== Node.TEXT_NODE || !content.contains(node)) continue
      if (!node.parentElement?.closest('[data-message-root]') || node.parentElement.closest('button')) continue
      const placed = lineTop(node, offset)
      if (placed !== undefined && placed >= top - 44 && placed < bottom) {
        return { node, offset, inset: placed - viewport.top }
      }
    }
  }

  // In browsers without a text hit-test, anchor the first intersecting block instead.
  for (const block of content.querySelectorAll<HTMLElement>('h1,h2,h3,h4,h5,h6,p,pre,li,table')) {
    const box = block.getBoundingClientRect()
    if (box.bottom > top && box.top < bottom && box.height > 0) {
      return { node: block, offset: 0, inset: box.top - viewport.top }
    }
  }
  return undefined
}

export function locateReadingPoint(track: HTMLElement, content: HTMLElement, point: ReadingPoint | undefined) {
  if (!point || !content.contains(point.node)) return
  const current = lineTop(point.node, point.offset)
  if (current === undefined) return
  const shift = current - track.getBoundingClientRect().top - point.inset
  if (Math.abs(shift) >= .75) track.scrollTop += shift
}
