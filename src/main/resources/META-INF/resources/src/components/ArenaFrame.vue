<template>
  <div ref="frame" class="arena-frame">
    <div ref="viewport" class="arena-viewport"
         @pointerdown.capture="gestures.down" @pointermove.capture="gestures.move"
         @pointerup.capture="gestures.up" @pointercancel.capture="gestures.up"
         @mousedown.capture="gestures.mouse" @mousemove.capture="gestures.mouse" @mouseup.capture="gestures.mouse"
         @contextmenu.capture="gestures.mouse" @auxclick.capture="gestures.mouse" @click.capture="gestures.mouse">
      <div class="arena-surface">
        <slot :logical-point="logicalPoint" :blocks-game="gestures.blocksGame" />
      </div>
    </div>
    <slot name="overlay" />
    <div class="arena-toolbar" role="group" aria-label="Arena zoom">
      <button type="button" title="Decrease arena zoom" aria-label="Decrease arena zoom"
              :disabled="arenaPercent === ZOOM_STEPS[0]" @click="step(-1)"><Minus :size="16" /></button>
      <output aria-label="Arena zoom percentage">{{ arenaPercent }}%</output>
      <button type="button" title="Increase arena zoom" aria-label="Increase arena zoom"
              :disabled="arenaPercent === ZOOM_STEPS[ZOOM_STEPS.length - 1]" @click="step(1)"><Plus :size="16" /></button>
      <button type="button" title="Reset arena zoom to 100%" aria-label="Reset arena zoom to 100%"
              @click="setZoom(100)"><RotateCcw :size="16" /></button>
    </div>
  </div>
</template>

<script setup lang="ts">
import { Minus, Plus, RotateCcw } from '@lucide/vue'
import { onBeforeUnmount, onMounted, ref, watch } from 'vue'
import {
  anchoredScroll, arenaAnchor, createWheelSteps, nearestZoom, screenToLogical, stepZoom, viewAxis, ZOOM_STEPS,
  type ZoomPercent,
} from '../arenaZoom'
import { arenaGestures } from '../arenaGestures'
import { arenaPercent, arenaSpace } from '../stores/arenaView'
import type { Point } from '../types/game'

const props = defineProps<{ viewEpoch: number }>()
const frame = ref<HTMLElement>()
const viewport = ref<HTMLElement>()
const wheelSteps = createWheelSteps()
let observer: ResizeObserver | undefined
let axes = { x: viewAxis(1, 1, 100), y: viewAxis(1, 1, 100) }
let visible = { x: 1, y: 1 }

function setLayout(percent: ZoomPercent) {
  const bounds = frame.value!.getBoundingClientRect()
  const port = viewport.value!
  port.style.setProperty('--base-width', `${bounds.width}px`)
  port.style.setProperty('--base-height', `${bounds.height}px`)
  port.style.setProperty('--arena-scale', String(percent / 100))
  visible = { x: port.clientWidth, y: port.clientHeight }
  axes = { x: viewAxis(bounds.width, visible.x, percent), y: viewAxis(bounds.height, visible.y, percent) }
}

function centre(): Point { return { x: visible.x / 2, y: visible.y / 2 } }

function anchor(screen: Point): Point {
  const port = viewport.value!
  return { x: arenaAnchor(axes.x, port.scrollLeft, screen.x), y: arenaAnchor(axes.y, port.scrollTop, screen.y) }
}

function place(relative: Point, screen: Point) {
  viewport.value?.scrollTo(anchoredScroll(axes.x, relative.x, screen.x), anchoredScroll(axes.y, relative.y, screen.y))
}

function setZoom(percent: ZoomPercent, screen?: Point, relative?: Point) {
  if (percent === arenaPercent.value) return
  const fixed = relative ?? anchor(screen ?? centre())
  arenaPercent.value = percent
  setLayout(percent)
  place(fixed, screen ?? centre())
}

function step(direction: -1 | 1) { setZoom(stepZoom(arenaPercent.value, direction)) }

