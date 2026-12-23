import assert from 'node:assert/strict'
import { EventEmitter, on } from 'node:events'
import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import ts from 'typescript'

const { chromium } = await import(process.env.PLAYWRIGHT_MODULE ?? 'playwright')
const base = process.env.HOCKEY_TEST_URL ?? 'http://localhost:8080'
const fixtureDir = process.env.HOCKEY_FIXTURE_DIR ?? 'build/hockey-goal'
const presets = JSON.parse(readFileSync(new URL('../src/data/passing-combinations.json', import.meta.url), 'utf8'))
const powerPlay = presets.find(preset => preset.id === 'power-play')
const exports = {}
const schema = readFileSync(new URL('../src/proto/game_state.ts', import.meta.url), 'utf8')
new Function('exports', ts.transpileModule(schema, { compilerOptions: { module: ts.ModuleKind.CommonJS } }).outputText)(exports)
const { decode } = exports.GameStateDelta
const browser = await chromium.launch({ executablePath: process.env.CHROME_PATH })

try {
  for (const [lineCount, points, message] of [[5, 3, 'Hockey Goal +3'], [4, 2, 'Tic-Tac-Toe +2']]) {
    const { page, frames } = await openMatch('custom-return')
    const layout = { ...powerPlay, name: `Custom ${lineCount}`, lines: powerPlay.lines.slice(0, lineCount) }
    await page.getByRole('button', { name: 'Combinations', exact: true }).click()
    const dialog = page.getByRole('dialog')
    await dialog.locator('input[type=file]').setInputFiles({
      name: 'custom.json', mimeType: 'application/json', buffer: Buffer.from(JSON.stringify(layout)),
    })
    await dialog.getByRole('status').filter({ hasText: 'Combination imported' }).waitFor()
    await Promise.all([
      waitForFrame(frames, frame => frame.paused && frame.lines?.length === lineCount),
      dialog.getByRole('button', { name: 'Pause & Apply' }).click(),
    ])
    await dialog.waitFor({ state: 'hidden' })
    await resume(page)
    await expectGoal(page, `0 – ${points}`, message)
    if (lineCount === 4) {
      assert.equal(await page.evaluate(() => window.comboText.has('Hockey Goal +3')), false)
    }
    await page.close()
    console.log(`Custom ${lineCount}-line match displayed ${message} and score 0–${points}`)
  }

  const { page, frames } = await openMatch('bot-return')
  const placed = frame => frame.paused && frame.lines?.length === 5
    && frame.lines.every(line => line.ownerSide === 'A' && line.combinationId === 'power-play')
  await Promise.all([waitForFrame(frames, placed), resume(page)])
  await resume(page)
  await expectGoal(page, '3 – 0', 'Hockey Goal +3')

  await Promise.all([
    waitForFrame(frames, frame => frame.fullState && !frame.paused && !frame.lines?.length),
    page.getByRole('button', { name: 'Reset', exact: true }).click(),
  ])
  await Promise.all([
    waitForFrame(frames, placed),
    page.locator('canvas').hover({ position: { x: 200, y: 120 } }),
  ])
  await page.close()
  console.log('Bot placed and paused, scored a Hockey Goal after resume, and placed again after reset')
} finally {
  await browser.close()
}

async function openMatch(fixture) {
  const page = await browser.newPage()
  const response = await page.request.post(`${base}/api/v1/replay/import`, {
    headers: { 'Content-Type': 'application/octet-stream' },
    data: readFileSync(resolve(fixtureDir, `${fixture}.replay`)),
  })
  assert.equal(response.status(), 201, await response.text())
  const { roomId } = await response.json()
  const frames = new EventEmitter()
  page.on('websocket', socket => socket.on('framereceived', ({ payload }) => {
    if (Buffer.isBuffer(payload)) frames.emit('frame', decode(payload))
  }))
  await page.addInitScript(() => {
    window.comboText = new Set()
    const fillText = CanvasRenderingContext2D.prototype.fillText
    CanvasRenderingContext2D.prototype.fillText = function (text, ...place) {
      if (/^(Hockey Goal|Tic-Tac-Toe)/.test(text)) window.comboText.add(text)
      return fillText.call(this, text, ...place)
    }
  })
  await page.goto(`${base}/?roomId=${encodeURIComponent(roomId)}&side=B`)
  await page.locator('.status.connected').waitFor()
  await page.getByRole('button', { name: 'Resume', exact: true }).waitFor()
  return { page, frames }
}

async function waitForFrame(frames, predicate) {
  for await (const [frame] of on(frames, 'frame', { signal: AbortSignal.timeout(5000) })) {
    if (predicate(frame)) return frame
  }
}

function resume(page) {
  return page.getByRole('button', { name: 'Resume', exact: true }).click()
}

async function expectGoal(page, score, message) {
  await page.locator('footer').getByText(score, { exact: true }).waitFor({ timeout: 10000 })
  await page.waitForFunction(text => window.comboText.has(text), message, { timeout: 5000 })
}
