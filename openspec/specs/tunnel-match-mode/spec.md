# tunnel-match-mode Specification

## Purpose
Defines how a room becomes a tunnel room: one mode per room, a fixed-step driver for the tunnel
reducer, a tape recorded from the live match, and a switch that starts a new match instead of
converting the old one.

## Requirements

### Requirement: Tunnel mode is enabled by default

The server SHALL default `remimho.tunnel.enabled` to `true` and report its effective value
as `tunnelMode` in `GET /api/v1/game/client-config`. Enabling the feature SHALL make tunnel mode
available without automatically changing a room's match mode.

#### Scenario: Deployment without an override

- **WHEN** the server starts without overriding `remimho.tunnel.enabled`
- **THEN** client config reports `tunnelMode: true`, and a fresh room still starts in `TWO_D`

#### Scenario: Operator opts out

- **WHEN** the operator sets `remimho.tunnel.enabled=false`
- **THEN** client config reports `tunnelMode: false`, and the server rejects tunnel switch requests with `TUNNEL_DISABLED`

### Requirement: A room has one mode for its life

A room SHALL be created with a `MatchMode` of `TWO_D` or `TUNNEL`, defaulting to `TWO_D` when the
request does not name one. The mode SHALL NOT change for that room except by starting a new match in
the room.

#### Scenario: A room without a requested mode

- **WHEN** a client creates a room and asks for no particular mode
- **THEN** the room is created in `TWO_D` mode and never switches automatically

#### Scenario: A room created as a tunnel room

- **WHEN** a client explicitly creates a tunnel room with the feature enabled
- **THEN** the room reduces with `reduceTunnel` and never with the 2D reducer

### Requirement: Tunnel rooms advance in fixed steps

A tunnel room SHALL advance its state by whole steps of the step duration declared in its rules
(`8_333_333` ns) and SHALL derive each step only from the previous state and the inputs for that
step. The room SHALL NOT derive state from elapsed wall-clock intervals or from client frame rates.

#### Scenario: Late wake-up runs whole steps only

- **WHEN** the driver wakes after a gap longer than one step duration
- **THEN** it runs a whole number of steps and leaves a remainder smaller than one step in the accumulator

#### Scenario: A long stall cannot spin unbounded

- **WHEN** the driver wakes after a gap of many step durations
- **THEN** it runs at most the configured number of catch-up steps and the match resumes from the resulting state

#### Scenario: Two wake-up patterns produce the same state

- **WHEN** the same inputs are applied over the same number of steps, once with frequent wake-ups and once with sparse ones
- **THEN** both runs produce identical state hashes

### Requirement: A live tunnel match records a replayable tape

Every tunnel match SHALL record its inputs as a `TunnelTape` with its physics version, fixed step and
rules fingerprint. Replaying the recorded tape through the same reducer SHALL reproduce the match's
final state hash. A recording failure SHALL NOT change the match's state or stop the match.

#### Scenario: Recorded match replays to the same hash

- **WHEN** a recorded tunnel match is replayed from its tape after the match ends
- **THEN** the replayed final state hash equals the hash the live match ended with

#### Scenario: Recording failure is inert

- **WHEN** the tape writer fails while a match is running
- **THEN** the match continues with identical state and only its replay availability is lost

### Requirement: Switching modes starts a new match

A mode switch request SHALL be rejected unless the tunnel mode is enabled, the room is open, the
room's mode is `TWO_D` and the room's current match has not started. A match SHALL start when the room
accepts a reliable intent that is not a tick, and a reset SHALL return the current match to not
started. An explicit `reset: true` SHALL bypass only the started-match check; the feature flag,
room lifecycle and mode checks still apply.
A request that passes the gate SHALL replace the room's match with a fresh match in the requested
mode. The previous match SHALL NOT be converted or mutated, and the switch SHALL be observable in the
room's replay log.

#### Scenario: Switch with the flag off

- **WHEN** a client requests a switch in a room where the tunnel mode is disabled
- **THEN** the request is rejected with a named reason and the match is unchanged

#### Scenario: Switch with a match in progress

- **WHEN** a client requests a switch in a room whose match has accepted a reliable non-tick intent and has not been reset
- **THEN** the request is rejected with `ROOM_NOT_IDLE`, the match is unchanged and the room stays in `TWO_D`

#### Scenario: Switch after a reset

- **WHEN** a room accepted a reset and has accepted no input since it
- **THEN** the request is accepted, a new tunnel match starts, the score is reset, and the previous match's tape stays readable

#### Scenario: Accepted switch

- **WHEN** a client sends a plain switch request in a fresh idle room with tunnel mode enabled
- **THEN** a new tunnel match starts with a zero score and the previous match's tape stays readable

#### Scenario: Pointer movement alone closes the plain switch

- **WHEN** the only input the room ever accepted was a paddle move
- **THEN** the plain request is refused and the room needs a reset before it can switch

#### Scenario: Switch that asks for the reset

- **WHEN** a client requests a switch with the reset flag in a room whose match has started
- **THEN** the started state is cleared, the new tunnel match replaces the previous match, and no intent queued for the previous match reaches the tunnel match

#### Scenario: Paused match

- **WHEN** a client requests a plain switch in a paused room
- **THEN** the request is rejected with `ROOM_NOT_IDLE`, because a paused match has started and was not reset

#### Scenario: Malformed reset request

- **WHEN** a switch request supplies a `reset` value other than a boolean
- **THEN** the server rejects it with `TUNNEL_INVALID_RESET` and leaves the match unchanged