function toViewport(point: Point): Point {
  const bounds = viewport.value!.getBoundingClientRect()
  return { x: point.x - bounds.left, y: point.y - bounds.top }
}

function wheel(event: WheelEvent) {
  const steps = wheelSteps(event)
  let percent = arenaPercent.value
  for (let i = 0; i < Math.min(ZOOM_STEPS.length, Math.abs(steps)); i++) {
    percent = stepZoom(percent, steps > 0 ? 1 : -1)
  }
  setZoom(percent, toViewport({ x: event.clientX, y: event.clientY }))
}

const gestures = arenaGestures({
  overflows() {
    const port = viewport.value
    return !!port && (port.scrollWidth > port.clientWidth || port.scrollHeight > port.clientHeight)
  },
  claimSpace: arenaSpace.claim,
  pan: (dx, dy) => viewport.value?.scrollBy(dx, dy),
  beginPinch(midpoint) {
    const initial = arenaPercent.value
    const fixed = anchor(toViewport(midpoint))
    return (ratio, next) => setZoom(nearestZoom(initial * ratio), toViewport(next), fixed)
  },
})

function logicalPoint(event: MouseEvent, canvas: HTMLCanvasElement, width: number, height: number) {
  if (gestures.blocksGame() || !viewport.value) return null
  const port = viewport.value
  const { left, top } = port.getBoundingClientRect()
  return screenToLogical(event, canvas.getBoundingClientRect(), { left, top, width: port.clientWidth, height: port.clientHeight }, width, height)
}

function recenter() {
  gestures.cancel()
  place({ x: 0.5, y: 0.5 }, centre())
}

onMounted(() => {
  setLayout(arenaPercent.value)
  recenter()
  observer = new ResizeObserver(() => {
    const fixed = anchor(centre())
    setLayout(arenaPercent.value)
    place(fixed, centre())
  })
  observer.observe(frame.value!)
  observer.observe(viewport.value!)
  viewport.value!.addEventListener('wheel', wheel, { passive: false })
  window.addEventListener('blur', gestures.cancel)
})
onBeforeUnmount(() => {
  observer?.disconnect()
  viewport.value?.removeEventListener('wheel', wheel)
  window.removeEventListener('blur', gestures.cancel)
})
watch(() => props.viewEpoch, recenter)
</script>

<style scoped>
.arena-frame { position: relative; width: 100%; aspect-ratio: 4 / 3; background: #14181d; border-radius: 4px; overflow: hidden; }
.arena-viewport { position: absolute; inset: 0; overflow: auto; overscroll-behavior: contain; touch-action: none; }
.arena-surface {
  position: relative;
  width: calc(var(--base-width, 100%) * var(--arena-scale, 1));
  height: calc(var(--base-height, 100%) * var(--arena-scale, 1));
  min-width: 100%; min-height: 100%; overflow: hidden;
}
.arena-surface :deep(canvas) {
  position: absolute;
  width: var(--base-width, 100%); height: var(--base-height, 100%); max-width: none;
  left: max(0px, calc((100% - var(--base-width, 100%) * var(--arena-scale, 1)) / 2));
  top: max(0px, calc((100% - var(--base-height, 100%) * var(--arena-scale, 1)) / 2));
  transform: scale(var(--arena-scale, 1)); transform-origin: top left;
}
.arena-toolbar {
  position: absolute; top: 8px; right: 8px; z-index: 1;
  display: flex; align-items: center; gap: 2px; padding: 3px;
  background: #202329; border: 1px solid #616671; border-radius: 6px;
}
.arena-toolbar button {
  display: grid; place-items: center; width: 32px; height: 32px; padding: 0; background: transparent; border-color: transparent;
}
.arena-toolbar button:hover:not(:disabled) { background: #ffffff20; }
.arena-toolbar button:disabled { opacity: 0.45; cursor: default; }
.arena-toolbar output { min-width: 5ch; text-align: center; font-variant-numeric: tabular-nums; }
@media (pointer: coarse) { .arena-toolbar button { width: 44px; height: 44px; } }
</style>
