# Tasks

## 1. Mode plumbing

- [x] 1.1 Add `MatchMode` (`TWO_D`, `TUNNEL`) and resolve it when a room is created; verify a room with no explicit mode is `TWO_D` and existing room tests pass unchanged
- [x] 1.2 Add `remimho.tunnel.enabled` (default `true`) and report it from `/client-config`; verify a config test returns `true` by default and an explicit `false` hides the mode
- [x] 1.3 Reject a tunnel switch request with a named error when the flag is off or the room is not idle; verify one test per rejection naming the reason
- [x] 1.4 Keep `GameRoom`'s existing lifecycle for both modes (intents, replay log, human sides, shutdown); verify no tunnel branch is added inside `service/mvi`

## 2. Fixed-step tunnel room

- [x] 2.1 Implement the tunnel driver: accumulator over `TunnelRules.DEFAULT_STEP_NS` (`8_333_333` ns), whole steps only, cap of 4 steps per wake-up; verify 10 steps for a 10-step budget, 4 steps for a 100-step budget, and no state change on a wake-up that fits no step
- [x] 2.2 Drive `reduceTunnel` with server-side clamped paddle targets; verify a target outside the tunnel is clamped and paddle travel per step never exceeds `paddleTravelPerStep`
- [x] 2.3 Verify the driver is clock-free in its arithmetic: two runs with different real-time wake-up patterns but the same step count produce the same state hash
- [x] 2.4 Record every tunnel match with `TunnelTape` (`tunnel-v1`, fixed step, rules fingerprint); verify a recorded match replayed from the tape reproduces the final state hash, and a write failure disables replay without changing the hash

## 3. Transport

- [x] 3.1 Add `src/main/proto/tunnel_state.proto` with `TunnelSnapshot` and `TunnelStateDelta` (raw Q32.32 `int64`, `uint64` step); verify the build generates the classes and `game_state.proto`, `replay.proto` and `tunnel_tape.proto` are unchanged
- [x] 3.2 Send a full `TunnelSnapshot` on open and one delta per step that changed puck, paddles, score or serve; verify a client joining mid-match decodes the snapshot and then reconstructs every later delta without gaps
- [x] 3.3 Verify frames stay self-contained: a dropped delta followed by the next one still lands both paddles and the puck at their authoritative positions, mirroring the 2D motion-frame requirement
- [x] 3.4 Verify the 2D payload is untouched: a 2D room's frames contain no tunnel messages and its decoder tests pass unchanged

## 4. Client view

- [x] 4.1 Implement the projection module (camera behind side A, near plane at the paddle plane, field of view from the tunnel dimensions); verify unit tests place known world points at expected screen coordinates and reject points behind the camera
- [x] 4.2 Render the tunnel, both paddles, the puck with depth-scaled size and the spin trail; verify a snapshot renders deterministically to the same pixel hash on two runs
- [x] 4.3 Map pointer position on the canvas to a tunnel cross-section target and back; verify a round trip reproduces the target within one raw unit
- [x] 4.4 Render the score, the serve state and a waiting state before the first snapshot; verify the view does not read state before the socket opens

## 5. The button

- [x] 5.1 Add the header button, visible only when `/client-config` reports `tunnelMode`; verify it is absent when the flag is off
- [x] 5.2 Confirm before switching, then send the switch request and wait for the room's new snapshot; verify a cancelled dialog sends nothing and an accepted one replaces the canvas with the tunnel view
- [x] 5.3 Verify keyboard and existing 2D controls do not leak into the tunnel room, and the tunnel pointer input does not reach the 2D reducer

## 6. Bots and replay

- [x] 6.1 Drive the tunnel bot through `TunnelInput.PaddleTarget`; verify two bot-versus-bot matches from the same seedless schedule produce identical final hashes
- [x] 6.2 Replay a recorded tunnel tape through the same view; verify the rendered puck path matches the recorded step hashes and the replay is read-only

## 7. Verification

- [x] 7.1 Confirm the 2D mode is unchanged: `determinismParity`, `determinismParity2d` and the version 1-3 replay fixture tests pass, and the 2D determinism corpus produces the same hashes
- [x] 7.2 Run `build`, `ktlintCheck`, `spotlessCheck` and `npm test` in the frontend; verify they pass with the new module and the new mjs tests
- [x] 7.3 Run `openspec validate add-3d-tunnel-mode-ui --strict`; verify it passes
- [x] 7.4 Play-test with the flag on: desktop and mobile Playwright smoke tests cover 2D, switch confirmation, refresh, replay and return to live. JVM tests compare the live and replay hashes at every step
