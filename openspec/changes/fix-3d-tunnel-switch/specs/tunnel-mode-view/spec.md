# Spec Delta

## MODIFIED Requirements

### Requirement: The mode button follows the server config

The client SHALL render the button only when `/client-config` enables tunnel mode. Activating it SHALL
open an in-page confirmation stating that confirming replaces the current 2D match with a new 3D
Tunnel match. Cancelling or dismissing SHALL send nothing. Confirming SHALL send one `TUNNEL_SWITCH`
with `reset: true`, for a fresh or started match. The first tunnel snapshot SHALL replace the 2D view
in the same room and connection. Native browser dialogs SHALL NOT be required.

#### Scenario: Default server configuration

- **WHEN** `/client-config` reports `tunnelMode: true` and the player is in a 2D room
- **THEN** the client displays the **3D Tunnel** button without switching modes

#### Scenario: Tunnel mode disabled

- **WHEN** `/client-config` reports the tunnel mode disabled
- **THEN** the client renders no tunnel button

#### Scenario: Cancelled confirmation

- **WHEN** the player activates the button and cancels or dismisses the confirmation
- **THEN** the client sends no switch request and the current 2D match keeps running

#### Scenario: Confirmation needs no native browser dialog

- **WHEN** browser-native dialogs are blocked and the player activates the button
- **THEN** the page still shows its confirmation, and no request is sent before the player confirms

#### Scenario: Accepted confirmation

- **WHEN** the player confirms in an unstarted 2D room
- **THEN** the client sends one `TUNNEL_SWITCH` with `reset: true` and no plain request, and the first tunnel snapshot replaces the 2D view

#### Scenario: Confirmed press after the 2D match has started

- **WHEN** the 2D match has already accepted input, including a pointer move, and the player confirms
- **THEN** the client sends one reset switch, receives no intermediate `ROOM_NOT_IDLE` for that press, offers no second control to reach 3D, and the first tunnel snapshot replaces the 2D view

#### Scenario: Confirmed press on a paused or scored 2D match

- **WHEN** the current 2D match is paused or has a non-zero score and the player confirms
- **THEN** that match is replaced by a fresh 3D Tunnel match with a zero score in the same room and connection

### Requirement: A refused switch offers the recovery in place

After a switch request, the client SHALL show pending and SHALL NOT send another switch until a tunnel
snapshot, a server error, connection loss, or eight seconds without a response settles it. Any
failure SHALL clear pending, retain the 2D view and room, and show an in-page reason with a retry
available unless the feature is disabled. A server refusal or timeout SHALL NOT restart the connection.
A retry SHALL repeat the reset switch, never a separate reset. The client SHALL NOT automatically
retry after a failure or reconnect. A tunnel snapshot SHALL clear pending and any refusal and replace
the 2D view.

#### Scenario: A refusal keeps the room

- **WHEN** the server answers a switch request with `ROOM_NOT_IDLE`
- **THEN** the client shows the reason and an in-page retry, the 2D match keeps running, and the client holds no pending switch

#### Scenario: The recovery retries once

- **WHEN** the player uses the retry control
- **THEN** the client sends one switch request that asks for the reset, sends no separate reset request, and renders the tunnel view when the new snapshot arrives

#### Scenario: No refusal, no control

- **WHEN** the switch is accepted on the first request
- **THEN** the tunnel view opens and no refusal or retry control appears

#### Scenario: Pending blocks duplicate switches

- **WHEN** the player confirms and the snapshot has not yet arrived
- **THEN** the page shows a pending state, disables another switch attempt, and repeated presses send no additional request

#### Scenario: An unnamed failure does not stick in pending

- **WHEN** the server answers the request with an error other than a known switch reason
- **THEN** pending is cleared and the error is visible in the page, with the 2D view still live and a retry available

#### Scenario: A late snapshot still wins after a failure

- **WHEN** a switch was refused and the room's tunnel snapshot arrives afterwards
- **THEN** pending and the refusal are cleared, the retry disappears, and the tunnel view replaces the 2D view

#### Scenario: An unanswered switch can be retried

- **WHEN** eight seconds pass without a tunnel snapshot or error
- **THEN** pending is cleared, the page offers retry without sending anything, and a later tunnel snapshot still switches the view

#### Scenario: The connection drops during a switch

- **WHEN** the socket closes before the tunnel snapshot arrives
- **THEN** pending is cleared and no switch is sent automatically when the socket reconnects
