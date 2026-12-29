# Spec Delta

## Purpose

Defines a browser-local view that lets a player enlarge and navigate the complete active arena while
the match, the surrounding interface and every pointer-to-game coordinate stay untouched.

## ADDED Requirements

### Requirement: Only the active arena scales

Zoom SHALL change the rendered size of the active arena's complete canvas and SHALL NOT scale or
reflow the header, lobby, timing controls, footer or dialogs. Score, pause, combo, hint, effect and
remote-cursor drawing inside the canvas SHALL scale with the field.

#### Scenario: Whole canvas grows, page chrome does not

- **WHEN** the player changes the arena from 100% to 200%
- **THEN** the field and everything drawn inside its canvas, including the score and pause overlay, are twice their previous size, while the header and controls outside the arena keep their size and positions

#### Scenario: Lower zoom also scales the drawn HUD

- **WHEN** the player changes the arena from 100% to 50%
- **THEN** the whole canvas, including the score and combo message, is half its previous size and the surrounding page is unchanged

### Requirement: Zoom uses the Firefox ladder

The zoom percentage SHALL be one of 30, 50, 67, 80, 90, 100, 110, 120, 133, 150, 170, 200, 240,
300, 400 or 500. An increase SHALL select the next higher value and a decrease the next lower value;
no operation SHALL move beyond either end. The selected value SHALL be shown as a percentage.

#### Scenario: Initial value and adjacent steps

- **WHEN** the page opens and the player increases or decreases the arena zoom once
- **THEN** the displayed value is 100% initially, and one increase shows 110% while one decrease from 100% shows 90%

#### Scenario: Ends of the ladder

- **WHEN** the zoom is 30% and the player asks to decrease it, or it is 500% and the player asks to increase it
- **THEN** the value stays 30% or 500% respectively and the control for that direction is unavailable

#### Scenario: Reset to 100%

- **WHEN** the zoom is 240% and the player activates the 100% control
- **THEN** the value becomes exactly 100%

### Requirement: The viewport keeps the normal arena footprint

The arena SHALL be shown inside a viewport that occupies the area the arena would occupy at 100% for
the current window width. A canvas smaller than that viewport SHALL be centred in it. A canvas
larger than it SHALL be clipped to it. At 100% the arena SHALL look and occupy space as it did before
this feature, including its existing responsive shrinking on narrow windows.

#### Scenario: Default view matches the old layout

- **WHEN** the page is newly loaded, independently of any earlier arena zoom
- **THEN** the arena is at 100% and has the same displayed dimensions and position as in the client without arena zoom

#### Scenario: Smaller and larger than the frame

- **WHEN** a base-width arena is set to 30% or 200%
- **THEN** at 30% the reduced arena is centred inside an unchanged dark viewport, and at 200% the enlarged arena is clipped by that viewport without moving the controls around it

### Requirement: A floating zoom bar is always available

While an arena is active, a compact zoom bar SHALL stay visible inside the arena viewport, above the
canvas, regardless of zoom and pan. It SHALL contain a decrease button, an increase button, the
current percentage and a reset-to-100% button. The bar SHALL remain unscaled, and pointer events on
it SHALL NOT move a paddle, draw, erase or set a tunnel target.

#### Scenario: Bar survives a panned, enlarged arena

- **WHEN** the arena is at 500% and is panned to its bottom-right boundary
- **THEN** the bar is still fully visible at the same place in the viewport and its buttons, text and hit areas are the same size as at 100%

#### Scenario: Clicking a zoom control is not an arena action

- **WHEN** the player activates the increase button or its disabled boundary state while the pointer is over the bar
- **THEN** only the zoom control handles the pointer; no paddle move, line, erase or tunnel target is sent for that activation

### Requirement: Buttons zoom around the visible centre

The decrease and increase buttons SHALL move exactly one ladder step around the centre of the
currently visible portion of the arena. When bounds allow, the arena point at that centre SHALL stay
at that screen position. The reset control SHALL change only the percentage, after which ordinary
centring and bounds apply.

#### Scenario: Plus keeps the visible centre

- **WHEN** the player activates increase while 40% of the scaled arena is outside the viewport
- **THEN** the zoom advances one ladder step and the same arena point is under the viewport centre, unless a pan boundary forces the view to clamp

