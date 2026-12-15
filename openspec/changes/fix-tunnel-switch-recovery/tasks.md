# Tasks

## 0. Prerequisite

- [x] 0.1 Archive `add-3d-tunnel-mode-ui` so `tunnel-match-mode` and `tunnel-mode-view` exist in `openspec/specs`; verify `openspec validate --all --strict` passes afterwards and this change's `MODIFIED` deltas have a base

## 1. Start-of-match gate

- [x] 1.1 Replace `GameRoom.idle` with a per-match `matchStarted` flag, set on an accepted reliable non-tick intent and cleared at room creation and on an accepted reset; verify a room whose only input was a paddle move accepts a plain switch after `RESET`
- [x] 1.2 Keep the refusal for a started match under the existing `ROOM_NOT_IDLE` name; verify the reason string is unchanged so the client mapping still resolves
- [x] 1.3 Keep paused matches refused until they are reset; verify the pause scenario returns `ROOM_NOT_IDLE` and a reset followed by a switch is accepted
- [x] 1.4 Verify repeated resets and a switch after reset leave no residual state in the tunnel match: the new match starts at step 0 with a zero score and an empty tape

## 2. Explicit reset in the request

- [x] 2.1 Accept an optional `reset` boolean on `TUNNEL_SWITCH` and apply it under the same lock as the switch decision; verify a started room switches in one request when the flag is present
- [x] 2.2 Verify a request without the flag behaves exactly as before on a started room, and that a malformed `reset` value switches nothing
- [x] 2.3 Verify intents already queued for the previous match are skipped once the room is in tunnel mode; verify the tunnel match's first recorded step carries no 2D action

## 3. Client recovery

- [x] 3.1 Show the refusal next to the mode button with one recovery control, and keep the 2D view live until the tunnel snapshot arrives; verify a refused switch leaves the client out of the pending state
- [x] 3.2 Send the explicit-reset request from the recovery control only; verify a cancelled confirmation still sends nothing and the ordinary path sends the plain request
- [x] 3.3 Verify the recovery works from a played room: press the button, read the refusal, use the control, land in the tunnel view without reloading or changing the room name

## 4. Verification

- [x] 4.1 Cover the gate as a truth table in JVM tests: tunnel flag on and off, mode `TWO_D` and `TUNNEL`, match fresh, started, paused and reset, request plain and explicit; verify one named error or one new match per row
- [x] 4.2 Confirm the 2D path is untouched: `determinismParity`, `determinismParity2d` and the version 1-3 replay fixtures pass, and no field is added to `game_state.proto`
- [x] 4.3 Run `build`, `ktlintCheck`, `spotlessCheck` and `npm test`; verify they pass
- [x] 4.4 Run `openspec validate fix-tunnel-switch-recovery --strict`; verify it passes
- [x] 4.5 Play-test on the reported room state: play a rally until the score is non-zero, press **3D Tunnel**, confirm the refusal, use the recovery control, and verify the tunnel view opens in the same room
