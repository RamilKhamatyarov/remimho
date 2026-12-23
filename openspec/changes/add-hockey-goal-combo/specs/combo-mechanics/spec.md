# Spec Delta

## Purpose

Combo mechanics reward prepared play: One-Timer, Give-and-Go, Tic-Tac-Toe and the three-point Hockey
Goal are deterministic evaluations over the touch ledger and stable paddle sides, configured per room
and serialized for replay. See `openspec/adr/0003-deterministic-touch-ledger-and-one-timer.md` and
`0004-touch-ledger-combo-mechanics.md`.

## MODIFIED Requirements

### Requirement: Tic-Tac-Toe awards two points for a sustained chain

A Tic-Tac-Toe chain (reported internally as `SuperGoalScored`) SHALL award two points when the scorer's
uninterrupted trailing chain has at least four counted contacts within ten logical seconds and includes
the scorer's paddle and one owned line. Walls, opponent contacts and ownerless lines SHALL break it;
neutral power-ups and bumpers SHALL neither break nor count; duplicate eligible objects SHALL count
once. A recent qualifying suffix SHALL remain eligible after an older interruption. When the same
scoring goal also satisfies the Hockey Goal requirement, the Hockey Goal SHALL supersede Tic-Tac-Toe:
the goal SHALL award the Hockey Goal points and only the Hockey Goal event SHALL be reported. The two
awards SHALL NOT be added together.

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

#### Scenario: Hockey Goal supersedes Tic-Tac-Toe

- **WHEN** a scoring chain satisfies both the Tic-Tac-Toe threshold and the Hockey Goal threshold
- **THEN** the goal awards the Hockey Goal points, the `HockeyGoalScored` event is recorded, no `SuperGoalScored` event is recorded, and the goal pays three points with the default settings

### Requirement: Combo balance is captured per room and replayed

A new room SHALL capture `remimho.combos` settings once: `enabled`, `give-and-go-multiplier`,
`maximum-raw-speed`, `give-and-go-window-ns`, `super-goal-threshold`, `super-goal-window-ns`,
`hockey-goal-threshold`, `hockey-goal-window-ns` and `hockey-goal-points`. The resulting `Combo` SHALL
be immutable game state serialized in replay headers, full snapshots and history deltas. Historical
snapshots SHALL retain their own settings, and a missing combo configuration SHALL disable Give-and-Go
and Tic-Tac-Toe for historical playback. A historical snapshot that carries combo settings but no
hockey-goal settings SHALL disable the Hockey Goal for that playback and SHALL keep the state hashes
it produced before the hockey-goal settings existed.

#### Scenario: Old recordings keep their own multiplier

- **WHEN** a replay recorded with a 1.8x Give-and-Go multiplier is replayed
- **THEN** it uses 1.8x rather than the current deployment default

#### Scenario: Missing configuration disables combos

- **WHEN** a historical snapshot carries no combo configuration
- **THEN** Give-and-Go and Tic-Tac-Toe do not fire during that playback

#### Scenario: Old recordings keep their own hockey-goal settings

- **WHEN** a replay recorded with a Hockey Goal threshold of six and a two-point award is replayed after the deployment defaults have changed
- **THEN** playback uses the recorded threshold and points rather than the current defaults

#### Scenario: Snapshot without hockey-goal settings pays no Hockey Goal

- **WHEN** a historical snapshot carries combo settings but no hockey-goal settings and its scorer completes a five-line chain
- **THEN** no Hockey Goal is awarded and the recorded state hashes of that snapshot replay unchanged

## ADDED Requirements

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
Tic-Tac-Toe award, and SHALL record the domain event `HockeyGoalScored(side, chainLength, points)`
where `chainLength` is the number of distinct qualifying owned lines, delivered to clients as
`HOCKEY_GOAL_SCORED`. The event SHALL be derived, re-derived during replay, and SHALL store no flag,
highlight or intent-log entry.

#### Scenario: A qualifying goal pays three points

- **WHEN** a scoring chain qualifies for the Hockey Goal with the default settings
- **THEN** the goal awards three points, records `HockeyGoalScored` with `chainLength` five and `points` three, and the ledger is cleared for the next serve

#### Scenario: A longer chain pays the fixed award

- **WHEN** the scoring chain contains the scorer's paddle and six distinct owned lines within the window
- **THEN** the goal pays the configured Hockey Goal points once and reports `chainLength` six

#### Scenario: Replay re-derives the Hockey Goal

- **WHEN** a recorded match containing a Hockey Goal is imported headlessly from its replay
- **THEN** reducing the recorded actions re-derives the `HockeyGoalScored` highlight, adds no intent to the replay log, and the stored final state equals the live final state
