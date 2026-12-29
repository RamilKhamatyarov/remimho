import { ref } from 'vue'

const SWITCH_ERRORS = new Set(['ROOM_NOT_IDLE', 'TUNNEL_DISABLED', 'TUNNEL_INVALID_RESET'])
const LABELS: Record<string, string> = {
  ROOM_NOT_IDLE: 'The 2D match has already started.',
  TUNNEL_DISABLED: 'Tunnel mode is disabled.',
  TUNNEL_INVALID_RESET: 'The reset request was invalid.',
  TUNNEL_NOT_ACTIVE: 'Tunnel mode is not active.',
  TUNNEL_INVALID_TARGET: 'The paddle target was invalid.',
  TUNNEL_REPLAY_UNAVAILABLE: 'This match has no available replay.',
  SWITCH_DISCONNECTED: 'Connection lost before the switch completed.',
  SWITCH_TIMEOUT: 'No response to the switch request.',
}

export function tunnelErrorLabel(reason: string): string {
  return Object.hasOwn(LABELS, reason) ? LABELS[reason] : 'Could not switch to 3D Tunnel.'
}

export function createTunnelSwitch(
  send: (type: string, data: Record<string, unknown>) => boolean,
  timeoutMs = 8000,
) {
  const confirming = ref(false)
  const pending = ref(false)
  const error = ref('')
  let timer: ReturnType<typeof setTimeout> | undefined

  function settle(reason = '') {
    clearTimeout(timer)
    timer = undefined
    confirming.value = false
    pending.value = false
    error.value = reason
  }

  function open(available: boolean) {
    if (available && !pending.value && error.value !== 'TUNNEL_DISABLED') confirming.value = true
  }

  function cancel() {
    confirming.value = false
  }

  function confirm() {
    if (!confirming.value || pending.value) return
    cancel()
    if (!send('TUNNEL_SWITCH', { reset: true })) return settle('SWITCH_DISCONNECTED')
    error.value = ''
    pending.value = true
    timer = setTimeout(() => settle('SWITCH_TIMEOUT'), timeoutMs)
  }

  function onError(value: unknown, inTunnel: boolean): boolean {
    const reason = typeof value === 'string' ? value : ''
    if (inTunnel) return SWITCH_ERRORS.has(reason)
    if (!pending.value && !SWITCH_ERRORS.has(reason)) return false
    settle(reason || 'SWITCH_FAILED')
    return true
  }

  function disconnect() {
    if (pending.value) settle('SWITCH_DISCONNECTED')
    else cancel()
  }

  return { confirming, pending, error, open, cancel, confirm, onError, disconnect, settle }
}