#### Scenario: Reset only changes the scale

- **WHEN** the arena is panned at 240% and the player activates 100%
- **THEN** the percentage becomes 100 and, because the arena now fits, the view is centred

### Requirement: Wheel and pinch use the same ladder

With the pointer over the arena, Ctrl+wheel SHALL advance one ladder step towards zoom-in when
rolled up and zoom-out when rolled down, and SHALL prevent browser page zoom for that wheel event,
including at a ladder boundary. Touchscreen pinch SHALL change zoom along the same ladder. Ctrl+wheel
elsewhere, plain wheel, Ctrl++/−/0 and every other browser shortcut SHALL keep their existing browser
behaviour.

#### Scenario: Ctrl+wheel changes only arena zoom

- **WHEN** the pointer is over a 100% arena and the player Ctrl+wheels up, or Ctrl+wheels down at 500%
- **THEN** the first gesture selects 110% and the second leaves the arena at 500%, and neither gesture changes the browser page zoom

#### Scenario: Other zoom shortcuts are not stolen

- **WHEN** the player presses Ctrl+plus, Ctrl+minus or Ctrl+0 without using the arena's pointer gesture
- **THEN** those shortcuts retain their normal browser page-zoom behaviour and the arena percentage is unchanged

#### Scenario: Touchscreen pinch follows the ladder

- **WHEN** a player spreads or contracts two touch pointers over an arena at a ladder value
- **THEN** the zoom moves to a higher or lower ladder value respectively, stops at 30 or 500, and the browser page itself is not zoomed

### Requirement: Pointer zoom stays anchored under the pointer

Ctrl+wheel SHALL keep the arena point under the pointer at the same viewport position after the step,
and pinch SHALL keep the arena point under the gesture midpoint fixed. If the requested offset would
leave the allowed panning range, the view SHALL clamp to that range and the anchor may move by the
clamped amount.

#### Scenario: A point in a zoomed field stays under the pointer

- **WHEN** the pointer is over a non-edge point of a 200% arena and Ctrl+wheel increases it to 240%
- **THEN** the same logical arena point is still at the pointer's screen position

#### Scenario: Bounds win over the anchor

- **WHEN** zooming at a pointer anchored near an edge would require showing past the arena edge
- **THEN** the view stops at the boundary, exposes no empty strip beyond that arena edge, and moves the anchor only as far as the clamp requires

### Requirement: Panning is bounded by the arena edges

Each axis SHALL pan only when the scaled arena is larger than the viewport on that axis, and its
offset SHALL stay between zero and the scaled-size minus viewport-size difference. On an axis where
the arena fits, it SHALL stay centred and that axis SHALL not pan. No pan position SHALL reveal empty
background beyond an arena edge on an overflowing axis. On desktop, scrollbars SHALL reflect and
operate the visible portion on each overflowing axis, and SHALL not be active on an axis that fits.

#### Scenario: Pan stops at every edge

- **WHEN** a 400% arena is dragged repeatedly beyond each of its four bounds
- **THEN** the view stops when the corresponding arena edge meets the viewport edge and no background beyond it is exposed

#### Scenario: Only the overflowing axis moves

- **WHEN** the arena is wide enough to overflow horizontally but shorter than the viewport
- **THEN** horizontal panning and its scrollbar work, while the arena stays vertically centred and the vertical axis cannot pan

#### Scenario: Fitting removes the pan

- **WHEN** zoom is reduced until both axes fit
- **THEN** the arena is centred on both axes, pan offsets are reset to that centred state and neither scrollbar is active

### Requirement: Desktop pan gestures

When an arena overflows, holding Space while primary-dragging over the arena, or middle-button
dragging over it, SHALL pan the visible portion while the pointer moves. A gesture claimed for
panning SHALL NOT move a paddle, start or update a line, erase, move the local cursor or emit a
tunnel target. When the arena fits on both axes, no pan is possible and non-Space mouse actions keep
their existing behaviour.

#### Scenario: Middle-button drag moves the view only

- **WHEN** the player middle-button drags an overflowing arena left by 100 pixels
- **THEN** the visible portion moves left by 100 pixels without changing the paddle position, lines or tunnel target

