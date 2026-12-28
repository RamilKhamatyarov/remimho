import assert from 'node:assert/strict'
import { randomUUID } from 'node:crypto'
import { resolve } from 'node:path'
import { setTimeout as sleep } from 'node:timers/promises'

const playwright = await import(process.env.PLAYWRIGHT_MODULE ?? 'playwright')
const engine = process.env.ARENA_ENGINE ?? 'chromium'
const browser = await playwright[engine].launch({ executablePath: process.env.ARENA_BROWSER_PATH })
const base = process.env.ARENA_TEST_URL ?? 'http://localhost:8080'
const id = randomUUID().slice(0, 8)
const page = await browser.newPage({ viewport: { width: 1200, height: 900 }, hasTouch: true })
const sent = []
let last2dFrame
page.on('websocket', socket => {
  socket.on('framesent', ({ payload }) => sent.push(JSON.parse(String(payload))))
  socket.on('framereceived', ({ payload }) => { if (Buffer.isBuffer(payload) && payload[0] !== 0) last2dFrame = payload })
})
page.on('pageerror', error => console.error(error))
await page.addInitScript(() => {
  window.WebSocket = class extends window.WebSocket {
    constructor(...args) {
      super(...args)
      window.arenaTestSocket = this
    }
  }
})

const plus = page.getByRole('button', { name: 'Increase arena zoom' })
const minus = page.getByRole('button', { name: 'Decrease arena zoom' })
const reset = page.getByRole('button', { name: 'Reset arena zoom to 100%' })
const frame = page.locator('.arena-frame')
const canvas = frame.locator('canvas')
const port = page.locator('.arena-viewport')
const bar = page.getByRole('group', { name: 'Arena zoom' })

