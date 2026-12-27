# Design

## Context

`GameRoom` applies reliable intents through `MviReducer`/`TickReducer`. Every puck contact is appended
to an immutable `TouchLedger` of at most eight entries (`TouchSource`, optional owner `PaddleSide`,
stable object identifier, logical `elapsedNs`, effective speed). `ComboMechanics` holds pure
evaluations over that ledger: Give-and-Go and the Tic-Tac-Toe chain behind `SuperGoalScored`. Scoring
happens in `TickReducer.resolveScore`: the scoring side's chain is evaluated, a two-point award
records `SuperGoalScored`, the ledger is cleared, and the puck is reset for serve.

`Combo` is immutable state, captured once per room by `ComboSettings` from `remimho.combos.*`,
serialized through `combo.proto` in replay headers, full snapshots and history deltas, and included in
the state hash by `MviGameStateEncoder`. Domain events flow from the reducer through
`RoomRegistry.emitComboFeedback` to `EphemeralEvent`, then through `GameWebSocket.sendComboFeedback`
as JSON (`SUPER_GOAL_SCORED`, `GIVE_AND_GO_COMPLETED`) and into the client's existing combo message
row. Headless replay re-derives the same events while reducing recorded actions.

The bot is `BotController`, owned by the room. It emits only `GameAction.MovePaddle` for side A from
`GameRoom.moveBotAfterTick`, is reset on `ApplyAiConfig`, `RestoreSnapshot` and `Reset`, and stops
when a human controls paddle A. Its difficulty is `AiOpponentConfig`; the default in the model and in
`AiOpponentConfigRequest` is still `180/10.0/1/0.35`, while the Workshop dialog's `AI_PRESETS` in
`WorkshopModal.vue` carry different numbers (`420/32/0/0.15`, `240/16/1/0.35`, `140/8/1/0.55`, and
further levels). The bot configuration is serialized in replay snapshots and included in the state
hash.

Passing combinations are browser-owned today: `DEFAULT_COMBINATIONS` in `combinations.ts` builds five
presets from route points. The server learns geometry only when the browser sends an
`APPLY_COMBINATION` message, which runs `CombinationRequest.toAction` and dispatches an ordinary
`GameAction.ApplyCombination`; that reducer sets `paused = true`, replaces only the applying side's
preset lines, and keeps freehand and opponent lines. `src/main/resources/META-INF/resources/src/data/passing-combinations.json`
already holds the same five presets as normalized lines and matches the generated geometry, but no
code reads it.

## Goals / Non-Goals

Goals:

- One more scoring tier that rewards completing a five-deflector passing play and finishing it.
- The tier is evaluated from the existing ledger with the existing suffix rules; no new state field,
  no new intent, no activation flag.
- Historical recordings and pinned determinism hashes stay byte-identical.
- Client feedback uses the existing combo message path with no new HUD surface.
- The bot can prepare and use the same five-line passing combination a player can, through recorded
  intents only.
- The default bot is a bit softer, and the dialog's named presets match the specification again.

Non-goals:

- A new player or team model, five separate pads, or a new game mode.
- Tunnel mode; it has no touch ledger and no drawn lines.
- A new difficulty parameter, a change to match-time scaling, or bot-drawn freehand lines.
- Widening the eight-entry ledger.
- A replay version change; the physics for versions 1-3 is untouched.

## Decisions

### D1. The five players are owned deflector lines, the paddle is the finisher

A qualifying chain is the scorer's trailing suffix of the ledger where every entry is fresh within
`hockey-goal-window-ns` and is either owned by the scorer or neutral. Within that suffix consecutive
duplicate contacts collapse as in Tic-Tac-Toe. The chain qualifies when it contains at least one owned
`PADDLE` touch and at least `hockey-goal-threshold` distinct `DRAWN_LINE` identifiers owned by the
scorer. Teleport lines are `DRAWN_LINE` contacts and count like any other owned line. Neutral
power-ups and bumpers neither break nor count; walls, opponent paddle contacts and ownerless or
foreign lines break the chain. The evaluation is symmetric for both sides.

