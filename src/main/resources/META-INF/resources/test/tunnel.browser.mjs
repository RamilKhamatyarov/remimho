import assert from 'node:assert/strict'
import { createHash, randomUUID } from 'node:crypto'

// Run against the default JVM build: remimho.tunnel.enabled is true unless the server overrides it.
const playwright = await import(process.env.PLAYWRIGHT_MODULE ?? 'playwright')
const browser = await playwright.chromium.launch({ executablePath: process.env.CHROME_PATH })
const base = process.env.TUNNEL_TEST_URL ?? 'http://localhost:8080'
const runId = randomUUID().slice(0, 8)

try {
  const flagOff = await browser.newPage()
  await flagOff.route('**/client-config', route => route.fulfill({ json: { tunnelMode: false } }))
  await flagOff.goto(`${base}/?roomId=browser-two-d-${runId}`)
  await flagOff.locator('.status.connected').waitFor()
  assert.equal(await flagOff.getByRole('button', { name: '3D Tunnel' }).count(), 0)
  const twoDCanvas = flagOff.locator('canvas')
  await flagOff.waitForFunction(() => document.querySelector('canvas').getContext('2d').getImageData(2, 2, 1, 1).data[3] > 0)
  const twoDHash = await pixelHash(twoDCanvas)
  await twoDCanvas.hover()
  await flagOff.waitForFunction(hash => document.querySelector('canvas').toDataURL() !== hash,
    twoDHash.data)
  await flagOff.close()

  for (const viewport of [{ width: 1200, height: 900 }, { width: 390, height: 760 }]) {
    const page = await browser.newPage({ viewport })
    const outgoing = []
    page.on('websocket', socket => socket.on('framesent', frame => outgoing.push(frame.payload)))
    await page.goto(base)
    await page.locator('.room-input').fill(`browser-tunnel-${viewport.width}-${runId}`)
    await page.getByRole('button', { name: 'Join' }).click()
    assert.match(page.url(), /[?&]roomId=browser-tunnel-/)
    const button = page.getByRole('button', { name: '3D Tunnel' })
    page.once('dialog', dialog => dialog.dismiss())
    await button.click()
    assert.ok(!outgoing.some(message => String(message).includes('TUNNEL_SWITCH')))
    page.once('dialog', dialog => dialog.accept())
    await button.click()

    const canvas = page.locator('canvas[aria-label="Tunnel arena"]')
    const serve = page.getByRole('button', { name: 'Serve' })
    await serve.waitFor()
    const first = await pixelHash(canvas)
    await page.reload()
    await serve.waitFor()
    assert.equal(first.hash, (await pixelHash(canvas)).hash)
    const bounds = await canvas.boundingBox()
    assert.ok(bounds && bounds.x >= 0 && bounds.x + bounds.width <= viewport.width + 1)

    await canvas.hover({ position: { x: bounds.width * 0.6, y: bounds.height * 0.6 } })
    assert.ok(outgoing.some(message => String(message).includes('TUNNEL_TARGET')))
    assert.ok(!outgoing.some(message => String(message).includes('"MOVE_PADDLE"')))
    await serve.click()
    await page.waitForFunction(() => [...document.querySelectorAll('button')].some(
      button => button.textContent.trim() === 'Serve' && button.disabled,
    ))
    const moving = await pixelHash(canvas)
    await page.waitForFunction(previous => document.querySelector('canvas').toDataURL() !== previous, moving.data)
    await page.getByRole('button', { name: 'Replay', exact: true }).click()
    const live = page.getByRole('button', { name: 'Go live' })
    await live.waitFor()
    const sentBefore = outgoing.filter(message => String(message).includes('TUNNEL_TARGET')).length
    await canvas.hover()
    assert.equal(outgoing.filter(message => String(message).includes('TUNNEL_TARGET')).length, sentBefore)
    await live.click()
    await serve.waitFor()
    if (process.env.TUNNEL_SCREENSHOTS) await page.screenshot({ path: `${process.env.TUNNEL_SCREENSHOTS}/tunnel-${viewport.width}.png` })
    await page.close()
  }
} finally {
  await browser.close()
}

async function pixelHash(canvas) {
  const data = await canvas.evaluate(surface => {
    const { data: pixels } = surface.getContext('2d').getImageData(0, 0, surface.width, surface.height)
    if (!pixels.some((value, i) => i % 4 === 3 && value > 0)) throw new Error('Canvas is blank')
    return surface.toDataURL()
  })
  return { data, hash: createHash('sha256').update(data).digest('hex') }
}
