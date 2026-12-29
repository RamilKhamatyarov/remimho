export const ZOOM_STEPS = [30, 50, 67, 80, 90, 100, 110, 120, 133, 150, 170, 200, 240, 300, 400, 500] as const
export type ZoomPercent = typeof ZOOM_STEPS[number]

export function stepZoom(percent: ZoomPercent, direction: -1 | 1): ZoomPercent {
  return ZOOM_STEPS[Math.max(0, Math.min(ZOOM_STEPS.length - 1, ZOOM_STEPS.indexOf(percent) + direction))]
}

export function nearestZoom(percent: number): ZoomPercent {
  if (percent >= ZOOM_STEPS[ZOOM_STEPS.length - 1]) return ZOOM_STEPS[ZOOM_STEPS.length - 1]
  return ZOOM_STEPS.reduce((best, step) => Math.abs(step - percent) < Math.abs(best - percent) ? step : best)
}

export function viewAxis(base: number, viewport: number, percent: ZoomPercent) {
  const scaled = base * percent / 100
  const content = Math.max(scaled, viewport)
  return { scaled, content, origin: (content - scaled) / 2, limit: content - viewport }
}

type Axis = ReturnType<typeof viewAxis>

export function clampScroll(axis: Axis, scroll: number): number {
  return Math.max(0, Math.min(axis.limit, scroll))
}

/** Relative position in the arena, including when its old and new responsive widths differ. */
export function arenaAnchor(axis: Axis, scroll: number, screen: number): number {
  return (clampScroll(axis, scroll) + screen - axis.origin) / axis.scaled
}

export function anchoredScroll(axis: Axis, anchor: number, screen: number): number {
  return clampScroll(axis, anchor * axis.scaled + axis.origin - screen)
}

type Bounds = Pick<DOMRect, 'left' | 'top' | 'width' | 'height'>
type ScreenPoint = Pick<MouseEvent, 'clientX' | 'clientY'>
export type ArenaPoint = (event: MouseEvent, canvas: HTMLCanvasElement, width: number, height: number) => { x: number; y: number } | null

function contains(bounds: Bounds, { clientX, clientY }: ScreenPoint) {
  return clientX >= bounds.left && clientX < bounds.left + bounds.width
    && clientY >= bounds.top && clientY < bounds.top + bounds.height
}

export function screenToLogical(pointer: ScreenPoint, canvas: Bounds, visible: Bounds, width: number, height: number) {
  if (!contains(canvas, pointer) || !contains(visible, pointer)) return null
  return {
    x: (pointer.clientX - canvas.left) * width / canvas.width,
    y: (pointer.clientY - canvas.top) * height / canvas.height,
  }
}

export function createWheelSteps(detent = 100) {
  let accumulated = 0
  return (event: Pick<WheelEvent, 'ctrlKey' | 'deltaY' | 'deltaMode' | 'preventDefault'>) => {
    if (!event.ctrlKey) return 0
    event.preventDefault()
    const delta = event.deltaY * (event.deltaMode === 1 ? detent / 3 : event.deltaMode === 2 ? detent : 1)
    if (accumulated * delta < 0) accumulated = 0
    accumulated += delta
    const steps = Math.trunc(accumulated / detent)
    accumulated -= steps * detent
    return -steps
  }
}

export function createSpacePress() {
  let held = false
  let usedForPan = false
  return {
    press(repeat: boolean) {
      if (!held && !repeat) {
        held = true
        usedForPan = false
      }
    },
    claim() {
      if (!held) return false
      usedForPan = true
      return true
    },
    release() {
      const pause = held && !usedForPan
      held = false
      return pause
    },
    cancel() { held = false },
  }
}
