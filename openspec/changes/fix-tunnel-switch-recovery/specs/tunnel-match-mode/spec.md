# Spec Delta

## Purpose

Defines how a room becomes a tunnel room: one mode per room, a fixed-step driver for the tunnel
reducer, a tape recorded from the live match, and a switch that starts a new match instead of
converting the old one.

## MODIFIED Requirements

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
