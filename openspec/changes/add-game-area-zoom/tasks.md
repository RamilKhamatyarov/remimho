# Tasks

## 1. Ladder and view arithmetic

- [ ] 1.1 Add a pure `arenaZoom` module exporting the Firefox ladder and a step function; verify with Node tests that the list is exactly 30, 50, 67, 80, 90, 100, 110, 120, 133, 150, 170, 200, 240, 300, 400, 500, up/down select adjacent values, and the ends clamp without skipping
- [ ] 1.2 Add pure one-axis view helpers for scaled size, scrollable size, centred origin, clamped scroll and visible-screen to logical-point conversion; verify tests for fitting, overflowing and exact-fit axes, both edges, and round trips at fractional percentages
- [ ] 1.3 Add the anchored-scale helper that preserves a selected screen point under a new scale and clamps to bounds; verify pointer, midpoint and centre anchors, an edge-forced clamp, a fitting axis becoming centred, and that it never reads a negative scroll offset
- [ ] 1.4 Add one session-shared reactive zoom value and its change operations, started at 100 with no storage dependency; verify unit or component tests that both modes read the same value and that nothing is written to local/session storage, cookies or the URL

## 2. Frame, bar and button zoom

- [ ] 2.1 Build a reusable arena frame around each existing canvas: an unscaled outer box with the old 100% footprint, a clipped scroll layer, a scaled canvas surface and the overlay sibling; verify browser measurements show the 100% dimensions and surrounding controls match the baseline, and that 30–500% cannot resize the frame or reflow the header, timing bar or footer
- [ ] 2.2 Render the always-visible zoom bar with decrease, increase, current percentage and reset-to-100% controls; verify it stays the same pixel size and viewport position after 500% zoom and an edge pan, sits above the canvas, and neither its pointer events nor its hit area are transformed or scrolled
- [ ] 2.3 Wire increase/decrease to adjacent ladder steps anchored at the visible viewport centre and reset to 100%; verify every button branch in both modes, disabled decrease at 30%, disabled increase at 500%, and that after reset a fitting view is centred
- [ ] 2.4 Make the bar's buttons native accessible controls with distinct names and expose the percentage as text; verify keyboard focus reaches all controls, Space/Enter activates only the focused button, and game hotkeys, pause, pan, reset or eraser do not also run from inside the bar

## 3. Wheel and pinch zoom

- [ ] 3.1 Handle Ctrl+wheel on the arena with a non-passive listener and wheel-delta accumulation: one detent selects one adjacent step around the pointer, prevent browser page zoom even at a ladder end, and leave plain wheel and Ctrl++/−/0 untouched; verify spy/preventDefault tests at normal and boundary values, that Ctrl+wheel elsewhere does nothing to the arena, and that the page zoom is unchanged
- [ ] 3.2 Handle a two-touch pinch over either arena: quantise its scale to ladder values around the gesture midpoint, stop at 30/500, prevent the browser page pinch, and keep intermediate values out of the displayed/current state; verify pointer-event tests for zoom in and out, midpoint retention, both bounds and no game target emitted during the gesture

## 4. Bounded panning and gesture priority

- [ ] 4.1 Expose native scrollbars only for overflowing axes and clamp all scroll writes; verify that a 400% arena stops flush with each edge with no surrounding background, a fitting axis stays centred and has no active scrollbar, and shrinking back to a fit clears pan state
- [ ] 4.2 Implement middle-button drag panning with pointer capture and suppressed native middle-click autoscroll; verify a drag moves the visible content by the pointer delta, reaches both bounds, and emits no 2D paddle/line/cursor or Tunnel target action
- [ ] 4.3 Move 2D pause from immediate Space-down handling to a tracked press: a down/up without a pan toggles pause once on release, repeat and blur do not toggle, and a Space-initiated pan suppresses the release toggle; verify unit tests for the state machine and browser tests for pause and pan separately
- [ ] 4.4 Add the Space+primary-drag pan path with capture-phase gating ahead of the canvas handlers; verify it pans only an overflowing view, suppresses primary-button drawing, paddle/cursor updates, erase and Tunnel target, keeps the pan claimed until button-up, and leaves non-pan Space and primary-button play unchanged when the arena fits
- [ ] 4.5 Add touch gesture arbitration: one touch pans only when overflowing, two simultaneous touches become pinch and never pan or play, a claimed gesture emits no synthetic mouse action, and when the view fits one-finger Tunnel input still reaches its existing target path; verify with pointer-type touch events on a narrow viewport

