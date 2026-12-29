# Design

## Context

`App.vue` owns the **3D Tunnel** button. Its click handler asks for confirmation through
`window.confirm`, then sends `TUNNEL_SWITCH` with an empty data object and sets `tunnelPending`.
`useGameSocket.ts` clears that pending flag when a tunnel snapshot arrives or when an `ERROR` names
`ROOM_NOT_IDLE` or a `TUNNEL_*` reason.

`GameRoom.switchToTunnel(reset)` already accepts the whole action atomically. With `reset: false`, a
2D room that accepted any reliable non-tick intent is refused with `ROOM_NOT_IDLE`; a pointer crossing
the board is enough because it sends `MOVE_PADDLE`. With `reset: true`, the same call clears the start
gate and replaces the 2D match with a fresh tunnel match under one lock. The switch handler, socket
protocol, snapshot stream and recovery control from `fix-tunnel-switch-recovery` already use that
form.

Two gaps remain in the primary path:

- A confirmed press sends the plain request. In a played room it only produces the refusal, and the
  player must notice a status line and use a second **Reset and switch** control.
- Before sending anything the handler depends on `window.confirm`. A host that suppresses scripted
  dialogs makes the press a no-op with no in-page feedback. The browser regression test accepts this
  dialog and separately exercises the recovery, so neither gap is visible to it.

A third gap affects feedback after any request: an `ERROR` that is not one of the recognized switch
names is only logged, leaving the button pending and disabled until a snapshot or reconnect.

## Goals / Non-Goals

Goals:

- One confirmed activation of **3D Tunnel** leads to the tunnel view from a fresh or played 2D room.
- Confirmation and all switch feedback live in the page and work where native dialogs are unavailable.
- Pending, refusal and retry are explicit; no state leaves the button stuck busy.
- Server authority and the existing atomic reset switch stay unchanged.

Non-goals:

- Returning from tunnel mode to 2D.
- Per-player isolation or arbitration for a shared room.
- A switchability field in game state, a new acknowledgement message, or a new `TUNNEL_SWITCH` shape.
- Changing the 2D and tunnel simulation, rendering, replay or persisted data.

## Decisions

### D1. The primary action asks for the reset in its single request

After confirmation the client sends `TUNNEL_SWITCH` with `{ "reset": true }` in both fresh and played
rooms. It never first sends a plain switch and never follows it with a separate `RESET`.

The server's `reset` bypass is already the explicit way to replace a started match. Asking for it in
the same request as the switch avoids the ordering race of two messages and keeps the gate, room
lifecycle and mode checks in `switchToTunnel`. For an idle room the result is the same fresh tunnel
match a plain switch creates; for a started or paused room it is the result the old second control
would have produced.

Alternatives rejected:

- **Keep the plain request, then offer recovery.** It is the current behavior and what makes the
  button feel broken: the first confirmed press does not switch. A second control is still a valid
  fallback for a refusal or an older server, but it must not be the only route from a normal room.
- **Infer switchability in the browser.** No reliable signal exists in the 2D state: a reset keeps the
  score, and a paused room still refuses a plain switch. Adding a boolean would change the wire for
  no benefit when the atomic reset already expresses intent.
- **Send `RESET`, then `TUNNEL_SWITCH`.** The switch is decided on the connection thread while the
  reset is applied by the room actor, so the second request can win the race. The old change rejected
  this for the same reason.

### D2. The client owns the confirmation

Activating the button opens an in-page dialog with a Cancel action and a Confirm action. Its text
says that confirming replaces the current 2D match with a new 3D Tunnel match in this room. Escape,
Cancel or dismissal sends nothing and leaves the 2D view live. This is the only path that enables the
switch request; the browser's native dialog API is not called.

The dialog uses a real dialog role and label, keeps keyboard focus inside while open, returns focus to
the 3D Tunnel button on close, and can be operated by a keyboard and a touch pointer. A browser dialog
is unsuitable because an embedded host may suppress it, it cannot carry the replacement warning in
the page, and its absence gives the player no clue why the button did nothing.

### D3. A snapshot or any failure settles pending

Pending begins only after the request has been handed to an open socket. While pending the button is
busy and unavailable to further switch requests, while the current 2D view stays usable. The existing
tunnel snapshot remains the accepted-switch signal; no new reply is added.

Any `ERROR` while a switch is pending clears pending and shows a reason inside the page. A recognized
`ROOM_NOT_IDLE` or `TUNNEL_*` reason keeps its current readable text. An error with no mapping is
shown as a generic switch failure rather than logged only. Connection loss also clears pending.
If the server sends neither a snapshot nor an error, the page offers retry after eight seconds.
The timeout affects only the client; it does not cancel the original server request.
Retry is offered for a failure except `TUNNEL_DISABLED`; it sends the same reset switch, not a
separate reset. A tunnel snapshot always wins over pending or an error, clearing both and replacing
the 2D board. Switch requests are never retried automatically.

### D4. The server contract is already sufficient

`TUNNEL_SWITCH` with optional boolean `reset` exists in the archived switch-recovery change, and
`switchToTunnel` applies it in one locked transition. This change keeps the plain-request refusal for
older clients and adds no command, field, response or transition. The client always asks for reset,
so `ROOM_NOT_IDLE` from a started 2D match should not be on the normal path; its recovery stays for a
race, an older server that ignores the flag, or a manually sent request.

## Risks / Trade-offs

- **Every confirmed press discards the current 2D match, even when it is the first rally.** That is now
  the point of the action, and the confirmation says so. A shared room can lose another player's
  rally; the room-wide mode and reset already have that property. Per-player rooms remain out of
  scope.
- **The browser no longer gets a native modal for free.** Focus entry/exit, Escape, labelling and a
  touch-sized pair of actions must be built and tested in the page.
- **A generic error can come from another command while a switch is pending.** No correlation id
  exists. Treating it as a failed switch is the safe visible outcome: the player can retry, and any
  accepted switch is confirmed by the snapshot that clears the error.
- **An older server ignores `reset`.** The page still shows a failure and its retry instead of
  hanging; it cannot make that server switch a started match. Server and client ship together.

## Migration Plan

No data or configuration migration. The backend already accepts the request the new button sends.
Older clients keep working with their plain and explicit requests unchanged. A new client against an
older server without the reset flag degrades to visible failure and retry rather than a silent no-op.

## Verification Shape

Component tests pin the confirmation gate, one reset-switch request, pending guard and error mapping.
Browser tests cover fresh, pointer-touched, paused and scored 2D rooms, cancelled/dismissed dialogs,
blocked native dialogs, injected switch failures, retry, late snapshots, and unchanged room and
session. The server truth table and protocol tests stay as they are; the proof that the fix does not
change them is that no server or protocol file is touched.
