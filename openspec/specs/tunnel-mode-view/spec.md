# tunnel-mode-view Specification

## Purpose
Defines the client side of the tunnel mode: the mode button's visibility and request, the projection
and draw order of the tunnel view, and the mapping from pointer input to a tunnel paddle target.

## Requirements

### Requirement: The mode button follows the server config

The client SHALL render the tunnel mode button only when `/client-config` reports the tunnel mode
enabled. Pressing the button SHALL ask for confirmation and then send a switch request; cancelling
SHALL send nothing.

#### Scenario: Default server configuration

- **WHEN** `/client-config` reports `tunnelMode: true` and the player is in a 2D room
- **THEN** the client displays the **3D Tunnel** button without switching modes

#### Scenario: Tunnel mode disabled

- **WHEN** `/client-config` reports the tunnel mode disabled
- **THEN** the client renders no tunnel button

#### Scenario: Cancelled confirmation

- **WHEN** a player presses the button and cancels the confirmation
- **THEN** the client sends no switch request and the current match keeps running

#### Scenario: Accepted confirmation

- **WHEN** a player presses the button and confirms
- **THEN** the client sends the switch request and renders the tunnel view once the room's new snapshot arrives

### Requirement: The tunnel view is a deterministic projection

The client SHALL render the tunnel with a fixed camera and a projection defined by the tunnel
dimensions, drawing far geometry before near geometry. Rendering the same snapshot twice SHALL
produce the same pixels, and the renderer SHALL NOT read wall-clock time or randomness.

#### Scenario: Two renders of one snapshot

- **WHEN** the same snapshot is rendered twice
- **THEN** both renders produce identical pixels

#### Scenario: Depth ordering

- **WHEN** the puck is between the far paddle and the near paddle
- **THEN** the puck covers the far paddle and is covered by the near paddle

### Requirement: Pointer input maps to a tunnel paddle target

A pointer position on the canvas SHALL map to a tunnel cross-section target and SHALL NOT be sent as
a 2D intent. The target SHALL be clamped to the tunnel, and the client SHALL show the paddle at the
target it last sent, not at a locally simulated position.

#### Scenario: Round trip of a pointer position

- **WHEN** a canvas point is mapped to a tunnel target and back to a canvas point
- **THEN** the round trip lands within one raw unit of the original point

#### Scenario: No leak into the 2D pipeline

- **WHEN** a player moves the pointer in a tunnel room
- **THEN** no 2D paddle-move intent is sent and the 2D reducer sees no input

#### Scenario: Waiting for the first snapshot

- **WHEN** the tunnel view is open but no snapshot has arrived yet
- **THEN** the client renders a waiting state and sends no paddle targets

### Requirement: A refused switch offers the recovery in place

When the server refuses a switch request, the client SHALL show the refusal reason next to the mode
button. For `ROOM_NOT_IDLE`, it SHALL offer a single control that, after confirmation, requests a
reset and switch. The client SHALL keep the current 2D view live while a switch is pending or
refused, SHALL clear pending state on refusal, and SHALL keep the room and the connection. When the
room's new snapshot arrives after an accepted request, the tunnel view SHALL replace the 2D board.

#### Scenario: A refusal keeps the room

- **WHEN** the server answers a switch request with `ROOM_NOT_IDLE`
- **THEN** the client shows the reason and the recovery control, the 2D match keeps running, and the client holds no pending switch

#### Scenario: The recovery retries once

- **WHEN** the player uses the recovery control
- **THEN** the client sends one switch request that asks for the reset, sends no separate reset request, and renders the tunnel view when the new snapshot arrives

#### Scenario: No refusal, no control

- **WHEN** the switch is accepted on the first request
- **THEN** the tunnel view opens and the recovery control never appears
