# Design

## Context

`App.vue` renders either `GameCanvas.vue` or `TunnelCanvas.vue` inside a centred column capped at
820px. The 2D canvas draws an 800×600 bitmap every animation frame; it includes the score, combo
messages, hints, pause overlay, effects and local cursor in that bitmap. Tunnel draws its 800×600
bitmap from a state projection. Its canvas sits in the `.tunnel-stage` and has its own controls below
it.

Both canvases are laid out with CSS (`max-width: 100%; height: auto`), so the displayed size already
varies with the window and is not always 800×600 CSS pixels. Both already convert screen coordinates
through `getBoundingClientRect()`: the 2D path uses the result for paddle movement, cursor messages,
line start/update and right-click eraser lookup, while `TunnelCanvas.move` passes the converted point
to `projection(...).target`. `GameCanvas` listens to mouse events; `TunnelCanvas` listens to pointer
events. Left drag draws in 2D, right click erases, and moving the mouse also sends cursor input.

`App.vue` handles global hotkeys. Space toggles pause immediately on keydown, ignores text inputs,
but knows nothing about an input claimed for navigating the view. The canvases already use
`touch-action: none`. The screenshot capture reads the canvas bitmap with `toBlob`, so CSS display
scaling does not change its pixels.

## Goals / Non-Goals

**Goals:**

- Add a view layer around either existing canvas without changing how the game is simulated or
  drawn.
- Keep one percentage for the page session, while all pan offsets belong to the mounted arena.
- Make zoom and pan arithmetic pure and testable before wiring events to it.
- Preserve every existing logical pointer mapping through one coordinate conversion rule.
- Resolve Space, mouse buttons and touch contacts between navigation and game input explicitly.

**Non-Goals:**

- Changing the canvas backing size, re-rasterising the renderer, or altering DPR handling.
- Turning the whole page into a zoomable canvas or adding fullscreen.
- Adding touch illustrations for 2D drawing or new touch gameplay controls. Existing supported input
  stays as it is where the view does not claim a gesture.
- Any server, transport, replay or persistence change.

## Decisions

### D1. Scale the rendered canvas; leave its bitmap and coordinate system untouched

Keep every canvas at its existing intrinsic size and keep the renderer writing to it unchanged.
Present the canvas inside an arena frame and apply a CSS transform to the rendered canvas. This
scales the whole in-canvas HUD with the field for free, retains the current `toBlob` capture, and
does not put view state into `GameState`. Re-rendering the field into a larger backing store was
rejected: the draw code uses the canvas size as its pixel scale and would amplify a client-only
concern into the game renderer and tests. CSS `zoom` was rejected in favour of a transform and an
explicit view model because its layout and hit-area behaviour varies between engines. The existing
page-level browser zoom remains untouched; this transform is an independent multiplier on the
arena's current CSS size.

At 100% the transformed canvas has exactly its old CSS size. The existing `width`, `max-width`,
`aspect-ratio` constraints become the frame's sizing rule (arena-width capped at 800px followed by
the existing responsive fit); neither the 820px page column nor the page breakpoints change.

### D2. A fixed outer frame with a scrollable inner viewport

Introduce one reusable frame used by both arena components. Its outer box has the normal 100% arena
width and 4:3 height. It does not grow with zoom. Inside it, a clipped scroll layer contains a
sized canvas surface; native `overflow: auto` provides the visible scrollbar(s) and their normal
drag behaviour. The zoom bar is a sibling of that layer, positioned over the outer box, not inside
the transformed or scrolled content. It therefore stays put and keeps its hit area at 500%.

The base width is measured from the **outer**, non-scrolling frame, not from the scroll layer's
`clientWidth`. When scrollbars appear they reduce only the visible scroll viewport, not the basis
for the percentage; otherwise adding a scrollbar would itself change the scale and could reflow or
oscillate. `ResizeObserver` watches the outer frame and the scroll viewport. A canvas smaller than
the inner viewport is centred by layout rather than negative scroll offsets.

The existing `.app` alignment, 4:3 canvas ratios, maximum widths and the existing tunnel/timeshift
layout remain the sizing source. The frame must not introduce a nested max-width that changes the
100% screenshot/layout.

### D3. View arithmetic lives in pure functions; only the percentage is session state

Add a small pure module for `ZOOM_STEPS` and an arena view model. For one axis let:

