export type TunnelMotion = {
  step: bigint
  puckX: bigint; puckY: bigint; puckZ: bigint
  paddleAX: bigint; paddleAY: bigint; paddleBX: bigint; paddleBY: bigint
  vx: bigint; vy: bigint; vz: bigint; spinX: bigint; spinY: bigint
  scoreA: number; scoreB: number; readyToServe: boolean
}

export type TunnelGeometry = {
  width: bigint; height: bigint; depth: bigint
  paddleHalfWidth: bigint; paddleHalfHeight: bigint; puckRadius: bigint
}

export type TunnelViewState = {
  motion: TunnelMotion
  geometry: TunnelGeometry
  replay: boolean
}

function fields(bytes: Uint8Array) {
  let offset = 0
  function varint() {
    let value = 0n
    for (let shift = 0n; shift < 64n && offset < bytes.length; shift += 7n) {
      const byte = bytes[offset++]
      if (shift === 63n && byte > 1) throw new Error('Tunnel varint overflow')
      value |= BigInt(byte & 127) << shift
      if (byte < 128) return value
    }
    throw new Error('Malformed tunnel varint')
  }
  const values = new Map<number, bigint | Uint8Array>()
  while (offset < bytes.length) {
    const tag = Number(varint())
    const field = tag >>> 3
    if (!field) throw new Error('Invalid tunnel field')
    switch (tag & 7) {
      case 0:
        values.set(field, varint())
        continue
      case 1:
        offset += 8
        break
      case 2: {
        const length = Number(varint())
        if (length > bytes.length - offset) throw new Error('Truncated tunnel field')
        values.set(field, bytes.subarray(offset, offset + length))
        offset += length
        break
      }
      case 5:
        offset += 4
        break
      default:
        throw new Error('Unsupported tunnel wire type')
    }
    if (offset > bytes.length) throw new Error('Truncated tunnel frame')
  }
  return values
}

function integers(values: ReturnType<typeof fields>) {
  return (key: number) => {
    const value = values.get(key) ?? 0n
    if (typeof value !== 'bigint') throw new Error('Expected tunnel integer')
    return value
  }
}

function motion(bytes: Uint8Array): TunnelMotion {
  const n = integers(fields(bytes))
  const signed = (key: number) => BigInt.asIntN(64, n(key))
  return {
    step: n(1), puckX: signed(2), puckY: signed(3), puckZ: signed(4),
    paddleAX: signed(5), paddleAY: signed(6), paddleBX: signed(7), paddleBY: signed(8),
    vx: signed(9), vy: signed(10), vz: signed(11), spinX: signed(12), spinY: signed(13),
    scoreA: Number(n(14)), scoreB: Number(n(15)), readyToServe: n(16) !== 0n,
  }
}

export function applyTunnelFrame(bytes: Uint8Array, current: TunnelViewState | null): TunnelViewState | null {
  if (bytes[0] !== 0) throw new Error('Not a tunnel frame')
  if (bytes[1] === 2) {
    const next = motion(bytes.subarray(2))
    return current && next.step > current.motion.step ? { ...current, motion: next } : current
  }
  if (bytes[1] !== 1 && bytes[1] !== 3) throw new Error('Unknown tunnel frame')
  const snapshot = fields(bytes.subarray(2))
  const frame = snapshot.get(1)
  if (!(frame instanceof Uint8Array)) throw new Error('Missing opening tunnel motion')
  const n = integers(snapshot)
  const geometry = {
    width: n(2), height: n(3), depth: n(4), paddleHalfWidth: n(5), paddleHalfHeight: n(6), puckRadius: n(7),
  }
  if (Object.values(geometry).some(value => value <= 0n)) throw new Error('Invalid tunnel geometry')
  return { motion: motion(frame), geometry, replay: bytes[1] === 3 }
}
