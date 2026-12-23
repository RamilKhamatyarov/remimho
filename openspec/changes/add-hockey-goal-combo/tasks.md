# Tasks

## 1. Hockey Goal evaluation

- [x] 1.1 Add a pure `ComboMechanics` evaluation for the Hockey Goal over the existing `TouchLedger`: trailing scorer suffix within `hockey-goal-window-ns`, same breakers and neutral handling as Tic-Tac-Toe, consecutive duplicates collapsed; verify each rule with a table-driven unit test over hand-built ledgers
- [x] 1.2 Count distinct `DRAWN_LINE` identifiers owned by the scoring side in that suffix and require at least `hockey-goal-threshold`; verify five distinct lines qualify, four do not, and six report a chain length of six
- [x] 1.3 Require at least one owned `PADDLE` touch in the same suffix; verify a five-line chain without the scorer's paddle is rejected
- [x] 1.4 Verify a repeated touch of the same line counts once, an owned teleport line counts, walls, opponent touches and ownerless or foreign lines break the chain, neutral power-up and bumper contacts neither break nor count, and either side can qualify
- [x] 1.5 Verify the tier is disabled when the combo settings carry no hockey-goal block and when `remimho.combos.enabled` is false

## 2. Settings and serialization

- [x] 2.1 Add the optional hockey-goal block (`threshold`, `windowNs`, `points`) to `Combo` with validation (`threshold` in `2..7`, `windowNs >= 0`, `points >= 1`); verify an out-of-range deployment value is refused when a room captures settings
- [x] 2.2 Add `remimho.combos.hockey-goal-threshold=5`, `remimho.combos.hockey-goal-window-ns=10000000000` and `remimho.combos.hockey-goal-points=3` to `ComboSettings.snapshot()`; verify a new room captures all three once
- [x] 2.3 Add an `optional` nested `HockeyGoal` message to `combo.proto` and map presence in `ComboMapper`; verify a snapshot without the block decodes with the tier disabled and a snapshot without the `Combo` message keeps `Combo.DISABLED`
- [x] 2.4 Extend `MviGameStateEncoder` to write the hockey fields only when the block is present; verify version-1 and version-2 replay fixture hashes and current version-3 traces replay unchanged, and regenerate `determinism/vectors/mvi-states.txt` with `determinismUpdateReferences`
- [x] 2.5 Add the new settings to the capture dossier's combo payload; verify an exported dossier reports them

## 3. Scoring and events

- [x] 3.1 Evaluate the Hockey Goal in `TickReducer.resolveScore` before Tic-Tac-Toe; verify a qualifying goal pays `hockey-goal-points`, records only `HockeyGoalScored`, and a non-qualifying five-line chain still pays the Tic-Tac-Toe or ordinary amount
- [x] 3.2 Add `MviDomainEvent.HockeyGoalScored(side, chainLength, points)` and `EphemeralEvent.HockeyGoalScored`; verify the evaluation runs before the ledger is cleared and no activation flag, highlight marker or intent is added to state or the replay log
- [x] 3.3 Cover the exhaustive `when` sites over domain events (turbo strategy, headless replay highlights, capture recorder) so the new event is handled everywhere; verify the build has no non-exhaustive branch
- [x] 3.4 Send `HOCKEY_GOAL_SCORED` with `side`, `chainLength` and `points` from `GameWebSocket` through the existing combo sender; verify the client shows it in the existing combo message row and the HUD layout is unchanged

## 4. Shared five-line preset

- [x] 4.1 Add the sixth preset (`power-play`, five lines) to `passing-combinations.json`; verify the browser imports it into `DEFAULT_COMBINATIONS` and the combinations test now expects six presets with unique ids and a five-line shared layout
- [ ] 4.2 Add a server-side preset catalog that reads the same JSON resource and resolves it into owned, mirrored `MviLine`s with a stable `combinationId`; verify side A gets unmirrored lines owned by A, side B gets mirrored lines owned by B, and native-image resource inclusion keeps the JSON readable
- [x] 4.3 Verify a chain over all five shared-preset lines plus the owner's paddle within the window scores a Hockey Goal with default settings, in JVM tests for both sides

## 5. Bot combination schedule

- [x] 5.1 Extend `BotController` to propose `GameAction.ApplyCombination` for its side under the schedule: immediately at match start and after `Reset`, then at most once per 15 logical seconds while its side has no active preset, only while the bot controls its side, the match is not paused and the room's combos are enabled; verify the truth table with unit tests
- [x] 5.2 Route the bot's `ApplyCombination` through the same reliable intent path as `MovePaddle`, recorded in the replay log and reusing the existing atomic pause; verify replay of a recorded bot combination does not rerun the controller and produces the same final state hash
- [x] 5.3 Verify a human can resume after the bot's pause and the bot resumes moving, and that erasing the bot's lines leads to a re-application no earlier than 15 logical seconds later

## 6. Bot default difficulty

- [x] 6.1 Change `AiOpponentConfig` and `AiOpponentConfigRequest` defaults to the Normal point `240/14.0/1/0.30`; verify a new room without an explicit configuration runs at that point and the spec scenario values match
- [x] 6.2 Synchronize the Workshop `AI_PRESETS` Easy, Normal and Hard entries to `320/28/0/0.15`, `240/14/1/0.30` and `90/4/2/0.60`, leaving Expert, Master and Impossible unchanged; verify the dialog previews and submits those values
- [x] 6.3 Verify historical replays keep their serialized bot configuration and the legacy-snapshot fallback constants are unchanged, and regenerate the reference vectors that embed the default `AiOpponentConfig`

## 7. Verification

- [x] 7.1 Add reducer tests pinning the points, the single event and its payload for both sides; verify a three-line and a four-line chain still behave as before
- [x] 7.2 Add replay tests: a recorded match containing a Hockey Goal and a bot combination re-derives the events headlessly with no intent-log surprise and the same final state, and a historical snapshot without the hockey-goal block replays with its recorded hashes
- [x] 7.3 Run `build`, `ktlintCheck` and `spotlessCheck`; verify all pass
- [x] 7.4 Run frontend `npm test`; verify the combo message test covers `HOCKEY_GOAL_SCORED`, the combinations test covers the shared preset and the Workshop presets match the spec values
- [x] 7.5 Run `openspec validate add-hockey-goal-combo --strict`; verify it passes
- [x] 7.6 Update the `CONTEXT.md` glossary with the Hockey Goal definition and the shared passing preset
- [x] 7.7 Play-test with a custom five-line layout: score a goal after the chain, verify the HUD message and three points, then repeat without the fifth line and verify no Hockey Goal is paid ([browser play-test](verification.md))
- [x] 7.8 Play-test against the bot: verify its preset appears at match start, the match pauses, a human resumes, the bot places it again after a reset or after the lines are erased, and the bot can finish a Hockey Goal with the five-line layout ([browser play-test](verification.md))