try {
  await page.goto(`${base}/?roomId=arena-${id}`)
  await page.locator('.status.connected').waitFor()
  await page.getByRole('button', { name: '3D Tunnel', exact: true }).waitFor()
  await page.locator('.app > footer').getByText('0 – 0', { exact: true }).waitFor()
  await percent(100)
  const baseline = await frame.boundingBox()
  assert.equal(baseline.width, 800)
  assert.equal(baseline.height, 600)
  near((await canvas.boundingBox()).width, baseline.width)
  const chrome = await boxes('header', '.timeshift-bar', '.app > footer', '.arena-toolbar')
  const beforeLayout = sent.length
  await exerciseLadder()
  await panTo(10000, 10000)
  near((await canvas.boundingBox()).width, 5 * baseline.width)
  const [canvasBounds, portBounds] = await boxes('.arena-frame canvas', '.arena-viewport')
  const visible = await port.evaluate(el => [el.clientWidth, el.clientHeight])
  near(canvasBounds.x + canvasBounds.width, portBounds.x + visible[0])
  near(canvasBounds.y + canvasBounds.height, portBounds.y + visible[1])
  assert.deepEqual(await boxes('header', '.timeshift-bar', '.app > footer', '.arena-toolbar'), chrome)
  await screenshot('500-desktop')
  await wheel(-100, 430, 300, true, 500)
  await reset.click()
  assert.deepEqual(await panTo(0, 0), [0, 0])
  assert.deepEqual(sent.slice(beforeLayout), [])
  assert.equal(page.url(), `${base}/?roomId=arena-${id}`)
  assert.deepEqual(await page.evaluate(() => [localStorage.length, sessionStorage.length, document.cookie]), [0, 0, ''])

  await point2d(300, 240)
  await drawAndErase(300, 240)
  await plus.focus()
  const beforeKeys = sent.length
  await plus.press('Space')
  await percent(110)
  await plus.press('Enter')
  await percent(120)
  assert.deepEqual(sent.slice(beforeKeys), [])
  await plus.click()
  await percent(133)
  await panTo(95, 55)
  await point2d(410, 320)
  await drawAndErase(410, 320)

  const bounds = await port.boundingBox()
  const anchor = { x: bounds.x + 390, y: bounds.y + 270 }
  const relative = await logicalAt(anchor)
  const scale = await page.evaluate(() => [devicePixelRatio, visualViewport.scale])
  await wheel(-100, anchor.x, anchor.y, true, 150)
  const after = await logicalAt(anchor)
  near(relative.x, after.x)
  near(relative.y, after.y)
  assert.deepEqual(await page.evaluate(() => [devicePixelRatio, visualViewport.scale]), scale)
  await wheel(-100, 1, 1, true, 150, false)
  await wheel(100, anchor.x, anchor.y, false, 150, false)

  await panWithMouse('middle')
  await panWithMouse('left')
  await blurControl()
  const beforePause = sent.length
  await page.keyboard.down('Space')
  await page.keyboard.down('Space')
  assert.equal(sent.length, beforePause)
  await page.keyboard.up('Space')
  await waitFor(() => sent.length > beforePause)
  assert.deepEqual(sent.slice(beforePause).map(cmd => cmd.type), ['TOGGLE_PAUSE'])
  await page.keyboard.press('Space')
  await page.getByRole('button', { name: 'Resume', exact: true }).waitFor()
  const paused = last2dFrame
  assert.ok(paused)
  let mark = sent.length
  await minus.click()
  await plus.click()
  assert.deepEqual(sent.slice(mark), [])
  await page.locator('.ts-slider').evaluate(el => {
    el.value = '0.25'
    el.dispatchEvent(new Event('input'))
  })
  await waitFor(() => sent.slice(mark).some(cmd => cmd.type === 'TIMESHIFT'))
  await page.getByRole('button', { name: 'Change Future', exact: true }).waitFor()
  mark = sent.length
  await minus.click()
  await plus.click()
  assert.deepEqual(sent.slice(mark), [])
  await page.getByRole('button', { name: 'Go Live', exact: true }).click()

  await panTo(140, 80)
  await page.getByRole('button', { name: 'Clear Lines' }).click()
  await percent(150)
  await assertCentred()
  await panTo(160, 90)
  await page.getByRole('button', { name: 'Reset', exact: true }).click()
  await percent(150)
  await assertCentred()
  const other = await browser.newPage()
  await other.goto(page.url())
  await other.getByRole('group', { name: 'Arena zoom' }).getByText('100%', { exact: true }).waitFor()
  await other.close()
  await panTo(1, 1)
  await page.getByRole('button', { name: '3D Tunnel', exact: true }).click()
  await page.getByRole('dialog').getByRole('button', { name: 'Confirm' }).click()
  await page.getByRole('button', { name: 'Serve', exact: true }).waitFor()
  await percent(150)
  await assertCentred()
  await reset.click()
  const aim = await targetAt(400, 300)
  await zoomTo(200)
  await panTo(65, 75)
  const zoomedAim = await targetAt(400, 300)
  for (const axis of ['x', 'y']) near(Number(aim[axis]) / 2 ** 32, Number(zoomedAim[axis]) / 2 ** 32, 3)
  mark = sent.length
  await canvas.dispatchEvent('pointermove', { bubbles: true, clientX: 1, clientY: 1, pointerType: 'mouse' })
  assert.deepEqual(sent.slice(mark), [])
  await panWithMouse('middle')
  await panWithMouse('left')

  const centreBefore = await logicalCentre()
  await page.setViewportSize({ width: 391, height: 780 })
  await percent(200)
  await waitFor(async () => (await frame.boundingBox()).width < 400)
  near((await canvas.boundingBox()).width, (await frame.boundingBox()).width * 2)
  const centreAfter = await logicalCentre()
  near(centreBefore.x, centreAfter.x)
  near(centreBefore.y, centreAfter.y)
  await screenshot('200-narrow')
  await touchNavigation()
  if (engine === 'chromium') await trustedPinch()
  await page.getByRole('button', { name: 'Replay', exact: true }).click()
  await page.getByRole('button', { name: 'Go live', exact: true }).waitFor()
  mark = sent.length
  await plus.click()
  assert.deepEqual(sent.slice(mark), [])
  await page.getByRole('button', { name: 'Go live', exact: true }).click()
  await page.getByRole('button', { name: 'Serve', exact: true }).waitFor()
  await page.evaluate(() => window.arenaTestSocket.close())
  await page.getByRole('status').filter({ hasText: 'Waiting for tunnel' }).waitFor()
  await reset.click()
  await percent(100)
  await page.locator('.status.connected').waitFor()

  await zoomTo(150)
  await panTo(10, 10)
  await page.locator('.room-input').fill(`arena-next-${id}`)
  await page.getByRole('button', { name: 'Join', exact: true }).click()
  await page.locator('.status.connected').waitFor()
  await percent(150)
  await assertCentred()
  await page.reload()
  await percent(100)
  assert.deepEqual(await panTo(0, 0), [0, 0])
  console.log(`${engine}: arena zoom, coordinate input, pan/pinch, lifecycle and keyboard checks passed`)
} finally {
  await browser.close()
}

