# Proposal

## Why

The **3D Tunnel** button in the 2D view does not reliably do what its name says. A confirmed press
first sends a plain switch. The room rejects that request with `ROOM_NOT_IDLE` as soon as the 2D match
has accepted any non-reset intent, including a pointer crossing the board. The first press therefore
leaves the player in 2D and requires a second **Reset and switch** control.

In a host that suppresses browser-native dialogs, such as an embedded preview or webview, pressing the
button can send nothing and show nothing. The current browser test accepts the native dialog, so that
path is not covered. The server already supports an atomic reset-and-switch and the recovery control
uses it, but the primary button does not. A player reads the button as a mode switch and meets either
a dead control or a refusal instead.

## What Changes

1. **In-page confirmation.** Activating 3D Tunnel opens a confirmation owned by the page, not a
   browser-native prompt. It says that confirming replaces the current 2D match with a new 3D Tunnel
   match. Cancelling or dismissing it sends nothing.
2. **One confirmed press switches.** Confirming sends one `TUNNEL_SWITCH` with `reset: true`, whether
   the 2D match is fresh or has already started. A plain first request and a second recovery click are
   no longer on the normal path. The server remains the authority on whether the room may switch.
3. **Visible switch state.** While a request is pending the page shows that and accepts no duplicate.
   Any switch failure clears pending, keeps the 2D view live, and shows the reason and a retry inside
   the page. The first authoritative tunnel snapshot remains the success signal and replaces the 2D
   view.

Leaving tunnel mode back to 2D, changing the server's switch gate, and adding a switchability field to
the wire are out of scope.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `tunnel-mode-view`: the 3D Tunnel button's confirmation, single-action switch, pending state, and
  in-page failure recovery.

## Impact

Frontend only: the 3D Tunnel button, its in-page confirmation and feedback, socket pending/error
handling, and frontend unit and browser tests. `TUNNEL_SWITCH` with `reset: true` already replaces the
match atomically on the server, so no Kotlin, WebSocket payload, replay, state or physics change is
needed.
