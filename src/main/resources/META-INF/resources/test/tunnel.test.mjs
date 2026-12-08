import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import test from 'node:test'
import ts from 'typescript'

function moduleFrom(path) {
  const source = readFileSync(new URL(path, import.meta.url), 'utf8')
  const { outputText } = ts.transpileModule(source, {
    compilerOptions: { module: ts.ModuleKind.CommonJS, target: ts.ScriptTarget.ES2022 },
  })
  const exports = {}
  new Function('exports', outputText)(exports)
  return exports
}

const { projection, raw } = moduleFrom('../src/tunnel/projection.ts')
const { applyTunnelFrame } = moduleFrom('../src/proto/tunnel_state.ts')

function varint(value) {
  let bits = BigInt.asUintN(64, BigInt(value))
  const bytes = []
  while (bits >= 128n) {
    bytes.push(Number(bits & 127n) | 128)
    bits >>= 7n
  }
  return [...bytes, Number(bits)]
}

const field = (tag, value) => [...varint(tag * 8), ...varint(value)]
const opening = (motion, kind = 1) => new Uint8Array([
  0, kind, 10, ...varint(motion.length), ...motion,
  ...[800, 600, 300, 60, 45, 0.5].flatMap((value, i) => field(i + 2, raw(value))),
])
const delta = (step, puck, a, b) => new Uint8Array([
  0, 2, ...field(1, step), ...field(2, puck), ...field(5, a), ...field(7, b), ...field(9, -9007199254740993n),
])

test('projection centers the arena, scales with depth, and rejects behind the near plane', () => {
  const p = projection(800, 600, 800, 600)
  assert.deepEqual(p.project(400, 300, 0), { x: 400, y: 300, scale: 0.88 })
  assert.ok(p.project(0, 0, 300).x > p.project(0, 0, 0).x)
  assert.equal(p.project(0, 0, -1), null)
})

test('pointer round trip retains Q32.32 precision and clamps at the arena edges', () => {
  const p = projection(725, 491, 800, 600)
  for (const [x, y] of [[0, 0], [300.75, 415.0625], [800, 600]]) {
    const point = p.project(x, y, 0)
    const target = p.target(point.x, point.y)
    assert.ok(target.x - raw(x) <= 1n && target.x - raw(x) >= -1n)
    assert.ok(target.y - raw(y) <= 1n && target.y - raw(y) >= -1n)
  }
  assert.deepEqual(p.target(-20, 2000), { x: 0n, y: raw(600) })
})

test('a later motion frame replaces puck and both paddles without an intermediate delta', () => {
  const start = applyTunnelFrame(opening(field(1, 25)), null)
  const latest = applyTunnelFrame(delta(28, 710n, 310n, 410n), start)
  assert.equal(latest.motion.step, 28n)
  assert.equal(latest.motion.puckX, 710n)
  assert.equal(latest.motion.paddleAX, 310n)
  assert.equal(latest.motion.paddleBX, 410n)
  assert.equal(latest.motion.vx, -9007199254740993n)
  assert.equal(applyTunnelFrame(delta(26, 1n, 2n, 3n), latest), latest)
  assert.equal(applyTunnelFrame(delta(28, 1n, 2n, 3n), latest), latest)
  assert.equal(applyTunnelFrame(delta(28, 1n, 2n, 3n), null), null)
})

test('replay starts at step zero only on an explicit replay snapshot', () => {
  const live = applyTunnelFrame(opening(field(1, 4000)), null)
  const replay = applyTunnelFrame(opening([], 3), live)
  assert.equal(replay.motion.step, 0n)
  assert.equal(replay.replay, true)
  assert.equal(applyTunnelFrame(opening(field(1, 4002)), replay).replay, false)
})
