import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import test from 'node:test'
import ts from 'typescript'

function load(name) {
  const source = readFileSync(new URL(`../src/${name}.ts`, import.meta.url), 'utf8')
  const { outputText } = ts.transpileModule(source, {
    compilerOptions: { module: ts.ModuleKind.CommonJS, target: ts.ScriptTarget.ES2022 },
  })
  const exports = {}
  new Function('exports', outputText)(exports)
  return exports
}

test('Hockey Goal uses the configured award in existing combo feedback', () => {
  const { comboFeedback } = load('comboFeedback')
  assert.deepEqual(comboFeedback({ type: 'HOCKEY_GOAL_SCORED', side: 'B', chainLength: 5, points: 3 }),
    { side: 'B', text: 'Hockey Goal +3' })
  assert.deepEqual(comboFeedback({ type: 'HOCKEY_GOAL_SCORED', side: 'A', chainLength: 6, points: 4 }),
    { side: 'A', text: 'Hockey Goal +4' })
  assert.equal(comboFeedback({ type: 'HOCKEY_GOAL_SCORED', side: 'B', points: 0 }), null)
  assert.equal(comboFeedback({ type: 'SUPER_GOAL_SCORED', side: 'A' }).text, 'Tic-Tac-Toe +2')
})

test('Workshop named presets match the spec parameter points', () => {
  const { AI_PRESETS } = load('aiPresets')
  for (const [id, point] of Object.entries({
    easy: [320, 28, 0, 0.15], normal: [240, 14, 1, 0.30], hard: [90, 4, 2, 0.60],
    expert: [80, 4, 2, 0.72], master: [40, 1.5, 3, 0.88], impossible: [0, 0, 4, 1],
  })) {
    const { reactionDelayMs, aimError, predictionDepth, aggression } = AI_PRESETS.find(preset => preset.id === id)
    assert.deepEqual([reactionDelayMs, aimError, predictionDepth, aggression], point)
  }
})
