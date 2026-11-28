import { useCallback, useEffect, useLayoutEffect, useRef, useState, type ReactNode } from 'react'
import { createPortal } from 'react-dom'
import { useTranslate } from '../../i18n/index.js'
import type { Session } from '../../services/chat/types.js'
import { copyText } from '../../utils/clipboard.js'
import { IconCheckedOutline14, IconCopyOutline16 } from '../base/icons.js'
import { showToast } from '../base/toastState.js'
import { useShareStore } from '../share/shareCardState.js'
import styles from './MessageSelection.module.css'

type MenuState = {
  x: number
  y: number
  allSelected: boolean
}

const SELECTABLE_SELECTOR =
  '[data-selection-text], .bubbleText, .ds-assistant-message-main-content'
const OTHER_UI_SELECTOR =
  '[role="dialog"], [role="alertdialog"], [role="menu"], [role="listbox"], [role="tooltip"], [aria-modal="true"]'

const IconImageOutline16 = () => (
  <svg width={16} height={16} viewBox="0 0 16 16" fill="none" aria-hidden="true">
    <g stroke="currentColor" strokeWidth="1.25" strokeLinecap="round" strokeLinejoin="round">
      <rect x="1.75" y="2.25" width="12.5" height="11.5" rx="2" />
      <circle cx="5.5" cy="6" r="1" />
      <path d="m2 11 3-2 2.5 2 3.5-4 3 3" />
    </g>
  </svg>
)

const selectedRoot = (node: Node | null) =>
  node instanceof Element
    ? node.closest<HTMLElement>('[data-message-root]')
    : node?.parentElement?.closest<HTMLElement>('[data-message-root]') ?? null

const selectablesFor = (root: HTMLElement) =>
  [...root.querySelectorAll<HTMLElement>(SELECTABLE_SELECTOR)]

const isSelectionSurface = (target: EventTarget | null, host: HTMLElement | null) => {
  const element = target instanceof Element ? target : target instanceof Node ? target.parentElement : null
  if (!element || !host?.contains(element) || !element.closest(SELECTABLE_SELECTOR)) {
    return false
  }
  return !element.closest(
    'button, input, textarea, select, [role="button"], [role="menuitem"], [contenteditable="true"]'
  )
}

const isUiVisible = (element: Element) => {
  if (element.closest('[hidden], [aria-hidden="true"]')) {
    return false
  }
  for (let current: Element | null = element; current; current = current.parentElement) {
    const style = globalThis.getComputedStyle(current)
    if (style.display === 'none' || style.visibility === 'hidden') {
      return false
    }
  }
  return true
}

const openedOtherUi = (node: Node) => {
  if (!(node instanceof Element)) {
    return false
  }
  const controlledId = node.getAttribute('aria-controls')
  const controlled = controlledId ? document.getElementById(controlledId) : null
  const ui =
    node.closest(OTHER_UI_SELECTOR) ??
    controlled?.closest(OTHER_UI_SELECTOR) ??
    node.querySelector(OTHER_UI_SELECTOR)
  return Boolean(ui && !ui.closest('[data-text-selection-menu]') && isUiVisible(ui))
}

const coversSelectableRange = (range: Range, first: HTMLElement, last: HTMLElement) => {
  const full = document.createRange()
  full.setStart(first, 0)
  full.setEnd(last, last.childNodes.length)
  return (
    range.compareBoundaryPoints(Range.START_TO_START, full) === 0 &&
    range.compareBoundaryPoints(Range.END_TO_END, full) === 0
  )
}

const selectionLineHeight = (first: HTMLElement) => {
  const walker = document.createTreeWalker(first, NodeFilter.SHOW_TEXT)
  let node = walker.nextNode()
  while (node && !node.textContent?.trim()) {
    node = walker.nextNode()
  }
  if (node?.parentElement) {
    const computed = Number.parseFloat(globalThis.getComputedStyle(node.parentElement).lineHeight)
    if (Number.isFinite(computed) && computed > 0) {
      return computed
    }
  }
  if (node?.textContent) {
    const probe = document.createRange()
    probe.setStart(node, 0)
    probe.setEnd(node, Math.min(1, node.textContent.length))
    const height = probe.getBoundingClientRect().height
    if (height > 0) {
      return height
    }
  }
  return first.getBoundingClientRect().height || 24
}