Out of scope: counting the paddle as one of the five (rejected: the paddle is the finisher, and the
five "players" are the prepared deflectors), and requiring exactly five (at least five, with a fixed
award).

### D2. The ledger's eight entries bound the tier

Five distinct owned lines plus a paddle touch is six counted contacts. Two slots remain for neutral
contacts inside the window. With three or more neutral contacts in the middle of a five-line chain the
oldest line is evicted from the eight-entry ledger and the tier is not paid. This change accepts that
bound instead of widening the ledger: `MAX_ENTRIES` is part of the touch-ledger contract, of every
serialized snapshot and of the state-hash vectors, and changing it would be a separate change with its
own migration.

### D3. Precedence is decided in `resolveScore`, before the ledger is cleared

`resolveScore` evaluates the Hockey Goal first. If it qualifies, the goal pays
`hockey-goal-points` and records `HockeyGoalScored(side, chainLength, points)`; otherwise it runs the
Tic-Tac-Toe evaluation and pays two points or one. The two awards are never added, and at most one
combo event is recorded per goal. `chainLength` in the event is the number of distinct qualifying
owned line identifiers.

### D4. Presence, not defaults, protects historical playback

`Combo` gains an optional hockey-goal block (`threshold`, `windowNs`, `points`). `combo.proto` gains a
nested `HockeyGoal` message carried in an `optional` proto3 field. A new room always captures the
block from `remimho.combos.hockey-goal-*` with defaults 5, 10_000_000_000 ns and 3. Decoding maps an
absent block to no hockey-goal block, which disables the tier for that snapshot; a missing `Combo`
message keeps the existing `Combo.DISABLED` behaviour.

The state encoder writes the hockey fields only when the block is present. A snapshot that never had
the block therefore encodes to exactly the same bytes and the same hash as before, so version-1 and
version-2 traces and their pinned hashes remain valid and the replay version stays 3. New snapshots
both carry the block and hash it. The synthetic states in `determinism/vectors/mvi-states.txt` use
current defaults, so their reference hashes are regenerated with `determinismUpdateReferences`.

Validation: threshold in `2..7` (a chain also needs the paddle entry inside the same eight-entry
ledger), window non-negative, points at least 1. Out-of-range deployment values fail when a room
captures its combo settings.

### D5. Feedback reuses the existing combo path

The reducer records `MviDomainEvent.HockeyGoalScored(side, chainLength, points)`. `RoomRegistry` maps
it to `EphemeralEvent.HockeyGoalScored`, and `GameWebSocket` sends the JSON message
`HOCKEY_GOAL_SCORED` with `side`, `chainLength` and `points` through the same sender as
`SUPER_GOAL_SCORED`. The client handles it in the existing combo message row. No new HUD component,
layout or sound is introduced; the wording is presentation and is not normative. Exhaustive `when`
sites over domain events (turbo strategy, headless replay highlights, capture recorder) gain the new
case.

### D6. Determinism contract is inherited unchanged

The evaluation is a pure function of immutable ledger state, combo settings and logical time. The
event is derived, not stored, and the replay intent log and state-history payloads stay untouched
apart from the combo settings they already carry.

### D7. The shared preset has one definition and reads the existing data file

The new preset is appended to `src/main/resources/META-INF/resources/src/data/passing-combinations.json`
as a sixth entry with an id, a name and five lines in normalized 0..1 coordinates. That file already
mirrors the five generated presets and is unused; it becomes the canonical definition for the shared
preset. The browser imports it and appends the preset to `DEFAULT_COMBINATIONS`; the server's bot
catalog reads the same resource from the classpath (it is covered by the existing native-image
`META-INF/resources/**` include) and resolves it into `MviLine`s with the same normalization,
side mirroring, ownership and `combinationId` rules as `CombinationRequest.toAction`.

Alternatives rejected: copying the geometry into Kotlin constants separately (two places drift, and
the Hockey Goal depends on exact five-line geometry); having the browser send the bot's layout
(couples bot behaviour to an open dialog).

### D8. The bot acts on the same intent path and records its combination