async function exerciseLadder() {
  for (const value of [90, 80, 67, 50, 30]) {
    await minus.click()
    await percent(value)
  }
  assert.equal(await minus.isDisabled(), true)
  await assertCentred()
  assert.deepEqual(await panTo(100, 100), [0, 0])
  await wheel(100, 420, 290, true, 30)
  for (const value of [50, 67, 80, 90, 100, 110, 120, 133, 150, 170, 200, 240, 300, 400, 500]) {
    await plus.click()
    await percent(value)
  }
  assert.equal(await plus.isDisabled(), true)
}

function near(actual, expected, tolerance = 2) { assert.ok(Math.abs(actual - expected) <= tolerance, `${actual} != ${expected}`) }
async function percent(value) { await bar.getByText(`${value}%`, { exact: true }).waitFor() }
async function boxes(...selectors) { return Promise.all(selectors.map(selector => page.locator(selector).boundingBox())) }
async function panTo(x, y) {
  return port.evaluate((el, [x, y]) => {
    el.scrollTo(x, y)
    return [el.scrollLeft, el.scrollTop]
  }, [x, y])
}
async function assertCentred() {
  const [a, b] = await boxes('.arena-viewport', '.arena-frame canvas')
  const [width, height] = await port.evaluate(el => [el.clientWidth, el.clientHeight])
  near(a.x + width / 2, b.x + b.width / 2)
  near(a.y + height / 2, b.y + b.height / 2)
}

async function wheel(deltaY, clientX, clientY, ctrlKey, value, handled = true) {
  const prevented = await page.evaluate(options => {
    const event = new WheelEvent('wheel', { ...options, cancelable: true, bubbles: true })
    document.elementFromPoint(options.clientX, options.clientY).dispatchEvent(event)
    return event.defaultPrevented
  }, { deltaY, clientX, clientY, ctrlKey })
  assert.equal(prevented, handled)
  await percent(value)
}

async function zoomTo(value) {
  for (const step of [110, 120, 133, 150, 170, 200]) {
    await plus.click()
    await percent(step)
    if (step === value) return
  }
}

async function logicalAt(point) {
  const b = await canvas.boundingBox()
  return { x: (point.x - b.x) * 800 / b.width, y: (point.y - b.y) * 600 / b.height }
}

async function logicalCentre() {
  const b = await port.boundingBox()
  const [width, height] = await port.evaluate(el => [el.clientWidth, el.clientHeight])
  return logicalAt({ x: b.x + width / 2, y: b.y + height / 2 })
}

async function screenshot(name) {
  if (process.env.ARENA_SCREENSHOTS) {
    await page.screenshot({ path: resolve(process.env.ARENA_SCREENSHOTS, `zoom-${engine}-${name}.png`) })
  }
}

async function screenAt(x, y) {
  const b = await canvas.boundingBox()
  return { x: b.x + x * b.width / 800, y: b.y + y * b.height / 600 }
}

async function point2d(x, y) {
  const before = sent.length
  const p = await screenAt(x, y)
  await page.mouse.move(p.x, p.y)
  await waitFor(() => sent.slice(before).some(cmd => cmd.type === 'CURSOR_MOVE'))
  const commands = sent.slice(before)
  near(commands.find(cmd => cmd.type === 'MOVE_PADDLE').data.y, y)
  const cursor = commands.find(cmd => cmd.type === 'CURSOR_MOVE').data
  near(cursor.x, x)
  near(cursor.y, y)
}

