import assert from 'node:assert/strict'
import { createHash, randomUUID } from 'node:crypto'
import { setTimeout as sleep } from 'node:timers/promises'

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

  await verifySwitchRecovery()
  await verifyDisconnect()

  for (const viewport of [{ width: 1200, height: 900 }, { width: 390, height: 760 }]) {
    for (const started of ['pointer', 'paused', 'scored']) {
      const { page } = await verifyFirstSwitch(viewport, started)
      await page.close()
    }
    const { page, outgoing } = await verifyFirstSwitch(viewport, 'fresh')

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
  console.log('Tunnel switch verified in fresh, pointer-touched, paused and scored rooms on desktop and mobile')
} finally {
  await browser.close()
}

async function verifySwitchRecovery() {
  const page = await browser.newPage()
  const commands = []
  let connections = 0
  let sendError
  let releaseSnapshot
  let attempts = 0
  const snapshot = Promise.withResolvers()
  await page.routeWebSocket('**/game?*', route => {
    const server = route.connectToServer()
    connections++
    const buffered = []
    let released = false
    route.onMessage(message => {
      const command = JSON.parse(String(message))
      commands.push(command)
      if (command.type === 'TUNNEL_SWITCH' && ++attempts <= 4) {
        if (attempts < 4) sendError(['ROOM_NOT_IDLE', undefined, 'UNKNOWN_REFUSAL'][attempts - 1])
        return
      }
      server.send(message)
    })
    server.onMessage(message => {
      if (!released && Buffer.isBuffer(message) && message[0] === 0) {
        buffered.push(message)
        snapshot.resolve()
      } else {
        route.send(message)
      }
    })
    releaseSnapshot = () => {
      released = true
      for (const frame of buffered) route.send(frame)
    }
    sendError = message => route.send(JSON.stringify({ type: 'ERROR', message }))
  })

  await page.goto(`${base}/?roomId=browser-recovery-${runId}`)
  const modeButton = tunnelButton(page)
  await page.locator('.status.connected').waitFor()
  const board = page.locator('canvas')
  await board.hover({ position: { x: 200, y: 20 } })
  const roomUrl = page.url()
  await confirmSwitch(page, modeButton)
  await expectStatus(page, 'The 2D match has already started.')
  assert.equal(await page.locator('canvas[aria-label="Tunnel arena"]').count(), 0)
  const before = commands.filter(command => command.type === 'MOVE_PADDLE').length
  await board.hover({ position: { x: 180, y: 160 } })
  await waitForPaddleMove(() => commands, before)

  const recovery = page.getByRole('button', { name: 'Reset and switch' })
  await recovery.click()
  await switchDialog(page).getByRole('button', { name: 'Cancel' }).click()
  assert.equal(commands.filter(command => command.type === 'TUNNEL_SWITCH').length, 1)
  await confirmSwitch(page, recovery)
  await expectStatus(page, 'Could not switch to 3D Tunnel.')
  const retry = page.getByRole('button', { name: 'Retry', exact: true })
  await confirmSwitch(page, retry)
  await expectStatus(page, 'Could not switch to 3D Tunnel.')
  await confirmSwitch(page, retry)
  await expectStatus(page, 'Switching to 3D Tunnel...')
  await expectStatus(page, 'No response to the switch request.', 12000)
  assert.equal(commands.filter(command => command.type === 'TUNNEL_SWITCH').length, 4)
  await confirmSwitch(page, retry)
  await Promise.race([
    snapshot.promise,
    sleep(5000, undefined, { ref: false }).then(() => assert.fail('No tunnel snapshot received')),
  ])
  await expectStatus(page, 'Switching to 3D Tunnel...')
  assert.equal(await modeButton.getAttribute('aria-busy'), 'true')
  assert.equal(await modeButton.isDisabled(), true)
  await modeButton.dispatchEvent('click')
  assert.equal(await switchDialog(page).count(), 0)
  assert.equal(await page.locator('canvas[aria-label="Tunnel arena"]').count(), 0)
  const pendingMoves = commands.filter(command => command.type === 'MOVE_PADDLE').length
  await board.hover({ position: { x: 180, y: 200 } })
  await waitForPaddleMove(() => commands, pendingMoves)
  sendError('TUNNEL_INVALID_RESET')
  await expectStatus(page, 'The reset request was invalid.')
  releaseSnapshot()
  await page.locator('canvas[aria-label="Tunnel arena"]').waitFor()
  sendError('ROOM_NOT_IDLE')
  assert.equal(page.url(), roomUrl)
  assert.equal(connections, 1)
  assert.equal(await recovery.count(), 0)
  assert.equal(await retry.count(), 0)
  assertResetSwitches(commands, 5)
  await page.close()
  console.log('Refusals, missing/unknown errors, timeout, pending input, retry and late snapshot verified')
}

