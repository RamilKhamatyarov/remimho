# Bot Opponent Specification

## Purpose

The bot is a room-owned, replayable participant: it emits ordinary paddle intents from immutable state and logical time, and its difficulty is a four-parameter configuration that hardens over the match. See `openspec/adr/0002-room-owned-replayable-bot-controller.md` and `0006-bot-difficulty-scaling.md`.

## Requirements

### Requirement: The bot emits ordinary recorded intents

Each game room SHALL own a single `BotController` that reads immutable game state using logical
`elapsedNs` and emits ordinary `GameAction.MovePaddle` and `GameAction.ApplyCombination` intents
through the same path as human input. Those intents SHALL be recorded in the replay log, and replay
import SHALL consume the recorded intents without running the controller again. Human ownership of
paddle A SHALL always take precedence over the bot, including combination placement.

#### Scenario: Replay does not rerun the bot

- **WHEN** a recorded match is imported headlessly
- **THEN** the bot's decisions come only from the recorded intents

#### Scenario: Human takes over paddle A

- **WHEN** a human player claims paddle A in a room configured with a bot
- **THEN** the bot stops controlling that paddle and places no combination

#### Scenario: A bot combination is a recorded intent

- **WHEN** the bot applies the shared passing combination during a match
- **THEN** that application is recorded in the replay log, and replay applies it from the log without running the controller again

### Requirement: Difficulty is a four-parameter configuration

Bot difficulty SHALL be described only by `reactionDelayMs` (delay before reacting to a new puck
position), `aimError` (positioning inaccuracy), `predictionDepth` (projected bounces) and `aggression`
(attacking activity) on `AiOpponentConfig`. Easy, Normal and Hard SHALL be expressed purely as
parameter values settable through the existing REST payload, with no separate difficulty type. The
default `AiOpponentConfig` of a new room and the default REST payload SHALL equal the Normal point.

#### Scenario: Named difficulty levels are plain parameter points

- **WHEN** an operator selects Easy, Normal or Hard
- **THEN** the config uses `320/28.0/0/0.15`, `240/14.0/1/0.30` or `90/4.0/2/0.60` respectively

#### Scenario: A new room starts at the Normal point

- **WHEN** a room is created without an explicit AI configuration
- **THEN** its bot runs with `reactionDelayMs` 240, `aimError` 14.0, `predictionDepth` 1 and `aggression` 0.30

### Requirement: Difficulty scales with match time

`AiOpponentConfig.scaledForElapsed` SHALL derive an effective configuration from the logical clock: one stage per minute of `elapsedNs` capped at three stages, with `reactionDelayMs` and `aimError` multiplied by `1.0 - stages * 0.1`, `predictionDepth` gaining one bounce from the second stage onward and capped at four, and `aggression` rising by `0.05` per stage clamped to `0.0..1.0`. Scaling SHALL be a pure function of `elapsedNs` and the configured baseline.

#### Scenario: Two minutes into the match

- **WHEN** a match reaches two minutes of logical time
- **THEN** the effective config has a lower reaction delay and aim error, one extra prediction bounce, and slightly higher aggression compared with the baseline

#### Scenario: Replay produces the same bot behaviour

- **WHEN** the same `elapsedNs` values and baseline config are replayed
- **THEN** the derived effective configuration and emitted intents are identical to the live match

### Requirement: Bot paddle speed follows skill and the puck

The bot's paddle speed SHALL combine `BASE_PADDLE_SPEED` (260) with an aggression bonus, be raised to at least 1.15 times the puck's on-screen vertical speed, and be capped at the match's `maxEffectiveSpeed` rather than a fixed constant. Difficulty SHALL remain carried by reaction delay, aim error and prediction depth.

#### Scenario: Fast puck is tracked within the effective cap

- **WHEN** the puck's vertical speed exceeds a fixed 260 px/s but stays within `maxEffectiveSpeed`
- **THEN** the bot paddle can still arrive at the predicted contact point

### Requirement: Bot configuration is replayable state

The bot configuration SHALL be serialized in replay snapshots and restored on import. Existing replay protobuf field numbers SHALL remain reserved for backward import, while new bot configuration fields SHALL use new field numbers.

#### Scenario: Replay restores the bot config

- **WHEN** a replay recorded with a custom `AiOpponentConfig` is imported
- **THEN** the final state carries that same configuration

### Requirement: The bot places the shared passing combination on a cooldown

While the bot controls its side and the room's combos are enabled, the bot SHALL apply the shared
passing combination to its side immediately at match start and after a match reset, and afterwards no
more often than once per 15 seconds of logical time while its side has no active preset lines. It
SHALL NOT apply while the match is paused or when combos are disabled.

#### Scenario: Match start

- **WHEN** a match starts with the bot active, combos enabled and no preset lines on its side
- **THEN** the bot applies the shared preset to its side at the first eligible tick

#### Scenario: Match reset

- **WHEN** the match is reset and the bot still controls its side
- **THEN** the bot applies the shared preset again at the first eligible tick

#### Scenario: Cooldown after the lines disappear

- **WHEN** the bot's preset lines disappear less than 15 logical seconds after its previous application
- **THEN** the bot places no combination until the cooldown has elapsed

#### Scenario: Combos disabled

- **WHEN** the room's combo settings have combos disabled
- **THEN** the bot places no passing combination

#### Scenario: Paused match

- **WHEN** the match is paused by any player
- **THEN** the bot places no combination until a human resumes the match

### Requirement: A bot combination pauses the match like a human application

A bot combination SHALL use the ordinary `ApplyCombination` action and SHALL pause the match
atomically, replacing only the bot side's previous preset lines. The bot SHALL leave resuming to a
human and SHALL emit no intents while the match is paused. Replay import SHALL apply the recorded
action without running the controller.

#### Scenario: Pause and hand back to the player

- **WHEN** the bot places its preset
- **THEN** the match becomes paused, the new lines are owned by the bot's side, and the bot emits no further intents until a human resumes

#### Scenario: Replay reproduces the placement

- **WHEN** a recorded match containing a bot combination is imported headlessly
- **THEN** the combination is applied from the recorded intent, the controller is not executed, and the final state hash equals the live one

#### Scenario: The bot can score a Hockey Goal

- **WHEN** the bot's side touches all five lines of the shared preset and its own paddle inside the hockey-goal window before scoring
- **THEN** the bot receives the Hockey Goal award and event
