import { ref, shallowRef } from 'vue'
import type { Ref } from 'vue'
import type { GameState, OneTimerEffect, PaddleSide, RemoteCursor, TurboHudState, TurboSideState } from '../types/game'
import { GameStateDelta as protoGameStateDelta } from '../proto/game_state'
import { applyTunnelFrame } from '../proto/tunnel_state'
import { comboFeedback } from '../comboFeedback'
import type { TunnelViewState } from '../proto/tunnel_state'
import { configureGameLoop, enqueueDelta } from './useGameLoop'
import { captureBuffer } from '../diagnostics/captureBuffer'
import { createTunnelSwitch } from '../tunnel/switch'

export const captureClientConfig = { clientInterpolation: false }
export const captureEnabledRef = ref(false)
export const tunnelEnabled = ref(false)
export const tunnelState = shallowRef<TunnelViewState | null>(null)
export const tunnelSwitch = createTunnelSwitch(send)
export const tunnelOperationError = ref('')
let captureToken: string | null = null

export const gameStateRef: Ref<GameState | null> = ref<GameState | null>(null)
export const connectedRef: Ref<boolean> = ref(false)
export const turboStateRef: Ref<TurboHudState> = ref<TurboHudState>({ states: [] })
export const remoteCursorsRef: Ref<RemoteCursor[]> = ref<RemoteCursor[]>([])
export const oneTimerEffectRef: Ref<OneTimerEffect | null> = ref<OneTimerEffect | null>(null)
export const comboMessageRef = ref<{ text: string; side: PaddleSide; startedAtMs: number } | null>(null)
export const combinationResultRef = ref<{ ok: boolean; message: string } | null>(null)

const JSON_FALLBACK_ENABLED = true
const DEFAULT_ROOM_ID = 'default'
const RECONNECT_DELAY_MS = 1000
const TIMESHIFT_THROTTLE_MS = 40
const CURSOR_THROTTLE_MS = 33

let socket: WebSocket | null = null
let reconnectTimer: ReturnType<typeof setTimeout> | null = null
let initialized = false
let currentRoomId = roomIdFromLocation()
let currentSide = sideFromLocation()

function roomIdFromLocation(): string {
  const url = new URL(window.location.href)
  return url.searchParams.get('roomId') ?? window.location.pathname.split('/').filter(Boolean)[0] ?? DEFAULT_ROOM_ID
}

function sideFromLocation(): PaddleSide {
  const side = new URL(window.location.href).searchParams.get('side')?.toUpperCase()
  return side === 'A' ? 'A' : 'B'
}

function mergeDelta(delta: Record<string, unknown>, base?: GameState | null): GameState {
  const previous = delta['fullState'] === true ? makeInitialState() : (base ?? gameStateRef.value ?? makeInitialState())
  const next: GameState = { ...previous }

  applyPuckDelta(next, delta)
  applyScoreDelta(next, delta)
  applyFieldDelta(next, delta)
  applyCollectionDelta(next, delta)

  return next
}

function applyPuckDelta(state: GameState, delta: Record<string, unknown>) {
  if (delta['puckX'] !== undefined) state.puck = { ...state.puck, x: delta['puckX'] as number }
  if (delta['puckY'] !== undefined) state.puck = { ...state.puck, y: delta['puckY'] as number }
  if (delta['puckVx'] !== undefined) state.puck = { ...state.puck, vx: delta['puckVx'] as number }
  if (delta['puckVy'] !== undefined) state.puck = { ...state.puck, vy: delta['puckVy'] as number }
  if (delta['puckSpin'] !== undefined) state.puck = { ...state.puck, spin: delta['puckSpin'] as number }
  if (delta['puckSpinRemainingMs'] !== undefined) state.puck = { ...state.puck, spinRemainingMs: delta['puckSpinRemainingMs'] as number }
}

function applyScoreDelta(state: GameState, delta: Record<string, unknown>) {
  if (delta['scoreA'] !== undefined) state.score = { ...state.score, playerA: delta['scoreA'] as number }
  if (delta['scoreB'] !== undefined) state.score = { ...state.score, playerB: delta['scoreB'] as number }
}

function applyFieldDelta(state: GameState, delta: Record<string, unknown>) {
  if (delta['paddle1Y'] !== undefined) state.paddle1Y = delta['paddle1Y'] as number
  if (delta['paddle2Y'] !== undefined) state.paddle2Y = delta['paddle2Y'] as number
  if (delta['paused'] !== undefined) state.paused = delta['paused'] as boolean
}