const menuPlacement = (
  rect: DOMRect,
  width: number,
  height: number,
  anchorX: number,
  lineHeight: number
) => {
  const x = Math.min(Math.max(8, anchorX), window.innerWidth - width - 8)
  const pageTop =
    globalThis.document.querySelector<HTMLElement>('[data-shell="header"]')?.getBoundingClientRect()
      .bottom ?? 0
  const above = rect.top - height - 10
  const below = rect.bottom + 10
  const y =
    above >= pageTop
      ? above
      : below + height <= window.innerHeight - 8
        ? below
        : pageTop + lineHeight
  return { x, y }
}

export const MessageSelection = ({
  session,
  children,
}: {
  session: Session
  children: ReactNode
}) => {
  const t = useTranslate()
  const openShare = useShareStore((state) => state.open)
  const shareDocument = useShareStore((state) => state.document)
  const hostRef = useRef<HTMLDivElement>(null)
  const menuRef = useRef<HTMLDivElement>(null)
  const rangeRef = useRef<Range | null>(null)
  const anchorRef = useRef<{ x: number; y: number } | null>(null)
  const frameRef = useRef(0)
  const [menu, setMenu] = useState<MenuState | null>(null)

  const clear = useCallback(() => {
    cancelAnimationFrame(frameRef.current)
    rangeRef.current = null
    setMenu(null)
    window.getSelection()?.removeAllRanges()
  }, [])

  const update = useCallback(() => {
    cancelAnimationFrame(frameRef.current)
    frameRef.current = requestAnimationFrame(() => {
      const host = hostRef.current
      const selection = window.getSelection()
      if (!host || !selection || selection.rangeCount === 0 || selection.isCollapsed) {
        rangeRef.current = null
        setMenu(null)
        return
      }
      const active = globalThis.document.activeElement
      if (active instanceof HTMLInputElement || active instanceof HTMLTextAreaElement) {
        rangeRef.current = null
        setMenu(null)
        return
      }
      const range = selection.getRangeAt(0)
      const root = selectedRoot(range.commonAncestorContainer)
      if (!root || !host.contains(root)) {
        rangeRef.current = null
        setMenu(null)
        return
      }
      const selectables = selectablesFor(root)
      if (
        selectables.length === 0 ||
        !selectables.some((selectable) => selectable.contains(range.startContainer)) ||
        !selectables.some((selectable) => selectable.contains(range.endContainer))
      ) {
        rangeRef.current = null
        setMenu(null)
        return
      }
      const text = selection.toString()
      if (!text.trim()) {
        rangeRef.current = null
        setMenu(null)
        return
      }
      const rect = range.getBoundingClientRect()
      const first = selectables[0]
      const last = selectables[selectables.length - 1]
      const allSelected = coversSelectableRange(range, first, last)
      const width = allSelected ? 132 : 196
      const placement = menuPlacement(
        rect,
        width,
        44,
        anchorRef.current?.x ?? rect.left,
        selectionLineHeight(first)
      )
      rangeRef.current = range.cloneRange()
      setMenu({ ...placement, allSelected })
    })
  }, [])

  useLayoutEffect(() => {
    const element = menuRef.current
    const range = rangeRef.current
    if (!menu || !element || !range) {
      return
    }
    const selectionRect = range.getBoundingClientRect()
    const root = selectedRoot(range.commonAncestorContainer)
    const first = root ? selectablesFor(root)[0] : null
    if (!first) {
      return
    }
    const placement = menuPlacement(
      selectionRect,
      element.offsetWidth,
      element.offsetHeight,
      anchorRef.current?.x ?? selectionRect.left,
      selectionLineHeight(first)
    )
    setMenu((current) =>
      current &&
      (Math.abs(current.x - placement.x) > 0.5 || Math.abs(current.y - placement.y) > 0.5)
        ? { ...current, ...placement }
        : current
    )
  }, [menu])

  useEffect(() => {
    const onFocusIn = (event: FocusEvent) => {
      const target = event.target
      if (!(target instanceof Node)) {
        return
      }
      if (target instanceof Element && target.closest('[data-text-selection-menu]')) {
        return
      }
      if (!isSelectionSurface(target, hostRef.current)) {
        clear()
      }
    }
    const onPointerDown = (event: PointerEvent) => {
      const target = event.target
      if (!(target instanceof Node)) {
        return
      }
      if (target instanceof Element && target.closest('[data-text-selection-menu]')) {
        return
      }
      if (!isSelectionSurface(target, hostRef.current)) {
        clear()
      }
    }
    const onFileInputClick = (event: MouseEvent) => {
      if (event.target instanceof HTMLInputElement && event.target.type === 'file') {
        clear()
      }
    }
    document.addEventListener('selectionchange', update)
    document.addEventListener('focusin', onFocusIn)
    document.addEventListener('pointerdown', onPointerDown, true)
    document.addEventListener('click', onFileInputClick, true)
    window.addEventListener('scroll', update, true)
    window.addEventListener('resize', update)
    return () => {
      cancelAnimationFrame(frameRef.current)
      document.removeEventListener('selectionchange', update)
      document.removeEventListener('focusin', onFocusIn)
      document.removeEventListener('pointerdown', onPointerDown, true)
      document.removeEventListener('click', onFileInputClick, true)
      window.removeEventListener('scroll', update, true)
      window.removeEventListener('resize', update)
    }
  }, [update, clear])

  useEffect(() => {
    if (shareDocument) {
      clear()
    }
  }, [shareDocument, clear])

  useEffect(() => {
    if (!menu) {
      return
    }
    const observer = new MutationObserver((records) => {
      if (
        records.some(
          (record) =>
            [...record.addedNodes].some(openedOtherUi) ||
            (record.type === 'attributes' && openedOtherUi(record.target))
        )
      ) {
        clear()
      }
    })
    observer.observe(document.body, {
      childList: true,
      subtree: true,
      attributes: true,
      attributeFilter: [
        'aria-hidden',
        'aria-controls',
        'aria-expanded',
        'hidden',
        'open',
        'class',
        'style',
        'role',
      ],
    })
    return () => observer.disconnect()
  }, [menu, clear])

  useEffect(clear, [session.id, clear])

  const finish = () => {
    clear()
  }

  const copy = async () => {
    const text = window.getSelection()?.toString() ?? rangeRef.current?.toString() ?? ''
    finish()
    showToast({ key: (await copyText(text)) ? 'copied' : 'copyFailed' })
  }

  const selectAll = () => {
    const range = rangeRef.current
    const root = range ? selectedRoot(range.commonAncestorContainer) : null
    const selectables = root ? selectablesFor(root) : []
    const first = selectables[0]
    const last = selectables[selectables.length - 1]
    if (!first || !last) {
      return
    }
    const next = document.createRange()
    next.setStart(first, 0)
    next.setEnd(last, last.childNodes.length)
    const selection = window.getSelection()
    selection?.removeAllRanges()
    selection?.addRange(next)
    rangeRef.current = next
    update()
  }

  const share = () => {
    const range = rangeRef.current
    if (!range) {
      return
    }
    const holder = document.createElement('div')
    holder.append(range.cloneContents())
    holder.querySelectorAll('[data-selection-exclude]').forEach((node) => node.remove())
    const payload = {
      kind: 'excerpt' as const,
      title: session.title || t('untitledChat'),
      html: holder.innerHTML,
      text: range.toString(),
      excerptedAt: new Date().toISOString(),
    }
    openShare(payload)
    finish()
  }

  return (
    <>
      <div
        ref={hostRef}
        className={styles.host}
        onPointerDownCapture={(event) => {
          anchorRef.current = { x: event.clientX, y: event.clientY }
        }}
      >
        {children}
      </div>
      {menu
        ? createPortal(
            <div
              ref={menuRef}
              className={styles.menu}
              data-text-selection-menu
              role="menu"
              aria-label={t('textSelectionMenu')}
              style={{ left: menu.x, top: menu.y }}
              onPointerDown={(event) => event.preventDefault()}
            >
              <button type="button" role="menuitem" onClick={() => void copy()}>
                <span aria-hidden="true">
                  <IconCopyOutline16 />
                </span>
                <span>{t('copy')}</span>
              </button>
              {!menu.allSelected ? (
                <button type="button" role="menuitem" onClick={selectAll}>
                  <span className={styles.selectAllIcon} aria-hidden="true">
                    <IconCheckedOutline14 />
                  </span>
                  <span>{t('selectAll')}</span>
                </button>
              ) : null}
              <button type="button" role="menuitem" onClick={share}>
                <IconImageOutline16 />
                <span>{t('generateImage')}</span>
              </button>
            </div>,
            document.body
          )
        : null}
    </>
  )
}
