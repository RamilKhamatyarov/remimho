# Design

## Context

`GameRoom` (`RoomRegistry.kt`) owns the 2D match: a mailbox actor applies reliable intents behind
`matchLock`, `RoomRegistry` keeps every room it has ever created in a `ConcurrentHashMap`, and
`switchToTunnel()` replaces the room's match with a `TunnelMatch` while `TUNNEL_SWITCH` is answered in
`GameWebSocket.handleTunnelCommand`.

Three facts shape the fix.

- The idle flag is a room-lifetime flag. The 2D `resetMatch()` restores serve, pause, lines, elapsed
  time and power-ups but keeps the scoreboard, so no predicate over the visible state can separate a
  reset match from a played one.
- `MOVE_PADDLE` is a reliable intent sent on every pointer move over the canvas, so "idle" ends the
  moment the player's cursor crosses the board, before any decision to play.
- The client's only feedback is a status line in the header plus the native confirmation dialog, and
  that line names a cure the UI does not offer.

## Goals / Non-Goals

Goals:

- A played room can be switched from the same screen, with no new room and no lost connection.
- The protection against wiping a match in progress stays, and stays explicit.
- Enforcement stays server-side; the 2D payload, `game_state.proto` and the reducer are untouched.

Non-goals:

- Returning from tunnel mode to 2D.
- Evicting rooms, idle timeouts or restarting a room's history.
- Per-player isolation of a shared room.
- A switchability flag on the wire.

## Decisions

### D1. A per-match start flag replaces the room-lifetime idle flag

`matchStarted` begins `false`, is set when the room accepts a reliable non-tick intent, and is cleared
when the room accepts a reset. The switch requires `!matchStarted`.

Alternatives:

- A score predicate fails: `resetMatch()` keeps both scores, so a room that once scored never becomes
  free again.
- Idle timeouts fail: a paused or merely watched match would turn switchable under the remaining
  player, which is the exact loss the gate exists to prevent.
- "No input in the last N seconds" fails for the same reason and adds a clock dependence to a room
  whose step accounting is deliberately clock-free.

Paused matches keep refusing. A reset clears the pause as part of the match restart, so the recovery
path covers them too.

### D2. The reset is explicit in the request

`TUNNEL_SWITCH` accepts an optional `reset` boolean in its `data` map. Without it the handler refuses
a started match with `ROOM_NOT_IDLE`, exactly as today. With it the handler clears the start flag and
switches, both under the same `matchLock`, in one call.

The alternative, the client sending `RESET` and then `TUNNEL_SWITCH`, was rejected on two counts. The
switch decision runs on the connection thread while the reset is applied by the room actor, so the
second request can be decided before the first is applied and fail for no visible reason. And a lost
reset request leaves the player with the same refusal they just recovered from, with no signal that
the first half of the sequence never landed.

Intents already queued in the mailbox when the room switches are skipped, because the 2D actor
refuses to apply intents once the room's mode is `TUNNEL`. The new tunnel match therefore never sees a
stray 2D action.

### D3. One round trip, one recovery control

The client shows the refusal next to the button and one control that repeats the switch with the
reset asked for. When the tunnel snapshot arrives, the tunnel view replaces the board. Until then the
2D view stays live, so a recovery that fails leaves the player exactly where they were, with the
reason still on screen.

### D4. Enforcement stays in `switchToTunnel`

The button, its disabled state and its labels are cosmetic. The room decides, so hiding the button is
never the guarantee and a hand-written request gets the same answer as the UI.

## Risks / Trade-offs

- **A shared room loses its match.** A player who resets and switches wipes the rally someone else is
  in. The room-wide mode and the room-wide match already have this property; the confirmation now
  names the reset, which is as far as this change goes without per-player rooms.
- **`reset` bypasses the start gate by design.** It must stay behind an explicit user action and out
  of retry loops, or the gate becomes decorative.
- **The queued 2D reset is dropped.** After a switch, a reset sitting in the mailbox never reaches the
  2D reducer. The room's match is replaced anyway and the tunnel tape starts clean, but a test should
  pin this rather than leave it discovered.
- **Rooms still accumulate.** The registry keeps every room until shutdown, so a deployment that runs
  for weeks grows its map. Unchanged from today and a separate concern.

## Migration Plan

No configuration change and no data migration. `reset` is optional, so an older client keeps its
current behaviour, including the refusal. A new client against an older server is refused as before
and shows the recovery control, which will fail the same way: the field is ignored, so the control
repeats the refusal instead of dead-ending. Server and client ship together from this repository, as
they already do.

## Verification Shape

The gate is a truth table: tunnel flag on/off, mode `TWO_D`/`TUNNEL`, match fresh/started/paused/reset,
request plain/explicit. One test per row, each asserting the named error or the new match. The client
side is a component test over the refusal, the recovery control and the snapshot hand-off.
