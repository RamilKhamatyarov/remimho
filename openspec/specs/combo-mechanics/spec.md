# Combo Mechanics Specification

## Purpose

Combo mechanics reward prepared play: One-Timer, Give-and-Go and Tic-Tac-Toe (the two-point Super Goal chain) are deterministic evaluations over the touch ledger and stable paddle sides, configured per room and serialized for replay. See `openspec/adr/0003-deterministic-touch-ledger-and-one-timer.md` and `0004-touch-ledger-combo-mechanics.md`.

## Requirements

### Requirement: One-Timer boosts a fresh direct opponent-paddle return

A One-Timer SHALL fire when the puck's immediately preceding touch is the opponent's paddle with no intervening contact, the effective incoming speed is at least 500 px/s, and the touch is no older than two logical seconds. The outgoing raw velocity SHALL be multiplied by 2.0 and capped at 800 px/s. A new direct opponent touch is required for each trigger, so no separate cooldown is stored.

#### Scenario: Direct fast return

- **WHEN** a paddle returns a puck whose previous touch was the opponent's paddle at 600 px/s within two seconds
- **THEN** the outgoing raw speed is doubled but never exceeds 800 px/s

#### Scenario: Intervening contact invalidates eligibility

- **WHEN** a wall, drawn line, bumper or power-up is contacted between the opponent's paddle touch and the return
- **THEN** no One-Timer fires, although the intervening touch remains in the ledger

#### Scenario: One-Timer never brakes the puck

- **WHEN** the puck is already at or above the 800 px/s cap
- **THEN** the One-Timer returns it unchanged rather than slowing it

### Requirement: Give-and-Go rewards paddle-line-paddle play

Give-and-Go SHALL fire when a player's paddle, an owned line of that same side and the same paddle contact the puck within three logical seconds, with consecutive duplicate contacts counting once. Neutral contacts, walls, opponent contacts and ownerless lines SHALL interrupt the pass; owned teleport lines SHALL qualify. The return SHALL multiply raw speed by 2.5, cap it at 800 px/s and require no cooldown state.

#### Scenario: Valid wall pass

- **WHEN** a paddle, one of its owned lines and that same paddle contact the puck within three logical seconds
- **THEN** the final return is boosted by 2.5x and capped at 800 px/s

#### Scenario: Wall contact interrupts the pass

- **WHEN** the puck touches a wall between the paddle and the owned line
- **THEN** Give-and-Go does not fire

#### Scenario: Repeated contacts with one object count once

- **WHEN** the puck contacts the same owned line twice in a row
- **THEN** those contacts count as a single element of the passing sequence

#### Scenario: Owned teleport line qualifies

- **WHEN** the qualifying drawn line is an owned teleport line
- **THEN** Give-and-Go still fires

### Requirement: Tic-Tac-Toe awards two points for a sustained chain

A Tic-Tac-Toe chain (reported internally as `SuperGoalScored`) SHALL award two points when the scorer's
uninterrupted trailing chain has at least four counted contacts within ten logical seconds and includes
the scorer's paddle and one owned line. Walls, opponent contacts and ownerless lines SHALL break it;
neutral power-ups and bumpers SHALL neither break nor count; duplicate eligible objects SHALL count
once. A qualifying suffix SHALL remain eligible after an older interruption.

#### Scenario: Four-contact chain scores two points

- **WHEN** the scorer's trailing chain contains at least four counted contacts within ten seconds, including the scorer's paddle and an owned line, and the chain does not qualify for a Hockey Goal
- **THEN** the goal is worth two points

#### Scenario: Opponent touch ends the chain

- **WHEN** the opponent's paddle touches the puck inside the window
- **THEN** only the contacts after that touch can form a Super Goal chain

#### Scenario: Recent suffix qualifies after an older interruption

- **WHEN** an older contact has expired but the most recent contacts still form a qualifying suffix
- **THEN** the Super Goal is awarded

#### Scenario: Scoring evaluates before the ledger is cleared

- **WHEN** the scoring contact completes a Super Goal chain
- **THEN** the goal is evaluated against the ledger before that ledger is cleared for the next serve

### Requirement: Combo balance is captured per room and replayed

A new room SHALL capture `remimho.combos` settings once: `enabled`, `give-and-go-multiplier`,
`maximum-raw-speed`, `give-and-go-window-ns`, `super-goal-threshold`, `super-goal-window-ns`,
`hockey-goal-threshold`, `hockey-goal-window-ns` and `hockey-goal-points`. The resulting immutable
`Combo` SHALL be serialized in replay headers, full snapshots and history deltas. Historical snapshots
SHALL retain their own settings when replayed.

#### Scenario: Old recordings keep their own multiplier

- **WHEN** a replay recorded with a 1.8x Give-and-Go multiplier is replayed
- **THEN** it uses 1.8x rather than the current deployment default

#### Scenario: Old recordings keep their own hockey-goal settings

- **WHEN** a replay recorded with a Hockey Goal threshold of six and a two-point award is replayed after the deployment defaults have changed
- **THEN** playback uses the recorded threshold and points rather than the current defaults

### Requirement: Historical snapshots disable absent combo tiers

A historical snapshot carrying no combo configuration SHALL disable Give-and-Go and Tic-Tac-Toe. A
snapshot carrying combo settings but no Hockey Goal settings SHALL disable the Hockey Goal and SHALL
keep the state hashes it produced before those settings existed.