#### Scenario: Space drag is not drawing

- **WHEN** the player holds Space and primary-drags across an overflowing 2D arena
- **THEN** the view pans and the gesture does not start a line, update the local or remote cursor, erase a line or move the paddle

#### Scenario: Nothing to pan

- **WHEN** the arena fits in the viewport and the player middle-drags or Space-primary-drags over it
- **THEN** no pan or pan-specific suppression occurs, and ordinary Space and primary-button actions behave as before this feature

### Requirement: Space still pauses unless it is used to pan

In 2D, a Space press that is released without starting a pan SHALL toggle pause once, preserving the
existing shortcut. Starting a Space+drag pan SHALL take precedence for that Space press: releasing
Space after the pan SHALL NOT toggle pause. Key auto-repeat SHALL NOT toggle pause repeatedly. In
Tunnel, Space SHALL have no pause effect.

#### Scenario: Short Space is still pause

- **WHEN** the player taps and releases Space in 2D without dragging the arena
- **THEN** pause is toggled exactly once

#### Scenario: Space pan does not pause on release

- **WHEN** the player holds Space, primary-drags an overflowing arena to pan it, and then releases Space
- **THEN** the pan ends without toggling pause and the match's paused state is unchanged

#### Scenario: Holding the key does not repeat the pause toggle

- **WHEN** a key repeat delivers repeated Space-down events during one press that does not pan
- **THEN** pause toggles only once for that press

### Requirement: Touch pan and one-finger pass-through

On a touchscreen, one-finger dragging over an arena that overflows SHALL pan it. While two or more
touch pointers are active, the gesture SHALL be treated as pinch zoom and SHALL NOT pan, move a
paddle, draw, erase or emit a tunnel target. When the view fits on both axes, one-finger input SHALL
remain available to the arena's existing touch interaction and SHALL NOT be captured as panning.

#### Scenario: One-finger drag pans only an overflowing view

- **WHEN** a touch player drags one finger over a 200% arena
- **THEN** the visible portion pans and no gameplay input is emitted for that drag

#### Scenario: Fitting view preserves existing touch input

- **WHEN** the scaled arena fits in the viewport and a touch player moves one finger over a Tunnel arena
- **THEN** the gesture is not consumed as panning and the existing tunnel-target input follows its normal path

#### Scenario: Pinch does not aim or draw

- **WHEN** two touch pointers are placed and moved over a live arena to pinch
- **THEN** the zoom changes without the touch gesture moving a paddle, drawing or emitting a tunnel target

### Requirement: Gameplay stays exact under the view transform

Every pointer interaction an arena already accepts SHALL map through the current scale and pan to
the logical arena point visibly under the pointer. This covers the 2D paddle and cursors, line
start/update, eraser/right-click and the Tunnel cross-section target. Hit radii, widths, physics and
projection SHALL stay in existing game units. Clipped content SHALL receive no pointer input.

#### Scenario: Paddle and cursor aim at the visible point

- **WHEN** a 2D arena is at 240% and panned, and the pointer rests on a visible point
- **THEN** moving the paddle, drawing the local cursor and reporting the remote cursor all use the same logical point as a 100% arena would use for that visible location

#### Scenario: Drawing and erasing stay under the cursor

- **WHEN** a player primary-drags to draw or right-clicks to erase on a zoomed, panned 2D arena
- **THEN** the recorded line points or erased line match what is visibly under the pointer, with eraser distance measured in unchanged logical game units

#### Scenario: Tunnel target follows the enlarged projection

- **WHEN** a pointer rests on a visible tunnel cross-section point at 200% after panning
- **THEN** the target sent is the same world cross-section that the unzoomed projection maps to that point under the transform

### Requirement: Arena zoom is always local view state

The controls and gestures SHALL be usable whenever the active arena is shown: during live play,
pause, timeshift, 2D and Tunnel replay, and while disconnected or waiting for a snapshot. Changing
zoom or pan SHALL NOT pause, resume, reset, move timeshift, send a game intent or alter a snapshot,
event, replay, hash or other server-visible state. Other players and other browser tabs SHALL NOT
inherit the changed view.

#### Scenario: Zoom does not affect a paused match