function applyCollectionDelta(state: GameState, delta: Record<string, unknown>) {
  if (Array.isArray(delta['lines'])) state.lines = delta['lines'] as GameState['lines']
  if (Array.isArray(delta['powerUps'])) state.powerUps = delta['powerUps'] as GameState['powerUps']
  if (Array.isArray(delta['activePowerUps'])) {
    state.activePowerUpEffects = (delta['activePowerUps'] as Record<string, unknown>[]).map(toActivePowerUpEffect)
  }
}

function toActivePowerUpEffect(effect: Record<string, unknown>): GameState['activePowerUpEffects'][number] {
  return {
    type: String(effect['type'] ?? ''),
    emoji: String(effect['emoji'] ?? ''),
    remainingMs: Number(effect['remainingMs'] ?? Number(effect['remainingSeconds'] ?? 0) * 1000),
  }
}

function applyDelta(delta: Record<string, unknown>) {
  gameStateRef.value = mergeDelta(delta)
}

function makeInitialState(): GameState {
  return {
    puck: { x: 400, y: 300, vx: 0, vy: 0, radius: 10, spin: 0, spinRemainingMs: 0 },
    score: { playerA: 0, playerB: 0 },
    canvasWidth: 800,
    canvasHeight: 600,
    paddleHeight: 100,
    paddle1Y: 250,
    paddle2Y: 250,
    paused: false,
    lines: [],
    powerUps: [],
    activePowerUpEffects: [],
  }
}

function initSocket() {
  if (initialized) return
  initialized = true

  loadClientConfig()
  connect()
}

function connect() {
  clearReconnectTimer()

  const url = socketUrl()
  socket = new WebSocket(url)
  socket.binaryType = 'arraybuffer'
  socket.onopen = () => onSocketOpen(url)
  socket.onmessage = onSocketMessage
  socket.onclose = onSocketClose
  socket.onerror = onSocketError
}

function socketUrl(): string {
  const protocol = window.location.protocol === 'https:' ? 'wss' : 'ws'
  const params = new URLSearchParams({ roomId: currentRoomId, side: currentSide })
  return `${protocol}://${window.location.host}/game?${params.toString()}`
}

function onSocketOpen(url: string) {
  captureBuffer.record('connection', { connected: true })
  connectedRef.value = true
  console.log('[WS] Connected to', url)
}

function onSocketMessage(event: MessageEvent) {
  if (event.data instanceof ArrayBuffer) {
    applyBinaryMessage(event.data)
    return
  }

  if (JSON_FALLBACK_ENABLED) applyJsonMessage(event.data as string)
}

function applyBinaryMessage(data: ArrayBuffer) {
  try {
    const bytes = new Uint8Array(data)
    if (bytes[0] === 0) return applyTunnelMessage(bytes)
    if (tunnelState.value) return

    const delta = protoGameStateDelta.decode(bytes)
    captureBuffer.record('received', delta)
    if (!enqueueDelta(delta)) applyDelta(delta)
  } catch (error) {
    console.error('[WS] Protobuf decode error', error)
    captureBuffer.record('decode-error', { format: 'protobuf' })
  }
}

function applyTunnelMessage(bytes: Uint8Array) {
  const state = applyTunnelFrame(bytes, tunnelState.value)
  if (!state) return
  tunnelState.value = state
  tunnelSwitch.settle()
  tunnelOperationError.value = ''
}

function applyJsonMessage(message: string) {
  try {
    routeJsonMessage(JSON.parse(message) as Record<string, unknown>)
  } catch (error) {
    console.error('[WS] JSON parse error', error)
  }
}

function routeJsonMessage(data: Record<string, unknown>) {
  switch (data.type) {
    case 'CAPTURE_ACCESS':
      captureToken = typeof data.token === 'string' ? data.token : null
      return
    case 'ERROR':
      return applyServerError(data.message)
    case 'COMBINATION_ACCEPTED':
      combinationResultRef.value = { ok: true, message: 'Combination accepted' }
      return
    case 'TURBO_STATE':
      if (!Array.isArray(data.states)) return applyJsonStateMessage(data)
      turboStateRef.value = toTurboHudState(data)
      return
    case 'CURSOR_MOVE':
      return applyCursorMove(data)
    case 'ONE_TIMER_FIRED':
      return applyOneTimerFired(data)
    case 'GIVE_AND_GO_COMPLETED':
    case 'SUPER_GOAL_SCORED':
    case 'HOCKEY_GOAL_SCORED':
      return applyComboMessage(data)
    default:
      return applyJsonStateMessage(data)
  }
}

function applyServerError(value: unknown) {
  if (tunnelSwitch.onError(value, tunnelState.value !== null)) return
  const message = String(value ?? 'Command rejected')
  if (tunnelState.value && message.startsWith('TUNNEL_')) {
    tunnelOperationError.value = message
    return
  }
  combinationResultRef.value = { ok: false, message }
  console.warn('[WS] Server error:', value)
}

