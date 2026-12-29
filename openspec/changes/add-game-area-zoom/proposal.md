# Proposal

## Why

The browser client renders both arenas as an 800×600 canvas whose displayed size is capped by its
page column. A player can enlarge the whole page with browser zoom, but that also enlarges the
header, time controls and footer, and it does not give a way to inspect one part of a busy rink.
Players need a local, reversible way to enlarge the arena itself.

## What Changes

1. **Local arena zoom.** Each active arena gets a browser-local zoom and pan view layered over its
   existing canvas. Zoom scales the complete rendered canvas, including its in-canvas HUD, but not
   the page or the zoom controls. The default is 100%, the range is 30–500% on the Firefox zoom
   ladder, and the selected percentage is shared by 2D and 3D Tunnel for the lifetime of the page.
2. **Zoom controls.** A compact bar always visible over the arena provides −, +, the current
   percentage and a reset-to-100% button. Ctrl+wheel over the arena and a touchscreen pinch use the
   same ladder. Other Ctrl shortcuts remain the browser's.
3. **Bounded navigation.** An arena viewport keeps the footprint of the unladen 100% arena and clips
   a larger rendering. It can be panned with its visible scrollbars, with Space+primary drag or a
   middle-button drag, and with one-finger touch drag. Panning stops at the arena edges and an arena
   that fits is centred. Ctrl+wheel and pinch zoom around the pointer or gesture midpoint; the
   buttons zoom around the centre of the visible part.
4. **Input stays in game coordinates.** The same pointer must still select the same logical point
   on the arena for paddle movement, drawing, erasing, remote cursors and tunnel targets. Zoom and
   pan are view transforms only; they add no game action, state or replay field.
5. **Session lifecycle.** Switching 2D↔Tunnel or changing rooms keeps the percentage but re-centres
   the view. Changing the window size keeps the percentage. A page reload starts again at 100%; no
   zoom value is written to browser storage or the server.

Out of scope: fullscreen or hiding surrounding page UI, zooming a whole room or other players,
server/WebSocket/schema/replay/state-hash changes, new gameplay controls, and changing the existing
2D/3D rendering or physics.

## Capabilities

### New Capabilities

- `game-area-zoom`: client-side presentation, controls, viewport navigation, input mapping and
  lifecycle for zooming the active 2D or 3D arena without changing the match.

### Modified Capabilities

None.

## Impact

Frontend only: the arena components and their shared layout, a new shared view/zoom layer and
floating controls, and frontend unit/browser tests. No Kotlin, REST, WebSocket protocol, replay,
determinism or persisted data changes. Existing page-level browser zoom remains available; it is
independent of this arena zoom.