- **WHEN** the player changes zoom during a paused 2D match or during replay
- **THEN** the match state and paused/replay state are unchanged and no game action is emitted for the zoom change

#### Scenario: Other players keep their view

- **WHEN** one player zooms to 300% and pans in a shared room
- **THEN** another player's tab keeps its own zoom and pan, and the server state, replay log and state hash are unchanged

#### Scenario: Available without a snapshot

- **WHEN** the Tunnel view is shown but no snapshot has arrived yet
- **THEN** its zoom controls still change the view of the waiting arena

### Requirement: Zoom lives for one page session

After a page load the zoom SHALL be 100%. While the page stays loaded one percentage SHALL be shared
by the 2D arena and 3D Tunnel. Changing room, entering or leaving Tunnel, and a match Reset or
Clear Lines SHALL keep the percentage but centre the pan; the reset-to-100% control is the only UI
operation that changes the percentage to 100 besides stepping there. Neither percentage nor pan
SHALL be stored in URLs, cookies, local or session storage, or server state.

#### Scenario: Shared percentage, fresh centring on mode change

- **WHEN** the player sets 150%, pans the 2D arena, and switches to 3D Tunnel
- **THEN** Tunnel opens at 150%, at its normal centred view, and switching back to 2D also shows 150% centred

#### Scenario: Room and game reset keep the scale

- **WHEN** the player at 170% joins another room or presses Reset or Clear Lines
- **THEN** the arena stays at 170% and the surrounding controls are unchanged

#### Scenario: Reload forgets the view

- **WHEN** the player reloads the page after choosing 300% and panning
- **THEN** the arena returns to 100% and the normal centred view, including after reopening the same room

### Requirement: Resizing keeps a valid responsive view

When the browser window or its available arena width changes, the 100% base SHALL be recomputed
with the existing responsive layout while the chosen percentage SHALL stay unchanged. The visible
centre SHALL stay over the same relative part of the arena where bounds allow; offsets SHALL be
clamped and any axis that now fits SHALL be centred.

#### Scenario: Percentage survives a resize

- **WHEN** the player is at 150% and narrows or widens the browser window
- **THEN** the displayed percentage remains 150%, the 100% footprint follows the existing responsive layout, and the visible portion remains inside the arena with no blank strip

#### Scenario: Overflow disappears on a wider window

- **WHEN** resizing makes an enlarged arena fit on an axis
- **THEN** that axis centres, loses its active pan and scrollbar, and keeps the same zoom percentage

### Requirement: The zoom bar is keyboard and screen-reader operable

The zoom buttons SHALL be keyboard-focusable controls with accessible names that identify their
actions, and the current percentage SHALL be exposed as text. Pressing Space or Enter while focus is
inside the zoom bar SHALL operate only the focused control and SHALL NOT also pause, pan, reset, arm
the eraser or trigger any other game shortcut. Existing game hotkeys outside the bar SHALL keep
their behaviour.

#### Scenario: Keyboard activation does not leak

- **WHEN** the player focuses the increase button and presses Space or Enter
- **THEN** the zoom increases by one ladder step and pause, pan, board reset or eraser mode does not change

#### Scenario: Percentage is announced

- **WHEN** a screen reader visits the zoom bar
- **THEN** it can read a labelled decrease button, a labelled increase button, the current percentage as text and a labelled reset-to-100% button

### Requirement: Required browser targets support the controls

Arena zoom SHALL work in the current desktop releases of Chrome, Edge, Firefox and Safari, and in
Chrome for Android and Safari on iOS. In every target the bar SHALL be operable with the available
pointer, the page SHALL not pinch or scroll-zoom while a supported arena zoom gesture is handled,
and all ladder values SHALL be reachable.

#### Scenario: Desktop browser smoke check

- **WHEN** a desktop smoke run uses Chrome, Edge, Firefox or Safari with mouse or touchpad
- **THEN** a button step, Ctrl+wheel step, Space+drag or middle-drag pan, reset and pointer-accurate paddle aim all work without page zoom or layout movement

#### Scenario: Mobile browser smoke check

- **WHEN** a touch smoke run uses Chrome for Android or Safari on iOS
- **THEN** the visible bar buttons, one-finger pan on an overflowing view, two-finger pinch zoom and their 30–500% bounds work without zooming the page