## 5. Coordinate-exact gameplay

- [ ] 5.1 Route 2D paddle movement, local and remote cursor points, line start/update and right-click eraser selection through the same post-transform/post-scroll screen-to-logical helper; verify browser tests at 100%, fractional zoom and after pan for each path, including right-click and eraser hit distances staying in logical units
- [ ] 5.2 Make the Tunnel pointer-to-cross-section target use the transformed and panned canvas rectangle without changing projection units; verify a screen point at 200% plus pan yields the same world target as the corresponding 100% point and that clipped points produce no target
- [ ] 5.3 Add the gesture gate check before all canvas callbacks that emit game input, including mouse compatibility events after a claimed touch; verify a normal hover still moves/aims at every zoom while Space-drag, middle-drag and multi-touch pinch do not emit any game command
- [ ] 5.4 Verify zoom and pan never send a zoom field or intent and do not alter a game snapshot, replay, hash or other client: capture WebSocket frames and decoded state around button, wheel, pinch and pan operations in live, paused, timeshift and replay states, and confirm no game-state change is attributable to the view

## 6. Lifecycle, resize and availability

- [ ] 6.1 Wire the shared session percentage through 2D and Tunnel and re-centre on mode or room changes; verify 150% survives a mode switch and a room change, returns to a centred view each time, while Reset and Clear Lines leave the percentage unchanged and a reload starts at 100%
- [ ] 6.2 Observe the outer frame and inner viewport with `ResizeObserver`: recompute the responsive 100% base while keeping the percentage, keep the visible centre on the same relative point where possible, clamp offsets, and centre an axis that starts fitting; verify narrow/wide resizes, scrollbar appearance/disappearance and no resize loop
- [ ] 6.3 Verify the bar and gestures are active in both modes during live, paused, timeshift and replay, including disconnected or waiting-for-snapshot views; confirm they neither pause/resume nor reset/timeshift and that ordinary gameplay controls resume their existing behaviour after a view gesture
- [ ] 6.4 Remove any remaining opportunity for game hotkeys or compatibility mouse handlers to consume bar/touch navigation, and make focus on interactive elements outside the bar obey the same rule; verify Space on a focused zoom button cannot toggle pause and that eraser/reset/turbo shortcuts are unchanged when focus is in the game

## 7. Integration and evidence

- [ ] 7.1 Add the pure tests to the frontend `npm test` suite; run `npm test` and `npm run build` from `src/main/resources/META-INF/resources` and verify TypeScript, Vite and the new tests pass
- [ ] 7.2 Add and run browser coverage for both arenas covering the 100% baseline, every ladder boundary, centred and edge-anchored zoom, both desktop pan gestures, one-finger pass-through on and off overflow, button/pointer/keyboard paths, room/mode/reload lifecycle and coordinate-exact input
- [ ] 7.3 Run the smoke matrix in current Chrome, Edge, Firefox and Safari on desktop and Chrome for Android and Safari on iOS; verify bar operation, Ctrl+wheel where present, touch pinch/one-finger pan, no page zoom during an arena gesture and all ladder values are reachable, and record the results in the change verification note
- [ ] 7.4 Run `openspec validate add-game-area-zoom --strict` and the existing backend checks; verify the OpenSpec passes and no server, protocol, replay or deterministic fixture changed for this client-only view