- `B` be the 100% base length measured from the outer frame;
- `W` be the visible inner viewport length after any scrollbar;
- `s` be the selected percentage divided by 100;
- `S = B × s` be the scaled arena length;
- `C = max(W, S)` be the scroll content length and `O = (C - S) / 2` the arena's centred origin;
- `scroll` be the native scroll offset in `[0, C - W]`.

The logical arena coordinate visible at viewport position `p` is `(scroll + p - O) / s`. After a
scale change, an anchor at `p` is kept fixed by choosing
`scroll = logical × s_new + O_new - p` and then clamping it to the new range. If `S <= W`, the only
valid result is the centred one (`scroll = 0`, with `O` supplying the centring). This one formula
serves Ctrl+wheel (pointer position), pinch (midpoint), buttons and resize (viewport centre), and
makes edge clamping explicit rather than an event-handler special case. The same calculation is
performed independently for the vertical axis.

The percentage is the only session-shared state. Keep it in a module-level reactive store following
the existing `roomStore.ts` pattern: it starts at 100, exposes a ladder step and a set-to-100/step
operation, and writes no storage. Scroll offsets, gesture state and measured dimensions live in the
mounted frame. Both `GameCanvas` and `TunnelCanvas` use the same stored percentage but own their
own frame, so changing mode naturally gives the new arena a centred view. A room change is an App
level event that asks the current frame to re-centre; game Reset/Clear Lines never touch the store.
A page reload constructs a fresh store at 100; this deliberately does not use local/session storage,
URL parameters, cookies or the server.

### D4. Every amount change goes through one ladder step

Button and Ctrl+wheel increases/decreases choose the adjacent value in the Firefox ladder. Wheel
delta is accumulated into detents so a high-resolution trackpad does not skip values, and pinch
ratio is quantised to the nearest rail value before committing; no code path stores or displays an
in-between percentage. Buttons at the ends are disabled as well as guarded in the step function.
Ctrl+wheel is listened for on the scroll layer with `passive: false`; it calls `preventDefault()` for
handled events at every level, including 30 and 500, so the browser page does not zoom at a rail
end. No global `keydown` handlers are added for Ctrl+plus/minus/0 and no non-Ctrl wheel handler is
added. This keeps other shortcuts and ordinary scrolling on the browser's side.

The anchor for buttons is the centre of the inner viewport (not the centre of the whole arena).
The 100% button only assigns 100 and runs the ordinary bounds calculation. A viewport resize also
uses this calculation with its previous centre as the anchor, then clamps; an axis that now fits
ends centred. A fresh or re-centred view with a fitting axis has no scroll origin to preserve.

### D5. One input gate decides whether a gesture is game input or view navigation

The frame owns a gesture gate over the scroll layer and exposes its state to the two canvas input
paths. The gate is evaluated before a canvas handler can emit anything:

- **Wheel:** Ctrl+wheel on the scroll layer asks the view to step; it never becomes a game input.
- **Middle button:** a middle-button press over an overflowing view claims the pointer for pan.
  Pointer movement updates the scroll offset until release; the native middle-button auto-scroll is
  prevented. Game handlers never see a claimed gesture.
- **Space plus primary button:** when Space is down and the view overflows, a primary-button press
  claims the gesture as pan. The claim starts before the canvas's mousedown/pointerdown handler and
  lasts until that button is released, even if Space is released mid-drag. While claimed, mouse and
  pointer movement, release and context-menu defaults do not reach paddle, drawing, cursor, eraser
  or tunnel-target code.
- **Touch:** a single touch that starts on an overflowing view is a pan candidate and is claimed
  before game handlers; a second simultaneous touch turns the sequence into pinch, never into two
  game inputs. When the view fits, no single-finger pan is claimed and pre-existing pointer handling
  receives the touch. Claimed touch gestures prevent the browser's synthetic mouse path.

Use pointer capture for drags and capture-phase listeners on the frame in addition to the gate; a
state flag alone can race a child listener, and stopping only a pointer event would not suppress the
separate mouse events used by `GameCanvas`. The frame's scrollable element remains responsible for
scrollbar drags and for keeping scroll offsets within their bounds. Scroll events caused by a
gesture, a scrollbar or an accessibility control all update the same frame state.

