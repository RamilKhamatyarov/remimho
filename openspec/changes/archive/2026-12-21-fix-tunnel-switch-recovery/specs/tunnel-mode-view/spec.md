# Spec Delta

## Purpose

Defines the client side of the tunnel mode button and the tunnel view: when the button is offered,
what a refusal looks like, and how the player recovers without leaving the room.

## ADDED Requirements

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
