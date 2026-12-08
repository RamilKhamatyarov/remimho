const RAW_SCALE = 2 ** 32
export const world = (value: bigint) => Number(value) / RAW_SCALE
export const raw = (value: number) => BigInt(Math.round(value * RAW_SCALE))

export function projection(canvasWidth: number, canvasHeight: number, width: number, height: number) {
  const scale = 0.88 * Math.min(canvasWidth / width, canvasHeight / height)
  const cameraDistance = Math.max(width, height) * 0.55
  const cx = canvasWidth / 2
  const cy = canvasHeight / 2
  const project = (x: number, y: number, z: number) => {
    if (z < 0) return null
    const s = scale * cameraDistance / (cameraDistance + z)
    return { x: cx + (x - width / 2) * s, y: cy + (y - height / 2) * s, scale: s }
  }
  const target = (x: number, y: number) => ({
    x: raw(Math.max(0, Math.min(width, (x - cx) / scale + width / 2))),
    y: raw(Math.max(0, Math.min(height, (y - cy) / scale + height / 2))),
  })
  return { project, target }
}