The bot's combination is an ordinary reliable `GameAction.ApplyCombination` for its own side, emitted
from the room tick where the bot already decides paddle moves and recorded in the replay log like a
`MovePaddle`. Replay consumes the recorded intent and never reruns `BotController`, so the schedule
lives only in the controller and nothing new enters the state hash.

Scheduling rules: the bot places the shared preset immediately at match start and after `Reset`; after
that it waits until 15 logical seconds have passed since its previous application and only acts while
its side has no lines of an active preset. It acts only while the bot controls its side (a human on
paddle A stops it, as with moves), only while the match is running, and only when the room's `Combo`
has combos enabled. The application reuses the existing atomic pause: the match pauses, the human
resumes it, and the bot stays quiet while paused. Erasing the bot's lines makes it re-apply once the
cooldown is satisfied.

The 15-second cooldown and the immediate first placement come from the change request. The cost is a
pause at the start of every match and after every reset; the alternative, a silent non-pausing bot
placement, was rejected to keep one rule for human and bot application.

### D9. The Normal point and the default config move together

The Normal point becomes `reactionDelayMs` 240, `aimError` 14.0, `predictionDepth` 1, `aggression`
0.30. Both `AiOpponentConfig` defaults and `AiOpponentConfigRequest` defaults equal that point, so a
new room without an explicit configuration runs at Normal, and the bot-opponent spec scenario matches.
The Workshop dialog's Easy, Normal and Hard presets are synchronized to the same spec values
(`320/28/0/0.15`, `240/14/1/0.30`, `90/4/2/0.60`); Expert, Master and Impossible are left as they are.

The dialog had drifted from the spec before this change: Easy and Hard become harder than their old
dialog values, while only the default Normal is softer than the old server default. The match-time
scaling stays untouched. Historical recordings keep the bot configuration serialized in their
snapshots, the legacy-snapshot fallback conversion keeps its old constants, and the default change
only affects new rooms, new requests and the generated reference vectors that construct default
states.

## Risks / Trade-offs

- **Ledger eviction near the limit.** Three or more neutral contacts inside a five-line chain break an
  otherwise valid play. Documented in D2 and covered by a test.
- **Score volatility.** A tier worth three points changes match outcomes for rooms that previously
  earned two. Combo settings are per room and replayed; a deployment can lower the award or raise the
  threshold through `remimho.combos`.
- **Historical hashes.** Protected by encoding the block only when present. The change still alters
  the hashes of states that do include it, which is why the reference vectors must be regenerated and
  the replay-version tests must stay green.
- **A pause at match start and after a reset.** The bot's first placement pauses the match until a
  human resumes, by the chosen rule. Players who find it noisy can disable combos; the alternative
  silent placement is out of scope.
- **One fixed bot preset.** The bot always places the same layout, so a regular opponent learns it.
  More bot layouts and selection among them are out of scope.
- **Preset drift.** The dialog and the bot share one JSON definition, and both sides' tests pin the
  five-line geometry, so a future edit to one side fails its test instead of silently diverging.
- **Dialog presets move.** Synchronizing Easy and Hard to the spec makes those two dialog presets
  stronger than before; only the server default is softer.

## Migration Plan

The tier ships enabled for new rooms under the existing `remimho.combos.enabled` switch; there is no
separate enable flag. Deployments can raise `hockey-goal-threshold`, shorten
`hockey-goal-window-ns` or change `hockey-goal-points`. The bot uses the shared preset under the same
combo switch and no new deployment property. Existing recordings decode without the hockey-goal block
and replay exactly as before, and they keep their serialized bot configuration rather than the new
default. No data migration and no replay-version bump.

## Verification Shape

The chain is a truth table over the ledger: counted lines, duplicates, paddle presence, window,
walls/opponent/ownerless breakers, neutral contacts, teleport lines, both sides and threshold edges.
Reducer tests pin the points and the single event. Replay tests pin the re-derived event, unchanged
recorded hashes and the recorded bot combination. Bot tests cover the cooldown truth table: start,
reset, early re-application, combos disabled, paused match, human on its side. Preset tests pin the
same five-line normalized geometry on the server and in the browser test. Determinism vectors are
regenerated in a separate, reviewable step.
