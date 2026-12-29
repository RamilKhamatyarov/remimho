# Tasks

## 1. Confirmation in the page

- [x] 1.1 Add client-owned confirmation state for the 3D Tunnel button and an in-page dialog with a title, a message that confirming replaces the current 2D match, a Cancel action and a Confirm action; verify it uses a dialog role with an accessible name and no `window.confirm` call
- [x] 1.2 Open the dialog from the 3D Tunnel button and make Cancel, Escape and dismissal send nothing and leave the 2D view untouched; verify Confirm is the only action that creates a switch request
- [x] 1.3 Keep focus inside the open dialog, restore it to the 3D Tunnel button on close, and make both actions keyboard and touch operable; verify Enter activates only the focused action and Space does not also run a game hotkey

## 2. One confirmed reset switch

- [x] 2.1 On Confirm, send exactly one `TUNNEL_SWITCH` with `data: { reset: true }` through an open socket and set pending only when the send was accepted; verify no plain switch, no separate `RESET`, and no request while disconnected
- [x] 2.2 Remove the normal-path expectation that the first confirmed press returns `ROOM_NOT_IDLE`; verify the button reaches the tunnel view after one confirmation in a fresh room, after only a pointer move, in a paused match, and after a non-zero 2D score
- [x] 2.3 Keep the server gate and the plain-request behavior unchanged, including `reset` validation, the enabled flag, room lifecycle and mode checks; verify no Kotlin, WebSocket payload, replay or state field changes for this task
- [x] 2.4 Keep the existing recovery control as a fallback for a refusal or a server that ignores the reset flag, and make its confirmed request use the same reset switch; verify no retry sends a standalone reset

## 3. Pending and failure feedback

- [x] 3.1 Show an in-page pending state after a confirmed send, keep the button busy and unavailable to another switch request while leaving the 2D view usable, and send no duplicate on repeated activation; verify the first tunnel snapshot clears pending and swaps the views in the same room and connection
- [x] 3.2 Clear pending on every `ERROR` while a switch is pending, show the reason in the page, and keep the 2D view live; map known `ROOM_NOT_IDLE` and `TUNNEL_*` reasons as before, show a generic failure for an unmapped one, and leave no case that only logs the error while staying busy
- [x] 3.3 Offer an in-page retry after a retryable failure and repeat the reset switch without a separate reset; suppress retry for `TUNNEL_DISABLED`, and verify no automatic retry loop
- [x] 3.4 Clear pending on connection loss, do not auto-send on reconnect, and let any tunnel snapshot clear pending and a prior error and replace the board; verify a late refusal cannot reopen the 2D view after the tunnel snapshot has arrived

## 4. Regression and evidence

- [x] 4.1 Add component or unit coverage for the confirmation gate, one reset switch, pending duplicate guard, known and unknown error mapping, retry, connection loss and snapshot precedence; verify the old plain-request behavior cannot pass these tests
- [x] 4.2 Update the browser test to operate the in-page dialog instead of accepting native dialogs; cover Cancel/Escape, blocked native dialogs, and Confirm in fresh, pointer-touched and played rooms on desktop and narrow viewports
- [x] 4.3 Add browser cases that intercept the socket to verify pending, missing and unknown error reasons, response timeout, retry, a delayed snapshot and reconnect; verify the room URL and WebSocket connection stay the same across a successful switch
- [x] 4.4 Run `npm test` and `npm run build` from the frontend directory, then the tunnel browser test against the JVM build; verify the full suite and the existing switch truth-table tests pass
- [x] 4.5 Run `openspec validate fix-3d-tunnel-switch --strict`; verify no file outside the frontend and its tests changed, and record the browser run results in the change's verification note