function applyComboMessage(data: Record<string, unknown>) {
  const feedback = comboFeedback(data)
  if (feedback) comboMessageRef.value = { ...feedback, startedAtMs: performance.now() }
}

function applyCursorMove(data: Record<string, unknown>) {
  const playerId = String(data['playerId'] ?? '')
  const x = Number(data['x'])
  const y = Number(data['y'])
  if (!playerId || !Number.isFinite(x) || !Number.isFinite(y)) return

  remoteCursorsRef.value = [
    ...remoteCursorsRef.value.filter((cursor) => cursor.playerId !== playerId),
    { playerId, x, y, lastSeenMs: Date.now() },
  ]
}

function applyOneTimerFired(data: Record<string, unknown>) {
  const incomingSpeed = Number(data['incomingSpeed'])
  const multiplier = Number(data['multiplier'])
  if (!Number.isFinite(incomingSpeed) || !Number.isFinite(multiplier)) return

  oneTimerEffectRef.value = {
    side: data['side'] === 'A' ? 'A' : 'B',
    incomingSpeed,
    multiplier,
    startedAtMs: performance.now(),
  }
  playOneTimerSound(multiplier)
}

function playOneTimerSound(multiplier: number) {
  try {
    const audioContext = new AudioContext()
    const oscillator = audioContext.createOscillator()
    const gain = audioContext.createGain()
    oscillator.type = 'square'
    oscillator.frequency.setValueAtTime(180 + multiplier * 120, audioContext.currentTime)
    gain.gain.setValueAtTime(0.08, audioContext.currentTime)
    gain.gain.exponentialRampToValueAtTime(0.001, audioContext.currentTime + 0.12)
    oscillator.connect(gain)
    gain.connect(audioContext.destination)
    oscillator.start()
    oscillator.stop(audioContext.currentTime + 0.12)
    oscillator.addEventListener('ended', () => void audioContext.close())
  } catch {
    // Browser audio policies may reject effects before user interaction.
  }
}

function toTurboHudState(data: Record<string, unknown>): TurboHudState {
  return {
    states: (data['states'] as Record<string, unknown>[]).map(toTurboSideState),
  }
}

function toTurboSideState(data: Record<string, unknown>): TurboSideState {
  return {
    side: data['side'] === 'A' ? 'A' : 'B',
    charge: Number(data['charge'] ?? 0),
    status: String(data['status'] ?? 'charging') as TurboSideState['status'],
    activeMs: Number(data['activeMs'] ?? 0),
    cooldownMs: Number(data['cooldownMs'] ?? 0),
  }
}

function applyJsonStateMessage(data: Record<string, unknown>) {
  captureBuffer.record('received-json', data)
  if ('puck' in data && 'score' in data) {
    gameStateRef.value = { ...data } as unknown as GameState
    return
  }

  if ('puckX' in data || 'paddle1Y' in data) {
    gameStateRef.value = mergeLegacyJsonDelta(data)
  }
}

function mergeLegacyJsonDelta(data: Record<string, unknown>): GameState {
  const previous = gameStateRef.value ?? makeInitialState()
  return {
    ...previous,
    puck: {
      x: (data['puckX'] as number) ?? previous.puck.x,
      y: (data['puckY'] as number) ?? previous.puck.y,
      vx: (data['puckVX'] as number) ?? previous.puck.vx,
      vy: (data['puckVY'] as number) ?? previous.puck.vy,
      radius: previous.puck.radius,
      spin: (data['puckSpin'] as number) ?? previous.puck.spin,
      spinRemainingMs: (data['puckSpinRemainingMs'] as number) ?? previous.puck.spinRemainingMs,
    },
    score: {
      playerA: (data['scoreA'] as number) ?? previous.score.playerA,
      playerB: (data['scoreB'] as number) ?? previous.score.playerB,
    },
    paddle1Y: (data['paddle1Y'] as number) ?? previous.paddle1Y,
    paddle2Y: (data['paddle2Y'] as number) ?? previous.paddle2Y,
    paddleHeight: (data['paddleHeight'] as number) ?? previous.paddleHeight,
    canvasWidth: (data['canvasWidth'] as number) ?? previous.canvasWidth,
    canvasHeight: (data['canvasHeight'] as number) ?? previous.canvasHeight,
    paused: (data['paused'] as boolean) ?? previous.paused,
    lines: (data['lines'] as GameState['lines']) ?? previous.lines,
    powerUps: (data['powerUps'] as GameState['powerUps']) ?? previous.powerUps,
    activePowerUpEffects: (data['activePowerUps'] as GameState['activePowerUpEffects']) ?? previous.activePowerUpEffects,
  }
}