async function drawAndErase(x, y) {
  const p = await screenAt(x, y)
  const end = await screenAt(x + 25, y + 15)
  const before = sent.length
  await page.mouse.click(p.x, p.y, { button: 'right' })
  await page.mouse.down()
  await page.mouse.move(end.x, end.y)
  await page.mouse.up()
  await waitFor(() => sent.slice(before).some(cmd => cmd.type === 'FINISH_LINE'))
  const line = sent.slice(before)
  near(line.find(cmd => cmd.type === 'START_LINE').data.x, x)
  near(line.find(cmd => cmd.type === 'UPDATE_LINE').data.y, y + 15)
  const erase = await screenAt(x + 3, y)
  await waitFor(async () => {
    await page.mouse.click(erase.x, erase.y, { button: 'right' })
    return sent.slice(before).some(cmd => cmd.type === 'ERASE_LINE')
  })
}

async function targetAt(x, y) {
  const before = sent.length
  const p = await screenAt(x, y)
  await page.mouse.move(p.x, p.y)
  return (await waitFor(() => sent.slice(before).find(cmd => cmd.type === 'TUNNEL_TARGET'))).data
}

async function blurControl() { await page.evaluate(() => document.activeElement?.blur()) }

async function panWithMouse(button) {
  await blurControl()
  await panTo(100, 100)
  const b = await port.boundingBox()
  const hoverStart = sent.length
  await sleep(40)
  await page.mouse.move(b.x + 220, b.y + 150)
  await waitFor(() => sent.slice(hoverStart).some(cmd => ['CURSOR_MOVE', 'TUNNEL_TARGET'].includes(cmd.type)))
  const before = sent.length
  if (button === 'left') await page.keyboard.down('Space')
  await page.mouse.down({ button })
  if (button === 'left') await page.keyboard.up('Space')
  await page.mouse.move(b.x + 160, b.y + 110)
  await page.mouse.up({ button })
  const scroll = await port.evaluate(el => [el.scrollLeft, el.scrollTop])
  near(scroll[0], 160)
  near(scroll[1], 140)
  assert.deepEqual(sent.slice(before), [])
}

async function touchNavigation() {
  const { x, y } = await port.boundingBox()
  const send = async (type, pointerId, offsetX, offsetY) => canvas.dispatchEvent(type, {
    bubbles: true, cancelable: true, pointerId, pointerType: 'touch', clientX: x + offsetX, clientY: y + offsetY,
    button: 0, buttons: type === 'pointerup' ? 0 : 1,
  })
  const before = sent.length
  await panTo(40, 40)
  await send('pointerdown', 1, 150, 140)
  await send('pointermove', 1, 120, 110)
  const pan = await port.evaluate(el => [el.scrollLeft, el.scrollTop])
  near(pan[0], 70)
  near(pan[1], 70)
  await send('pointerdown', 2, 220, 110)
  await send('pointermove', 2, 270, 110)
  await percent(300)
  await send('pointermove', 2, 125, 110)
  await percent(30)
  await send('pointerup', 2, 125, 110)
  await send('pointerup', 1, 120, 110)
  assert.deepEqual(sent.slice(before), [])
  await reset.click()
  await send('pointerdown', 3, 150, 140)
  await send('pointermove', 3, 160, 150)
  await waitFor(() => sent.slice(before).some(cmd => cmd.type === 'TUNNEL_TARGET'))
  await send('pointerup', 3, 160, 150)
}

async function trustedPinch() {
  const { x, y } = await port.boundingBox()
  const cdp = await page.context().newCDPSession(page)
  const at = (a, b) => [a, b].map((px, id) => ({ id, x: x + px, y: y + 200 }))
  const before = sent.length
  const scale = await page.evaluate(() => visualViewport.scale)
  await cdp.send('Input.dispatchTouchEvent', { type: 'touchStart', touchPoints: at(120, 230) })
  await cdp.send('Input.dispatchTouchEvent', { type: 'touchMove', touchPoints: at(10, 340) })
  await percent(300)
  await cdp.send('Input.dispatchTouchEvent', { type: 'touchMove', touchPoints: at(170, 180) })
  await percent(30)
  await cdp.send('Input.dispatchTouchEvent', { type: 'touchEnd', touchPoints: [] })
  await cdp.detach()
  assert.equal(await page.evaluate(() => visualViewport.scale), scale)
  assert.deepEqual(sent.slice(before), [])
  await reset.click()
}

async function waitFor(check) {
  for (let attempt = 0; attempt < 150; attempt++) {
    const found = await check()
    if (found) return found
    await sleep(20)
  }
  assert.fail('Timed out waiting for arena input or layout')
}
