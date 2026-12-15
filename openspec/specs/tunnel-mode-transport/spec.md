# tunnel-mode-transport Specification

## Purpose
Defines the tunnel state messages and their frames: integer Q32.32 values instead of doubles, a full
snapshot on open, and step-numbered deltas that keep both paddles and the puck self-contained.

## Requirements

### Requirement: Tunnel state crosses the wire as integers

Tunnel positions, velocities and spin SHALL be sent as `int64` raw Q32.32 values, and the step SHALL
be sent as an unsigned integer counter. Tunnel messages SHALL NOT carry `double` fields for state
that the reducer uses, so a client cannot round a position differently from the server.

#### Scenario: Decoded value equals the server value

- **WHEN** a client decodes a tunnel delta and reconstructs a puck position
- **THEN** the reconstructed raw value equals the server's raw value exactly

#### Scenario: A 2D delta still decodes

- **WHEN** a client receives an ordinary 2D `GameStateDelta`
- **THEN** it decodes exactly as before this change

### Requirement: The opening frame is a full tunnel snapshot

The tunnel WebSocket path SHALL send a full `TunnelSnapshot` when a client joins a tunnel room, and
every later frame SHALL be a `TunnelStateDelta` carrying the step it belongs to.

#### Scenario: Joining mid-match

- **WHEN** a client joins a tunnel match already in progress
- **THEN** it receives a snapshot good enough to render the current step, and every later delta follows from it

#### Scenario: Steps never go backwards

- **WHEN** a client applies a sequence of tunnel deltas
- **THEN** each delta's step is greater than the previous one, and a repeated or older step is ignored without corrupting the view

### Requirement: Tunnel motion frames are self-contained

Each tunnel delta that reports motion SHALL include the puck and both paddle positions at that step,
plus the score and serve state. A client SHALL recover the authoritative positions from the next
delta after losing one.

#### Scenario: A dropped delta

- **WHEN** a tunnel delta is dropped under backpressure and the next delta arrives
- **THEN** both paddles and the puck land at their authoritative positions without depending on the dropped frame

### Requirement: Tunnel frames are separate from 2D frames

A 2D room SHALL NOT emit tunnel messages, and a tunnel room SHALL NOT emit `GameStateDelta` frames
carrying 2D geometry collections.

#### Scenario: 2D room payload is unchanged

- **WHEN** a 2D room streams a rally
- **THEN** its frames contain no tunnel messages and its size and shape match the pre-change behaviour
