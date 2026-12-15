# Design

## Context

The tunnel core in `ru.rkhamatyarov.tunnel` is headless: `reduceTunnel(state, inputs, rules)`
returns a new `TunnelState`, `TunnelStateEncoder` hashes it, `TunnelTape` records and replays input
records, and `TunnelRules` fixes 800 x 600 x 300 units, a bounded paddle travel of 8 raw per step,
spin curve and decay, and a step of `8_333_333` ns. Its physics version is `tunnel-v1`.

The live game runs the 2D reducer in `GameRoom` (`RoomRegistry.kt`), which dispatches `GameAction.Tick`
with `elapsedNs`, keeps a replay log of `GameIntent.Reliable`, runs a bot after each tick, and emits
protobuf `GameStateDelta` frames through `GameWebSocket`. `RoomRegistry` owns room creation and
shutdown. The client is Vue 3 with a canvas renderer in `GameCanvas.vue`, protobuf decoders under
`src/proto`, and a small mjs test suite under `test/`.

## Goals / Non-Goals

Goals:

- A player presses one button and plays the tunnel match, with the same connection and lobby flow as
  a 2D room.
- Tunnel matches replay bit for bit from the tape the server recorded while they were played.
- The 2D path behaves exactly as before, including its determinism properties and payload shape.

Non-goals:

- Reusing 2D gameplay systems (power-ups, combos, lines, rewinds) in tunnel mode.
- A general 3D engine or a new frontend dependency.
- Converting a running 2D match into a tunnel match.

## Decisions

### D1. Mode is a room attribute, and the switch restarts the match

`MatchMode` is chosen when the room is created and is fixed for the lifetime of a match. The
button replaces an idle 2D match with a fresh tunnel match in the same room and on the same
connection. A room with the flag enabled is idle until the first reliable non-tick 2D action
is accepted; a paused or reset 2D match is not idle. Deployments that explicitly disable the
tunnel feature keep the original 2D startup behavior.

Alternatives: a per-client mode toggle was rejected because two clients in one room must see the same
match; converting an in-flight 2D match was rejected because the two state models share no
representation and a converted match could not be replayed.

### D2. Tunnel rooms reuse the room lifecycle, not the 2D engine

`GameRoom` keeps its lifecycle: intents, replay log, shutdown, human-side registration and transport
emission. A tunnel match owns its own fixed-step driver and tape; it does not dispatch into the
2D reducer. The previous 2D state and replay log are left intact. The replacement is recorded
as the origin in the tunnel tape header.

This keeps `service/mvi` untouched and keeps the mode difference visible in one place.

### D3. Fixed step with a capped accumulator

The tunnel room advances `reduceTunnel` by whole steps only. The driver computes elapsed logical time
from a monotonic clock, adds it to an accumulator, runs `floor(accumulator / stepDurationNs)` steps,
keeps the fractional remainder and discards whole-step debt beyond the cap of 4. The WebSocket
timer supplies monotonic timestamps to the room driver through a conflated mailbox. The reducer
never reads a clock; the step count is the only time input.

The 120 Hz step comes from `TunnelRules.DEFAULT_STEP_NS`, not from a client frame rate.

### D4. Transport: a separate message set, raw Q32.32 integers

A new `tunnel_state.proto` (package `ru.rkhamatyarov.proto`) carries `TunnelSnapshot` and
`TunnelStateDelta`. Scalars travel as `int64` raw Q32.32 values, so no double ever crosses the wire
for tunnel state and the client cannot round a position differently from the server. The step is a
`uint64` step counter.

`GameWebSocket` sends a full snapshot on open and one delta per changed state, carrying puck position,
velocity, spin, both paddle positions, score and serve state. Deltas never carry geometry collections
because the tunnel has none; that keeps the 2D collection-delta rules irrelevant to this path.
Binary tunnel messages have a zero-byte prefix (not a valid 2D protobuf tag), then a frame kind:
live snapshot (1), motion (2), or replay snapshot (3).

Alternative: additive fields on `GameStateDelta` were rejected because every 2D client would carry
tunnel fields and every tunnel client would carry 2D collections.

### D5. Input: targets, not forces

The client sends a paddle target in tunnel cross-section coordinates (`x`, `y`, raw Q32.32). The
server clamps it to the tunnel and stores it as the paddle target; `reduceTunnel` moves the paddle
toward it by at most `paddleTravelPerStep` per step. This keeps paddle speed identical on a fast and a
slow client and reuses the reducer's bounded movement instead of adding a new integrator.

### D6. View: perspective projection on the existing canvas

The renderer projects tunnel geometry with a fixed camera behind the side A wall, near-plane at the
paddle plane, and a field of view derived from the tunnel dimensions. Draw order is far to near:
walls and floor lines, far paddle, puck, near paddle, overlays. Puck screen size scales with depth, so
speed reads through size as well as position. Spin renders as a short curved trail, derived from state
only.

No 3D library: the projection is a dozen lines of TypeScript and the painter order is fixed by the
tunnel geometry, so the native build and bundle size stay as they are.

### D7. Live tape recording

Every tunnel match records a `TunnelTape` through the existing writer: header with `tunnel-v1`, the
fixed step and the rules fingerprint, then `PaddleTarget`, `Serve` and `Reset` records with
monotonically increasing `seq` and `step`. Recording happens on the room actor, outside the reducer.
A recording failure disables replay for that match and never changes the match's state.

### D8. Feature flag and config surface

`remimho.tunnel.enabled` defaults to `true`. `/client-config` reports it, and the client renders the
button only when it is `true`. The server rejects a tunnel switch request with a named error when the
flag is off, so hiding the button is a convenience, not the enforcement.

The flag ships on, because the mode is reachable from the header in every profile. Turning it off
stays a one-property change for a deployment that wants a 2D-only server, and no room changes mode on
its own: a room stays `TWO_D` until a client asks for the switch.

### D9. The tunnel driver must obey the substrate rule

The driver receives elapsed time from the room and uses integer division and remainder; the clock
read is confined to the WebSocket timer. Wake-up patterns that consume the same steps are tested
against the canonical state hash.

## Risks / Trade-offs

- **Mode switch loses the current match.** Accepted; the confirmation dialog states it.
- **Reconnect during a tunnel match.** The snapshot on open restores the view; the tape keeps the
  match replayable even if a client drops.
- **Two reducers in one service.** Contained by keeping the tunnel reducer out of `service/mvi` and
  the mode selection explicit rather than a runtime branch inside the 2D pipeline.
- **Bot quality in 3D.** The bot reuses target-based intents; its aim is a plane projection, so it
  needs its own tuning. Ships behind the flag.

## Migration Plan

The flag is on by default and no 2D room changes mode on its own. Rollout: play test matches on the
default build, confirm the tape replays to the same hashes, then keep the flag on in production. To
hold a deployment back, set `remimho.tunnel.enabled=false`; the header button disappears and a switch
request fails with `TUNNEL_DISABLED`.

## Serve and Replay

- A stopped puck is ready to serve. The Serve button submits a deterministic serve input at the
  next step. Bot-only matches serve automatically.
- Replay uses a bounded in-memory copy of the active tape. The server reduces it from the pinned
  initial state and streams a read-only view over the same socket. Go live requests a new snapshot.
  Tapes are scoped to the room lifetime and are not persisted across server restarts in this release.
