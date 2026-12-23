# Proposal

## Why

The combo layer already pays for prepared play: One-Timer boosts a direct fast return, Give-and-Go
boosts a paddle-line-paddle wall pass, and Tic-Tac-Toe (internally `SuperGoalScored`) pays two points
for an uninterrupted own chain of four counted contacts that includes the paddle and an owned line.
A player who has built a passing combination of several own deflectors can string the puck through
them, but the scoring ladder ends at four contacts and two points. Nothing special happens when the
whole five-player passing move is completed and the puck goes in.

Two gaps sit beside the scoring tier. The bot is the room-owned opponent and emits only paddle moves,
owns no lines and can never complete a passing play or score the new tier while a human can. Its
default point is still the old Normal configuration (`180/10.0/1/0.35`), and the Workshop dialog's
named bot presets have drifted from the specification values.

This change adds the scoring tier, gives the bot the same passing combination a player can prepare,
and brings the bot's default difficulty and named presets back to the spec values.

## What Changes

1. **New evaluation over the existing touch ledger.** `ComboMechanics` gains a pure evaluation that
   looks at the scorer's trailing chain within the configured window, applies the same suffix rules as
   Tic-Tac-Toe (walls, opponent paddle, foreign or ownerless lines break the chain; neutral power-ups
   and bumpers neither break nor count; consecutive duplicate contacts collapse to one), requires the
   scorer's paddle among the contacts, and counts distinct owned deflector identifiers in the chain.
   Teleport lines count like ordinary drawn lines. The tier fires when the count reaches
   `hockey-goal-threshold` (default 5).
2. **Scoring precedence.** When a goal satisfies both tiers, the Hockey Goal supersedes the Super Goal:
   the goal pays the configured Hockey Goal points (default 3) and only the Hockey Goal event is
   recorded. The two awards are never added together.
3. **Replay-owned settings.** A new room captures `remimho.combos.hockey-goal-threshold`,
   `remimho.combos.hockey-goal-window-ns` and `remimho.combos.hockey-goal-points` once, together with
   the existing combo settings. They travel with `Combo` in replay headers, full snapshots and history
   deltas. `combo.proto` gains an optional hockey-goal block: a snapshot without it keeps the tier
   disabled and produces exactly the state hashes it produced before.
4. **Feedback through the existing path.** The reducer records `HockeyGoalScored(side, chainLength,
   points)`, the room forwards it as an ephemeral event, and the WebSocket sends
   `HOCKEY_GOAL_SCORED` to clients on the same combo message channel as `SUPER_GOAL_SCORED`. The HUD is
   not redesigned: the existing combo message row presents it.
5. **Coverage.** Pure unit tests for the chain truth table, scoring and precedence tests in the reducer,
   replay re-derivation tests, and regenerated state-hash reference vectors for states that carry the
   new settings.
6. **Shared five-line preset.** One additional preset with five deflector lines is listed in the
   passing-combination dialog and available to the bot. Both read one definition, and the bot's copy is
   owned by its side and mirrored like a human preset.
7. **Bot combinations on a cooldown.** While the bot controls its side and the room's combos are
   enabled, the bot places the shared preset immediately at match start and after a reset, then at most
   once per 15 logical seconds while its side has no active preset. The placement is the ordinary
   `ApplyCombination` action: it pauses the match atomically and leaves resuming to a human. The bot
   never places a combination while paused, while a human controls its side, or when combos are
   disabled. Because the action is recorded, replay never runs the controller again.
8. **Default Normal point and UI presets.** The default `AiOpponentConfig`, the default REST payload
   and the Workshop Easy, Normal and Hard presets align with the spec point table with Normal at
   `240/14.0/1/0.30`. Historical recordings keep their recorded bot configuration, legacy snapshot
   fallbacks are unchanged, and determinism reference hashes are regenerated where the default
   configuration appears.

Out of scope: tunnel mode (it has no touch ledger or drawn lines), new players or a team concept, bot
changes beyond the shared preset, a new difficulty parameter or a change to the match-time scaling,
bot-drawn freehand lines, widening the eight-entry touch ledger, a new HUD surface, and a new replay
version.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `combo-mechanics`: the Hockey Goal requirement, Tic-Tac-Toe's precedence against it, the serialized
  hockey-goal settings and their absence semantics for historical playback.
- `bot-opponent`: the bot's recorded combination intents, the cooldown that schedules the shared preset,
  the pause the placement causes, and the changed Normal point and default configuration.
- `passing-combinations`: the shared five-line preset available to players and the bot.
