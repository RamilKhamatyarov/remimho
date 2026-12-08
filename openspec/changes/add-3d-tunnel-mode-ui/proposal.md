# Proposal

## Why

`add-3d-soccer-game-mode` built the deterministic tunnel core: a Q32.32 substrate, an input-only
fixed-step reducer (`reduceTunnel`, 120 Hz, `8_333_333` ns per step), a rectangular tunnel of
800 x 600 x 300 units, an append-only input tape, three golden scenarios, and parity evidence on
x86-64 and ARM64. The mode is unreachable from the running game. The product goal recorded in that
change is a 3D button in the existing game that switches a match to the tunnel mode.

Three gaps sit between the button and the reducer:

- Rooms run one reducer (`MviReducer`, double-precision 2D over `MviGameState`). The tunnel state is
  a different type with its own rules, its own step duration and its own hash encoder.
- `game_state.proto` describes the 2D board: puck `x`/`y`, paddle `y`, lines, power-ups, touch
  ledger. A tunnel view needs puck `z`, velocity and spin, two-axis paddle positions and a step
  number, and it must not carry 2D-only collections on every frame.
- The client renders the 2D board in `GameCanvas.vue` on a plain canvas. There is no 3D renderer,
  no camera, and no projection code, and the frontend has no 3D dependency.

This change closes those gaps: it makes the mode a room attribute, drives the tunnel reducer on its
fixed step, streams tunnel state, renders it, and puts the button in the header. It does not change
the reducer, the tape format, the goldens or the 2D physics.

## What Changes

Work is ordered; each item depends on the ones before it.

1. **Mode as a room attribute.** A `MatchMode` (`TWO_D` default, `TUNNEL`) is resolved when a room
   is created and fixed for each match. 2D rooms keep `MviReducer`; tunnel rooms run
   `reduceTunnel` on the fixed step. The 2D reducer and protocol are unchanged.
2. **Fixed-step driver for tunnel rooms.** A driver advances tunnel rooms by whole steps, catching up
   on late wake-ups through an accumulator with a per-wake-up cap. Wall-clock time decides only how
   many steps run, never what a step computes.
3. **Tunnel state transport.** A new proto message set for the tunnel view, with an opening full
   snapshot and step-numbered deltas. Frames stay self-contained for puck motion and both paddles,
   following the existing `state-transport` contract.
4. **Input path.** Client paddle targets map to `TunnelInput.PaddleTarget`, sampled once per step and
   clamped on the server through `TunnelRules.paddleTravelPerStep`. A live tunnel match records a
   `TunnelTape`, so the match can be replayed and diffed afterwards.
5. **Client view.** A tunnel render on the existing canvas: perspective projection of the tunnel, a
   puck sized by depth, a spin marker, two paddle rectangles, the score and the serve state. No new
   runtime dependency.
6. **The button.** Tunnel mode is available by default, but rooms still start in 2D. The header
   button asks for confirmation before replacing an idle 2D match. Running or paused matches reject
   the request. Operators can hide the button and disable server-side switching by setting
   `remimho.tunnel.enabled=false`.
7. **Bots and replay.** Bots drive tunnel paddles through the same input path, and a tunnel replay
   plays through the same view.

Out of scope: power-ups, combos, drawn lines and time travel in tunnel mode; converting an in-flight
2D match to tunnel state; any change to 2D physics, replay versions 1-3 or the tunnel physics
contract.

## Capabilities

### New Capabilities

- `tunnel-match-mode`: the room-level mode attribute, the fixed-step tunnel driver, live tape
  recording, and the switch request that moves a room into tunnel mode.
- `tunnel-mode-transport`: the tunnel snapshot and delta messages and their WebSocket frames.
- `tunnel-mode-view`: the client projection, rendering and paddle input mapping for the tunnel view,
  including the mode button's client behaviour.

### Modified Capabilities

None. Existing `state-transport` requirements continue to apply to tunnel frames; the change adds new
messages rather than changing the 2D ones, and `game_state.proto` keeps its current shape.
