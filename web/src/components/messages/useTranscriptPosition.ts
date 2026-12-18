import { useCallback, useLayoutEffect, useRef, useState, type RefObject } from 'react'
import { locateReadingPoint, rememberReadingPoint, type ReadingPoint } from './readingPoint.js'

const gap = (track: HTMLElement) => track.scrollHeight - track.clientHeight - track.scrollTop
const atEnd = (track: HTMLElement) => gap(track) <= 2

/** Scroll intent and geometry are separate. Reflow alone cannot opt a reader back in. */
export function useTranscriptPosition(
  trackRef: RefObject<HTMLDivElement>,
  contentRef: RefObject<HTMLDivElement>,
  mobile: boolean,
  streaming: boolean
) {
  const pinned = useRef(true)
  const observedTop = useRef(0)
  const anchor = useRef<ReadingPoint>()
  const work = useRef<number>()
  const live = useRef(streaming)
  live.current = streaming
  const [showLatest, setShowLatest] = useState(false)

  const showControl = useCallback((track: HTMLElement) => {
    setShowLatest(!atEnd(track) && (!pinned.current || !live.current))
  }, [])
  const stopQueuedFollow = useCallback(() => {
    if (work.current === undefined) return
    cancelAnimationFrame(work.current)
    work.current = undefined
  }, [])
  const commitEnd = useCallback(() => {
    const track = trackRef.current
    if (!track) return
    if (!atEnd(track)) track.scrollTop = track.scrollHeight
    observedTop.current = track.scrollTop
    showControl(track)
  }, [trackRef, showControl])
  const resume = useCallback(() => {
    stopQueuedFollow()
    pinned.current = true
    anchor.current = undefined
    commitEnd()
  }, [commitEnd, stopQueuedFollow])
  const pause = useCallback(() => {
    pinned.current = false
    stopQueuedFollow()
  }, [stopQueuedFollow])
  const updateAnchor = useCallback(() => {
    const track = trackRef.current
    const content = contentRef.current
    if (!track || !content) return
    observedTop.current = track.scrollTop
    anchor.current = rememberReadingPoint(track, content)
    showControl(track)
  }, [trackRef, contentRef, showControl])

  // Rendering can resize text several times within one frame. Only the freshest edge matters.
  const requestEnd = useCallback(() => {
    if (!live.current || !pinned.current || work.current !== undefined) return
    work.current = requestAnimationFrame(() => {
      work.current = undefined
      if (live.current && pinned.current) commitEnd()
    })
  }, [commitEnd])
  const finish = useCallback(() => {
    if (pinned.current) commitEnd()
  }, [commitEnd])

  useLayoutEffect(() => {
    const track = trackRef.current
    const content = contentRef.current
    if (!track || !content) return
    if (pinned.current) commitEnd()
    else {
      track.scrollTop = observedTop.current
      locateReadingPoint(track, content, anchor.current)
      observedTop.current = track.scrollTop
      showControl(track)
    }

    let travel = 0
    let until = 0
    let touch: { x: number; y: number } | undefined
    let sampling: number | undefined
    const markIntent = (direction: number) => {
      travel = direction
      until = performance.now() + 320
      if (direction < 0 && track.scrollTop > .75) {
        if (pinned.current) anchor.current = rememberReadingPoint(track, content)
        pause()
      }
    }
    const captureSoon = () => {
      if (sampling !== undefined) return
      sampling = requestAnimationFrame(() => {
        sampling = undefined
        if (!pinned.current) updateAnchor()
      })
    }
    const onScroll = () => {
      const next = track.scrollTop
      const moved = Math.sign(next - observedTop.current)
      observedTop.current = next
      if (moved && performance.now() <= until && (!travel || travel === moved)) {
        until = performance.now() + 320
        if (moved < 0) pause()
        if (moved > 0 && atEnd(track)) resume()
        if (!pinned.current) captureSoon()
      }
      showControl(track)
    }
    const ownsMotion = (target: EventTarget | null, direction: number) => {
      for (let cur = target instanceof HTMLElement ? target : null; cur && cur !== track; cur = cur.parentElement) {
        if (cur.scrollHeight > cur.clientHeight + 2 &&
          /^(auto|scroll)$/.test(getComputedStyle(cur).overflowY) &&
          (direction < 0 ? cur.scrollTop > 1 : gap(cur) > 1)) return false
      }
      return true
    }
    const onWheel = (event: WheelEvent) => {
      const direction = Math.sign(event.deltaY)
      if (!event.ctrlKey && direction && Math.abs(event.deltaY) >= Math.abs(event.deltaX) &&
        ownsMotion(event.target, direction)) markIntent(direction)
    }
    const onTouchStart = (event: TouchEvent) => {
      const finger = event.touches.length === 1 ? event.touches.item(0) : null
      touch = finger ? { x: finger.clientX, y: finger.clientY } : undefined
    }
    const onTouchMove = (event: TouchEvent) => {
      const finger = event.touches.length === 1 ? event.touches.item(0) : null
      if (!finger || !touch) return
      const dy = touch.y - finger.clientY
      if (Math.abs(dy) >= 5 && Math.abs(dy) > Math.abs(touch.x - finger.clientX)) {
        if (ownsMotion(event.target, Math.sign(dy))) markIntent(Math.sign(dy))
        touch = { x: finger.clientX, y: finger.clientY }
      }
    }
    const onTouchEnd = () => { touch = undefined }
    const onPointerDown = (event: PointerEvent) => {
      if (event.pointerType === 'mouse' && event.target === track) markIntent(0)
    }
    const onKey = (event: KeyboardEvent) => {
      if (event.defaultPrevented || event.altKey ||
        (event.target instanceof HTMLElement &&
          event.target.closest('textarea,input,select,button,[contenteditable="true"]'))) return
      if (['ArrowUp', 'PageUp', 'Home'].includes(event.key) || (event.key === ' ' && event.shiftKey)) markIntent(-1)
      else if (['ArrowDown', 'PageDown', 'End', ' '].includes(event.key)) markIntent(1)
    }

    const onDisclosure = (event: MouseEvent) => {
      const control = event.target instanceof Element
        ? event.target.closest<HTMLElement>('button[data-transcript-disclosure]')
        : null
      if (!control || !content.contains(control)) return
      // Toggling the currently generating thinking section is not a request
      // to stop following. A detached reader can fold around the actual control.
      if (pinned.current && control.dataset.thinkingActive === 'true') return
      pause()
      anchor.current = {
        node: control,
        offset: 0,
        inset: control.getBoundingClientRect().top - track.getBoundingClientRect().top,
      }
    }
    const resize = new ResizeObserver(() => {
      if (pinned.current) requestEnd()
      else if (sampling === undefined) {
        locateReadingPoint(track, content, anchor.current)
        observedTop.current = track.scrollTop
      }
      showControl(track)
    })
    resize.observe(content)
    resize.observe(track)
    track.addEventListener('scroll', onScroll, { passive: true })
    track.addEventListener('wheel', onWheel, { passive: true })
    track.addEventListener('touchstart', onTouchStart, { passive: true })
    track.addEventListener('touchmove', onTouchMove, { passive: true })
    track.addEventListener('touchend', onTouchEnd, { passive: true })
    track.addEventListener('touchcancel', onTouchEnd, { passive: true })
    track.addEventListener('pointerdown', onPointerDown, { passive: true })
    track.addEventListener('keydown', onKey)
    track.addEventListener('click', onDisclosure, true)
    return () => {
      resize.disconnect()
      track.removeEventListener('scroll', onScroll)
      track.removeEventListener('wheel', onWheel)
      track.removeEventListener('touchstart', onTouchStart)
      track.removeEventListener('touchmove', onTouchMove)
      track.removeEventListener('touchend', onTouchEnd)
      track.removeEventListener('touchcancel', onTouchEnd)
      track.removeEventListener('pointerdown', onPointerDown)
      track.removeEventListener('keydown', onKey)
      track.removeEventListener('click', onDisclosure, true)
      if (sampling !== undefined) cancelAnimationFrame(sampling)
      stopQueuedFollow()
    }
  }, [commitEnd, contentRef, mobile, pause, requestEnd, resume, showControl, stopQueuedFollow, trackRef, updateAnchor])

  return { showLatest, resume, pause, updateAnchor, requestEnd, finish }
}
