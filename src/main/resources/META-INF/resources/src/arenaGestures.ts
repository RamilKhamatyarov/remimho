import type { Point } from './types/game'

interface ArenaGestureView {
  overflows: () => boolean
  claimSpace: () => boolean
  pan: (dx: number, dy: number) => void
  beginPinch: (midpoint: Point) => (ratio: number, midpoint: Point) => void
}

function stop(event: Event) {
  if (event.cancelable) event.preventDefault()
  event.stopPropagation()
}

function point(event: PointerEvent): Point {
  return { x: event.clientX, y: event.clientY }
}

export function arenaGestures(view: ArenaGestureView) {
  const touches = new Map<number, Point>()
  let drag: { id: number; last: Point } | undefined
  let pinch: { distance: number; scale: ReturnType<ArenaGestureView['beginPinch']> } | undefined
  let touchClaimed = false
  let blockMouse = false

  function panFrom(event: PointerEvent) {
    drag = { id: event.pointerId, last: point(event) }
  }

  function pinchMeasure() {
    const [a, b] = touches.values()
    return { distance: Math.hypot(a.x - b.x, a.y - b.y), midpoint: { x: (a.x + b.x) / 2, y: (a.y + b.y) / 2 } }
  }

  function claim(event: PointerEvent, ids: Iterable<number>) {
    blockMouse = true
    stop(event)
    const viewport = event.currentTarget as HTMLElement
    for (const id of ids) {
      try { viewport.setPointerCapture(id) } catch { /* Synthetic or expired pointer. */ }
    }
  }

  function down(event: PointerEvent) {
    const viewport = event.currentTarget as HTMLElement
    const bounds = viewport.getBoundingClientRect()
    if (event.clientX >= bounds.left + viewport.clientWidth || event.clientY >= bounds.top + viewport.clientHeight) return

    if (event.pointerType === 'touch') {
      touches.set(event.pointerId, point(event))
      if (touches.size > 1) {
        touchClaimed = true
        drag = undefined
        if (touches.size === 2) startPinch()
      } else if (view.overflows()) {
        touchClaimed = true
        panFrom(event)
      } else {
        blockMouse = false
      }
      if (touchClaimed) claim(event, touches.keys())
      return
    }

    if (drag || touchClaimed) return stop(event)
    blockMouse = false
    if (!view.overflows() || (event.button !== 1 && (event.button !== 0 || !view.claimSpace()))) return
    panFrom(event)
    claim(event, [event.pointerId])
  }

  function startPinch() {
    const { distance, midpoint } = pinchMeasure()
    pinch = distance > 0 ? { distance, scale: view.beginPinch(midpoint) } : undefined
  }

  function move(event: PointerEvent) {
    if (event.pointerType === 'touch' && touches.has(event.pointerId)) {
      touches.set(event.pointerId, point(event))
      if (touches.size > 1) {
        if (pinch) {
          const { distance, midpoint } = pinchMeasure()
          pinch.scale(distance / pinch.distance, midpoint)
        } else startPinch()
      }
    }
    if (drag?.id === event.pointerId) {
      view.pan(drag.last.x - event.clientX, drag.last.y - event.clientY)
      drag.last = point(event)
      return stop(event)
    }
    if (touchClaimed || drag) return stop(event)
    if (event.pointerType !== 'touch') blockMouse = false
  }

  function up(event: PointerEvent) {
    if (event.pointerType === 'touch' && touches.delete(event.pointerId)) {
      if (touchClaimed) stop(event)
      if (touches.size >= 2) startPinch()
      else pinch = undefined
      if (!touches.size) touchClaimed = false
    }
    if (drag?.id === event.pointerId) {
      drag = undefined
      stop(event)
    }
  }

  function cancel() {
    drag = undefined
    pinch = undefined
    touchClaimed = false
    touches.clear()
  }

  return {
    down, move, up, cancel,
    blocksGame: () => blockMouse || !!drag || touchClaimed,
    mouse(event: MouseEvent) {
      if (blockMouse || drag || touchClaimed) stop(event)
    },
  }
}