function onSocketClose() {
  captureToken = null
  captureBuffer.record('connection', { connected: false })
  connectedRef.value = false
  tunnelSwitch.disconnect()
  remoteCursorsRef.value = []
  comboMessageRef.value = null
  reconnectTimer = setTimeout(connect, RECONNECT_DELAY_MS)
}

function onSocketError(error: Event) {
  console.error('[WS] Error', error)
}

async function loadClientConfig(): Promise<void> {
  try {
    const response = await fetch('/api/v1/game/client-config', { headers: { Accept: 'application/json' } })
    if (!response.ok) return

    const config = await response.json() as { clientInterpolation?: boolean; captureEnabled?: boolean; tunnelMode?: boolean }
    tunnelEnabled.value = config.tunnelMode === true
    captureEnabledRef.value = config.captureEnabled === true
    captureBuffer.configure(captureEnabledRef.value)
    captureClientConfig.clientInterpolation = config.clientInterpolation === true
    configureGameLoop({
      clientInterpolation: config.clientInterpolation === true,
      gameState: gameStateRef,
      mergeDelta,
    })
  } catch (error) {
    console.warn('[WS] Client config unavailable', error)
  }
}

export function setSocketRoom(roomId: string) {
  const nextRoomId = roomId.trim() || DEFAULT_ROOM_ID
  if (currentRoomId === nextRoomId) return

  currentRoomId = nextRoomId
  captureToken = null
  captureBuffer.clear()
  initialized = false
  clearReconnectTimer()
  closeSocketWithoutReconnect()
  connectedRef.value = false
  gameStateRef.value = null
  tunnelState.value = null
  tunnelSwitch.settle()
  tunnelOperationError.value = ''
  initSocket()
}

function clearReconnectTimer() {
  if (!reconnectTimer) return
  clearTimeout(reconnectTimer)
  reconnectTimer = null
}

function closeSocketWithoutReconnect() {
  if (!socket) return
  socket.onopen = null
  socket.onclose = null
  socket.onmessage = null
  socket.close()
  socket = null
}

function throttle<T extends (...args: Parameters<T>) => void>(fn: T, delayMs: number): T {
  let lastCallAt = 0
  return ((...args: Parameters<T>) => {
    const now = Date.now()
    if (now - lastCallAt < delayMs) return
    lastCallAt = now
    fn(...args)
  }) as T
}

function send(type: string, data: Record<string, unknown> = {}) {
  if (tunnelState.value && !type.startsWith('TUNNEL_')) return false
  if (socket?.readyState !== WebSocket.OPEN) return false
  socket.send(JSON.stringify({ type, data }))
  if (type !== 'CURSOR_MOVE' && !type.startsWith('TUNNEL_')) captureBuffer.record('sent-input', { type, data })
  return true
}

export function useGameSocket() {
  initSocket()

  const movePaddle = (y: number) => send('MOVE_PADDLE', { y })
  const activateTurbo = () => send('ACTIVATE_TURBO')
  const togglePause = () => send('TOGGLE_PAUSE')
  const reset = () => send('RESET')
  const clearLines = () => {
    if (gameStateRef.value) {
      gameStateRef.value = { ...gameStateRef.value, lines: [], powerUps: [] }
    }
    send('CLEAR_LINES')
  }
  const eraseLine = (lineId: string) => {
    if (!lineId) return
    if (gameStateRef.value) {
      gameStateRef.value = {
        ...gameStateRef.value,
        lines: gameStateRef.value.lines.filter((line) => line.id !== lineId),
      }
    }
    send('ERASE_LINE', { lineId })
  }
  const timeshift = throttle((offsetSeconds: number) => {
    send('TIMESHIFT', { offset: offsetSeconds })
  }, TIMESHIFT_THROTTLE_MS)
  const resume = () => send('RESUME')
  const commitTimeshift = (offsetSeconds: number) => send('COMMIT_TIMESHIFT', { offset: offsetSeconds })
  const sendCursorMove = throttle((x: number, y: number) => {
    send('CURSOR_MOVE', { x, y })
  }, CURSOR_THROTTLE_MS)

  return {
    gameState: gameStateRef,
    connected: connectedRef,
    turboState: turboStateRef,
    remoteCursors: remoteCursorsRef,
    currentSide,
    captureContext: () => ({ roomId: currentRoomId, side: currentSide, token: captureToken }),
    movePaddle,
    activateTurbo,
    togglePause,
    reset,
    clearLines,
    eraseLine,
    timeshift,
    resume,
    commitTimeshift,
    sendCursorMove,
    send,
  }
}
