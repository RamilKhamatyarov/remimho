import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import test from 'node:test'
import ts from 'typescript'

function load(name) {
  const source = readFileSync(new URL(`../src/${name}.ts`, import.meta.url), 'utf8')
  const { outputText } = ts.transpileModule(source, {
    compilerOptions: { module: ts.ModuleKind.CommonJS, target: ts.ScriptTarget.ES2022 },
  })
  const exports = {}
  new Function('exports', outputText)(exports)
  return exports
}

const {
  ZOOM_STEPS, stepZoom, nearestZoom, viewAxis, clampScroll, arenaAnchor, anchoredScroll, screenToLogical,
  createWheelSteps, createSpacePress,
} = load('arenaZoom')
const { arenaGestures } = load('arenaGestures')

test('the exact ladder is adjacent, bounded, and used to quantise pinch ratios', () => {
  assert.deepEqual(ZOOM_STEPS, [30, 50, 67, 80, 90, 100, 110, 120, 133, 150, 170, 200, 240, 300, 400, 500])
  for (const [index, percent] of ZOOM_STEPS.entries()) {
    assert.equal(stepZoom(percent, -1), ZOOM_STEPS[Math.max(0, index - 1)])
    assert.equal(stepZoom(percent, 1), ZOOM_STEPS[Math.min(15, index + 1)])
  }
  assert.equal(nearestZoom(145), 150)
  assert.equal(nearestZoom(10), 30)
  assert.equal(nearestZoom(900), 500)
})

test('axis sizing gives one centred fit or a bounded range, with fractional round trips', () => {
  assert.deepEqual(viewAxis(800, 800, 100), { scaled: 800, content: 800, origin: 0, limit: 0 })
  assert.deepEqual(viewAxis(800, 780, 50), { scaled: 400, content: 780, origin: 190, limit: 0 })
  const axis = viewAxis(500, 485, 133)
  assert.deepEqual(axis, { scaled: 665, content: 665, origin: 0, limit: 180 })
  assert.equal(clampScroll(axis, -40), 0)
  assert.equal(clampScroll(axis, 1000), 180)
  for (const scroll of [0, 27.5, 180]) {
    assert.ok(Math.abs(anchoredScroll(axis, arenaAnchor(axis, scroll, 130.4), 130.4) - scroll) < 1e-8)
  }
})

test('centre, pointer and midpoint anchors transfer between scales and clamp at the edges', () => {
  const old = viewAxis(800, 785, 200)
  const next = viewAxis(700, 685, 240)
  for (const [before, after] of [[392.5, 342.5], [125, 125], [220, 245]]) {
    const relative = arenaAnchor(old, 420, before)
    const scroll = anchoredScroll(next, relative, after)
    assert.ok(Math.abs(arenaAnchor(next, scroll, after) - relative) < 1e-8)
  }
  assert.equal(anchoredScroll(next, 0, 500), 0)
  assert.equal(anchoredScroll(next, 1, 0), next.limit)
  assert.equal(anchoredScroll(viewAxis(700, 685, 67), 0.9, 500), 0)
  assert.equal(arenaAnchor(old, -15, 100), arenaAnchor(old, 0, 100))
})

test('game coordinates agree at different display scales and ignore clipped content', () => {
  const visible = { left: 20, top: 20, width: 500, height: 375 }
  const zoomed = { left: -105, top: -80, width: 1000, height: 750 }
  const aim = (x, y, canvas) => screenToLogical({ clientX: x, clientY: y }, canvas, visible, 800, 600)
  assert.deepEqual(aim(70, 70, visible), { x: 80, y: 80 })
  assert.deepEqual(aim(270, 195, visible), aim(395, 270, zoomed))
  assert.equal(aim(-5, 20, zoomed), null)
  assert.equal(aim(535, 200, zoomed), null)
})

test('wheel consumes only Ctrl with detents and always prevents default at the ladder boundary', () => {
  let prevented = 0
  const steps = createWheelSteps()
  const wheel = (deltaY, ctrlKey = true, deltaMode = 0) => steps({
    deltaY, ctrlKey, deltaMode, preventDefault: () => { prevented++ },
  })
  assert.equal(wheel(-100, false), 0)
  assert.equal(prevented, 0)
  assert.equal(wheel(-40), 0)
  assert.equal(wheel(-60), 1)
  assert.equal(stepZoom(500, wheel(-3, true, 1)), 500)
  assert.equal(stepZoom(30, wheel(1, true, 2)), 30)
  assert.equal(prevented, 4)
})

test('Space release pauses once, except after a claimed pan or blur', () => {
  const key = createSpacePress()
  key.press(true)
  assert.equal(key.release(), false)
  key.press(false)
  key.press(true)
  assert.equal(key.release(), true)
  assert.equal(key.release(), false)
  key.press(false)
  assert.equal(key.claim(), true)
  assert.equal(key.release(), false)
  key.press(false)
  key.cancel()
  assert.equal(key.release(), false)
})

test('touch passes through when fitting, pans when overflowing and switches to exclusive pinch', () => {
  let overflowing = false
  const deltas = [], zoom = []
  const gate = arenaGestures({
    overflows: () => overflowing,
    claimSpace: () => false,
    pan: (...delta) => deltas.push(delta),
    beginPinch: start => (ratio, midpoint) => zoom.push({ start, ratio, midpoint }),
  })
  function touch(id, x) {
    return {
      pointerType: 'touch', pointerId: id, clientX: x, clientY: 10, cancelable: true, stopped: false,
      currentTarget: { clientWidth: 800, clientHeight: 600, getBoundingClientRect: () => ({ left: 0, top: 0 }), setPointerCapture() {} },
      stopPropagation() { this.stopped = true }, preventDefault() {},
    }
  }
  const single = touch(1, 100)
  gate.down(single)
  gate.move(single)
  assert.equal(single.stopped, false)
  assert.equal(gate.blocksGame(), false)
  gate.up(single)

  overflowing = true
  gate.down(touch(1, 100))
  gate.move(touch(1, 80))
  assert.deepEqual(deltas, [[20, 0]])
  gate.down(touch(2, 180))
  const spread = touch(2, 230)
  gate.move(spread)
  gate.move(touch(2, 130))
  assert.equal(spread.stopped, true)
  assert.deepEqual(zoom, [
    { start: { x: 130, y: 10 }, ratio: 1.5, midpoint: { x: 155, y: 10 } },
    { start: { x: 130, y: 10 }, ratio: 0.5, midpoint: { x: 105, y: 10 } },
  ])
  assert.deepEqual(deltas, [[20, 0]])
  gate.up(spread)
  gate.up(touch(1, 80))
  assert.equal(gate.blocksGame(), true, 'compatibility mouse events are still blocked after release')
})
