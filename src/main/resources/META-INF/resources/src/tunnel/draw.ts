import type { TunnelViewState } from '../proto/tunnel_state'
import { projection, world } from './projection'

export type TunnelTarget = { x: bigint; y: bigint }

export function drawTunnel(
  ctx: CanvasRenderingContext2D,
  state: TunnelViewState,
  side: 'A' | 'B',
  target: TunnelTarget | null = null,
) {
  const { width: screenW, height: screenH } = ctx.canvas
  const { geometry: g, motion: m } = state
  const width = world(g.width), height = world(g.height), depth = world(g.depth)
  const view = projection(screenW, screenH, width, height)
  const at = (x: number, y: number, z: number) => view.project(x, y, z)!
  function rect(x: number, y: number, w: number, h: number, z: number, fill: string, stroke: string) {
    const p = at(x, y, z)
    if (fill) {
      ctx.fillStyle = fill
      ctx.fillRect(p.x, p.y, w * p.scale, h * p.scale)
    }
    ctx.strokeStyle = stroke
    ctx.strokeRect(p.x, p.y, w * p.scale, h * p.scale)
  }
  function paddle(x: bigint, y: bigint, z: number, color: string, fill: boolean) {
    const hw = world(g.paddleHalfWidth), hh = world(g.paddleHalfHeight)
    rect(world(x) - hw, world(y) - hh, hw * 2, hh * 2, z, fill ? color : '', color)
  }
  const a = '#4ecca3', b = '#ffae70'
  ctx.fillStyle = '#14181d'
  ctx.fillRect(0, 0, screenW, screenH)
  ctx.lineWidth = 2
  for (let i = 6; i >= 0; i--) {
    rect(0, 0, width, height, depth * i / 6, i === 6 ? '#222b32' : '', '#45555e')
  }
  for (const [x, y] of [[0, 0], [width, 0], [width, height], [0, height]]) {
    const far = at(x, y, depth), near = at(x, y, 0)
    ctx.beginPath()
    ctx.moveTo(far.x, far.y)
    ctx.lineTo(near.x, near.y)
    ctx.stroke()
  }
  paddle(m.paddleBX, m.paddleBY, depth, b, true)
  if (side === 'B' && target) paddle(target.x, target.y, depth, '#fff0d6', false)

  const x = world(m.puckX), y = world(m.puckY), z = world(m.puckZ)
  const puck = at(x, y, z)
  if (m.spinX !== 0n || m.spinY !== 0n) {
    ctx.beginPath()
    ctx.moveTo(puck.x, puck.y)
    for (let i = 1; i <= 8; i++) {
      const trail = at(
        x - world(m.vx) * i + world(m.spinX) * i * i * 0.1,
        y - world(m.vy) * i + world(m.spinY) * i * i * 0.1,
        Math.max(0, Math.min(depth, z - world(m.vz) * i)),
      )
      ctx.lineTo(trail.x, trail.y)
    }
    ctx.strokeStyle = '#f2b863'
    ctx.stroke()
  }
  ctx.beginPath()
  ctx.arc(puck.x, puck.y, (world(g.puckRadius) + 6) * puck.scale, 0, Math.PI * 2)
  ctx.fillStyle = '#f8fafc'
  ctx.fill()
  paddle(m.paddleAX, m.paddleAY, 0, a, true)
  if (side === 'A' && target) paddle(target.x, target.y, 0, '#d7fff1', false)
}