#### Scenario: Missing configuration disables combos

- **WHEN** a historical snapshot carries no combo configuration
- **THEN** Give-and-Go and Tic-Tac-Toe do not fire during that playback

#### Scenario: Snapshot without hockey-goal settings pays no Hockey Goal

- **WHEN** a historical snapshot carries combo settings but no hockey-goal settings and its scorer completes a five-line chain
- **THEN** no Hockey Goal is awarded and the recorded state hashes of that snapshot replay unchanged

### Requirement: Combo feedback is derived, never stored

Combo physics SHALL be pure evaluations of reliable state, and combo feedback SHALL be delivered as ephemeral domain events re-derived during replay. No activation flag, highlight marker or presentation intent SHALL be stored in core state or appended to the replay intent log.

#### Scenario: Replay re-derives highlights

- **WHEN** a recorded match is imported headlessly
- **THEN** One-Timer highlights are re-derived by reducing the recorded actions, and the stored final state equals the live final state

### Requirement: A Hockey Goal chain is five distinct owned deflectors plus the paddle

The scorer's trailing chain SHALL qualify for a Hockey Goal when all counted contacts are within
`hockey-goal-window-ns`, the chain includes an owned paddle touch and at least `hockey-goal-threshold`
distinct owned drawn-line identifiers. A line identifier SHALL count once regardless of repeats, and
owned teleport lines SHALL count. Both sides SHALL qualify alike.

#### Scenario: Five distinct deflectors and the paddle qualify

- **WHEN** the scorer's trailing chain within the window contains the scorer's paddle and touches five different drawn lines owned by the scorer, and the goal follows
- **THEN** the chain qualifies for a Hockey Goal

#### Scenario: Repeated contacts with one line count once

- **WHEN** the same owned line touches the puck twice inside a chain that has only three other distinct owned lines and the paddle
- **THEN** the line counts once, the chain does not reach five distinct lines, and the Hockey Goal is not awarded

#### Scenario: Four lines are not enough

- **WHEN** the scoring chain contains the scorer's paddle and four distinct owned lines within the window
- **THEN** the Hockey Goal is not awarded and the goal falls back to the Tic-Tac-Toe or ordinary award

#### Scenario: Owned teleport lines count

- **WHEN** one of the five counted lines is an owned teleport line
- **THEN** it counts as a separate player and the Goal qualifies

#### Scenario: Either side can score a Hockey Goal

- **WHEN** either side owns the qualifying lines, touches them with its own paddle and the puck enters the opponent's goal
- **THEN** that side receives the Hockey Goal award and message

#### Scenario: Paddle contact is required

- **WHEN** the chain contains five distinct owned lines but no touch of the scorer's own paddle within the window
- **THEN** no Hockey Goal is awarded

### Requirement: Hockey Goal keeps the Tic-Tac-Toe chain breakers

Walls, opponent paddle contacts and ownerless or foreign lines SHALL break a Hockey Goal chain, while
neutral power-up and bumper contacts SHALL neither break it nor count toward its distinct lines.

#### Scenario: A wall or opponent touch breaks the chain

- **WHEN** a wall or the opponent's paddle touches the puck between the first and the fifth owned-line touch
- **THEN** only the contacts after that touch can form a Hockey Goal chain

#### Scenario: Neutral contacts neither break nor count

- **WHEN** a power-up or bumper touch appears inside a five-line chain
- **THEN** the chain still qualifies, the neutral contact adds no line to the count, and the goal is worth the Hockey Goal points

### Requirement: A Hockey Goal pays one award and reports one derived event

A qualifying Hockey Goal SHALL award `hockey-goal-points` (three by default) instead of the ordinary or
Tic-Tac-Toe award; the two tiers SHALL NOT both pay. It SHALL record the domain event
`HockeyGoalScored(side, chainLength, points)` where `chainLength` is the number of distinct qualifying
owned lines, delivered to clients as `HOCKEY_GOAL_SCORED`. The event SHALL be derived, re-derived
during replay, and SHALL store no flag, highlight or intent-log entry.

#### Scenario: Hockey Goal supersedes Tic-Tac-Toe

- **WHEN** a scoring chain satisfies both the Tic-Tac-Toe threshold and the Hockey Goal threshold
- **THEN** the goal awards the Hockey Goal points, the `HockeyGoalScored` event is recorded, no `SuperGoalScored` event is recorded, and the goal pays three points with the default settings

#### Scenario: A qualifying goal pays three points

- **WHEN** a scoring chain qualifies for the Hockey Goal with the default settings
- **THEN** the goal awards three points, records `HockeyGoalScored` with `chainLength` five and `points` three, and the ledger is cleared for the next serve

#### Scenario: A longer chain pays the fixed award

- **WHEN** the scoring chain contains the scorer's paddle and six distinct owned lines within the window
- **THEN** the goal pays the configured Hockey Goal points once and reports `chainLength` six

#### Scenario: Replay re-derives the Hockey Goal

- **WHEN** a recorded match containing a Hockey Goal is imported headlessly from its replay
- **THEN** reducing the recorded actions re-derives the `HockeyGoalScored` highlight, adds no intent to the replay log, and the stored final state equals the live final state
