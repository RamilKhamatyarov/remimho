import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { createRequire } from 'node:module'
import test from 'node:test'
import ts from 'typescript'

const source = readFileSync(new URL('../src/tunnel/switch.ts', import.meta.url), 'utf8')
const { outputText } = ts.transpileModule(source, {
  compilerOptions: { module: ts.ModuleKind.CommonJS, target: ts.ScriptTarget.ES2022 },
})
const exports = {}
new Function('exports', 'require', outputText)(exports, createRequire(import.meta.url))
const { createTunnelSwitch, tunnelErrorLabel } = exports
const resetSwitch = ['TUNNEL_SWITCH', { reset: true }]

test('only a confirmed, available switch sends one atomic reset request', () => {
  const sent = []
  const state = createTunnelSwitch((...command) => {
    sent.push(command)
    return true
  })
  state.confirm()
  state.open(false)
  state.confirm()
  state.open(true)
  state.cancel()
  state.confirm()
  assert.deepEqual(sent, [])
  state.open(true)
  state.confirm()
  state.open(true)
  state.confirm()
  assert.deepEqual(sent, [resetSwitch])
  assert.equal(state.confirming.value, false)
  assert.equal(state.pending.value, true)
  state.settle()
})

test('every pending error settles, a retry confirms again, and a snapshot wins', () => {
  const sent = []
  const state = createTunnelSwitch((...command) => {
    sent.push(command)
    return true
  })
  assert.equal(state.onError('Unrelated error', false), false)
  for (const [reason, label] of [
    ['ROOM_NOT_IDLE', 'The 2D match has already started.'],
    ['TUNNEL_INVALID_RESET', 'The reset request was invalid.'],
    ['other failure', 'Could not switch to 3D Tunnel.'],
    [undefined, 'Could not switch to 3D Tunnel.'],
  ]) {
    state.open(true)
    state.confirm()
    assert.equal(state.onError(reason, false), true)
    assert.equal(state.pending.value, false)
    assert.equal(tunnelErrorLabel(state.error.value), label)
  }
  assert.deepEqual(sent, Array(4).fill(resetSwitch))
  state.settle()
  assert.equal(state.error.value, '')
  assert.equal(state.onError('ROOM_NOT_IDLE', true), true)
  assert.equal(state.error.value, '')
  assert.equal(tunnelErrorLabel('constructor'), 'Could not switch to 3D Tunnel.')
})

test('a disabled feature cannot be retried and an unaccepted send never starts pending', () => {
  const state = createTunnelSwitch(() => false)
  state.open(true)
  state.confirm()
  assert.equal(state.pending.value, false)
  assert.equal(state.error.value, 'SWITCH_DISCONNECTED')
  state.onError('TUNNEL_DISABLED', false)
  state.open(true)
  assert.equal(state.confirming.value, false)
})

test('connection loss and silence settle pending without resending', t => {
  t.mock.timers.enable({ apis: ['setTimeout'] })
  let sends = 0
  const state = createTunnelSwitch(() => {
    sends++
    return true
  }, 80)
  state.open(true)
  state.confirm()
  t.mock.timers.tick(79)
  assert.equal(state.pending.value, true)
  state.disconnect()
  t.mock.timers.tick(1)
  assert.equal(state.error.value, 'SWITCH_DISCONNECTED')
  assert.equal(state.pending.value, false)
  assert.equal(sends, 1)
  state.open(true)
  state.confirm()
  t.mock.timers.tick(80)
  assert.equal(state.error.value, 'SWITCH_TIMEOUT')
  assert.equal(state.pending.value, false)
  assert.equal(sends, 2)
})