This is intentionally a small arbitration layer, not a rewrite of the game input handlers. Their
coordinate calculations continue to use the rendered canvas rectangle; because the canvas is inside
the scrolled, transformed surface, that rectangle already describes the enlarged, offset visible
pixel position. Extract the conversion where needed so tests can compare the same screen point at
100% and at a transformed view. No network message shape or game rule changes.

### D6. Space and touch have explicit priority

Space has to serve both pause and the temporary hand tool. Track the key press until keyup:
auto-repeat does not count as a new press; a down/up pair with no pan toggles pause once in 2D;
if that press claimed a pan, its keyup does not toggle pause. The old immediate keydown toggle moves
to the keyup result. A window blur clears the held state without toggling, and any key events from
inside the zoom bar or another interactive control are excluded before this state machine runs.
Tunnel already has no Space pause, so there Space is only a pan modifier. If no pan is possible the
old action runs unchanged after keyup.

For touch, single-finger drag is the selected pan gesture, not a simultaneous aiming gesture. On an
overflowing view a claimed single-finger drag therefore pans and Tunnel does not receive a target for
it; once the view fits, the existing one-finger Tunnel interaction is passed through again. Pinch
is reserved for zoom at all levels. This trade-off is explicit in the spec; adding another
simultaneous touch control scheme is outside this change.

### D7. The bar is ordinary accessible HTML over the canvas

Render the bar as native buttons and an output/text element, not canvas pixels. Give decrease,
increase and reset distinct accessible names, and expose the current percentage as text. The bar is
a sibling overlay so transform, clipping and scroll cannot move it. Its event handlers stop the
gesture from entering the viewport gate, and the global hotkey path ignores events whose target is a
button/input/link/contenteditable or lies inside the bar. This is what lets Space/Enter activate a
focused control without also pausing, panning, resetting or arming the eraser. No new keyboard
shortcut is introduced.

## Risks / Trade-offs

- **Scaled bitmaps get soft at large zoom** → accept browser interpolation for this view-only scale,
  check the rail at 500% during play-testing, and do not silently change the renderer or canvas
  backing store in this change.
- **Scrollbar gutters can change the page width or feed layout size back into the zoom basis** →
  observe the non-scrolling outer frame for the 100% basis and the inner viewport only for visible
  bounds; cover the transition into and out of overflow with a resize/scrollbar test.
- **A delayed Space pause and gesture priority can feel different from today** → write tests for
  key repeat, blur, pan start/release and no-pan Space, and keep ordinary non-pan play unchanged.
- **One-finger pan replaces Tunnel aiming while the enlarged view overflows** → the priority is part
  of the chosen touch contract; pass one-finger input through again as soon as the arena fits, and
  test both sides of that boundary. Pinch must never leak a target.
- **`getBoundingClientRect` rounding, scroll offsets and transforms can put a click a fraction of a
  logical unit away** → route every path through one helper, assert screen-to-logical round trips
  within the existing tolerance at fractional scales and after real scrolling, and test both modes.
- **A hover/move caused by an overlay or gesture is not the same as a game command** → assert that
  the gesture gate suppresses the specific paddle/line/erase/cursor/target callbacks, rather than
  merely hiding a visual cursor; the overlay must be above and outside the scrollable content.
- **Safari/iOS and touch browsers handle pinch and synthetic mouse events differently** → use
  Pointer Events with `touch-action: none` and prevent default only for claimed arena gestures;
  run the desktop and mobile smoke matrix and check the page zoom did not change.

## Migration Plan

There is no persisted format, API or server state to migrate. Ship the frame and bar in the browser
bundle; an old client ignores the new view entirely and a new client keeps its local state out of
all game messages. To roll back, remove the frame/bar wiring and restore the canvases to their prior
direct markup; no saved zoom or data needs cleanup. All existing 100% layouts and captures remain
the reference during rollout.

## Verification Shape

Exercise the pure ladder and anchor/bounds model with Node tests, then a real-browser check of both
arena modes for layout at 100–500%, button, Ctrl+wheel and pinch rails, anchor retention and
clamping, both desktop pan gestures, touch pass-through, pointer accuracy for every existing input
path, state isolation, mode/room/reset lifecycles, resize and keyboard focus. Verify the same game
actions as before through the WebSocket except for the explicitly claimed gestures, and check all
required browsers in the smoke matrix.