async function verifyFirstSwitch(viewport, started) {
  const touch = viewport.width < 500
  const page = await browser.newPage({ viewport, hasTouch: touch })
  const outgoing = []
  const connections = []
  page.on('websocket', socket => {
    connections.push(socket.url())
    socket.on('framesent', ({ payload }) => outgoing.push(payload))
  })
  await page.addInitScript(() => {
    window.confirm = () => { throw new Error('Native confirmation is unavailable') }
  })
  await page.goto(`${base}/?roomId=browser-${started}-${viewport.width}-${runId}`)
  await page.locator('.status.connected').waitFor()
  const button = tunnelButton(page)
  const dialog = switchDialog(page)
  const commands = () => outgoing.map(payload => JSON.parse(String(payload)))
  const roomUrl = page.url()

  if (started === 'fresh') {
    await button.focus()
    await page.keyboard.press('Enter')
    await dialog.waitFor()
    assert.equal(await page.evaluate(() => document.activeElement?.textContent.trim()), 'Cancel')
    await page.keyboard.press('Shift+Tab')
    assert.equal(await page.evaluate(() => document.activeElement?.textContent.trim()), 'Confirm')
    await page.keyboard.press('Tab')
    await page.keyboard.press('Space')
    await dialog.waitFor({ state: 'hidden' })
    assert.equal(await button.evaluate(el => el === document.activeElement), true)
    await button.click()
    await page.keyboard.press('Escape')
    await dialog.waitFor({ state: 'hidden' })
    assert.equal(await button.evaluate(el => el === document.activeElement), true)
    await button.click()
    await page.mouse.click(2, 2)
    await dialog.waitFor({ state: 'hidden' })
    assertResetSwitches(commands(), 0)
    assert.ok(!commands().some(command => command.type === 'TOGGLE_PAUSE'))
  } else if (started === 'paused') {
    await page.getByRole('button', { name: 'Pause', exact: true }).click()
    await page.getByRole('button', { name: 'Resume', exact: true }).waitFor()
  } else {
    await page.locator('canvas').hover({ position: { x: 120, y: 12 } })
    await waitForPaddleMove(commands, 0)
    if (started === 'scored') {
      await page.getByRole('button', { name: 'Resume', exact: true }).click()
      await page.locator('footer').getByText(/^(?:[1-9]\d* – \d+|\d+ – [1-9]\d*)$/).waitFor()
    }
  }

  await button.click()
  await dialog.getByText(/replaces the current 2D match/).waitFor()
  assertResetSwitches(commands(), 0)
  const confirm = dialog.getByRole('button', { name: 'Confirm', exact: true })
  const bounds = await dialog.boundingBox()
  assert.ok(bounds && bounds.x >= 0 && bounds.x + bounds.width <= viewport.width)
  if (touch) await confirm.tap()
  else {
    await confirm.focus()
    await page.keyboard.press('Enter')
  }
  await page.getByRole('button', { name: 'Serve', exact: true }).waitFor()
  await page.locator('.tunnel').getByText('0 : 0', { exact: true }).waitFor()
  assert.equal(page.url(), roomUrl)
  assert.equal(connections.length, 1)
  assertResetSwitches(commands(), 1)
  return { page, outgoing }
}

async function verifyDisconnect() {
  const page = await browser.newPage()
  const commands = []
  let connections = 0
  let dropConnection
  await page.routeWebSocket('**/game?*', route => {
    const server = route.connectToServer()
    connections++
    route.onMessage(message => {
      const command = JSON.parse(String(message))
      commands.push(command)
      if (command.type !== 'TUNNEL_SWITCH') return server.send(message)
      if (connections > 1) route.send(JSON.stringify({ type: 'ERROR', message: 'TUNNEL_DISABLED' }))
    })
    dropConnection = () => route.close()
  })
  await page.goto(`${base}/?roomId=browser-disconnect-${runId}`)
  await page.locator('.status.connected').waitFor()
  await confirmSwitch(page, tunnelButton(page))
  await expectStatus(page, 'Switching to 3D Tunnel...')
  dropConnection()
  await expectStatus(page, 'Connection lost before the switch completed.')
  assert.equal(await tunnelButton(page).getAttribute('aria-busy'), 'false')
  await page.locator('.status.connected').waitFor()
  assert.equal(connections, 2)
  assertResetSwitches(commands, 1)
  await confirmSwitch(page, page.getByRole('button', { name: 'Retry', exact: true }))
  await expectStatus(page, 'Tunnel mode is disabled.')
  assert.equal(await page.getByRole('button', { name: 'Retry', exact: true }).count(), 0)
  assert.equal(await tunnelButton(page).isDisabled(), true)
  assertResetSwitches(commands, 2)
  await page.close()
}

function tunnelButton(page) {
  return page.getByRole('button', { name: '3D Tunnel', exact: true })
}

function switchDialog(page) {
  return page.getByRole('dialog', { name: 'Switch to 3D Tunnel?' })
}

async function confirmSwitch(page, trigger) {
  await trigger.click()
  await switchDialog(page).getByRole('button', { name: 'Confirm', exact: true }).click()
}

function expectStatus(page, text, timeout = 5000) {
  return page.getByRole('status').filter({ hasText: text }).waitFor({ timeout })
}

function assertResetSwitches(commands, count) {
  assert.deepEqual(commands.filter(command => command.type === 'TUNNEL_SWITCH').map(command => command.data),
    Array(count).fill({ reset: true }))
  assert.ok(!commands.some(command => command.type === 'RESET'))
}

async function waitForPaddleMove(readCommands, previousCount) {
  for (let attempt = 0; attempt < 50; attempt++) {
    if (readCommands().filter(command => command.type === 'MOVE_PADDLE').length > previousCount) return
    await sleep(20)
  }
  assert.fail('2D paddle input was blocked')
}

async function pixelHash(canvas) {
  const data = await canvas.evaluate(surface => {
    const { data: pixels } = surface.getContext('2d').getImageData(0, 0, surface.width, surface.height)
    if (!pixels.some((value, i) => i % 4 === 3 && value > 0)) throw new Error('Canvas is blank')
    return surface.toDataURL()
  })
  return { data, hash: createHash('sha256').update(data).digest('hex') }
}
