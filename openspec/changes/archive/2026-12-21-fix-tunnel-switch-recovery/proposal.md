# Proposal

## Why

The 3D button works only in a room nobody has touched since the server started, and nothing on
screen brings it back.

`GameRoom` decides that a room is idle with a flag that the first accepted reliable action other than
a tick clears, and that nothing ever sets again: the only assignments are the initializer, that clear,
and the switch itself. A pointer move over the board sends `MOVE_PADDLE`, which is such an action, so
the button is available only until the player first crosses the board with the cursor. Rooms stay in a
`ConcurrentHashMap` for the server's lifetime, so a room that was played once refuses `TUNNEL_SWITCH`
for good: the reported room showed a running 5:0 match, and neither `Reset`, a pause, nor a finished
match changed the answer.

The refusal is also a dead end. The client asks for confirmation and then prints "The match has
already started. Join a fresh room to switch." The only cure it names is a new room, which abandons
the room's history, and it asks the player to do what the button promised to do.

So the gate protects an in-flight match at the price of disabling the feature after one accidental
pointer move. This change keeps the protection and makes it recoverable.

## What Changes

1. **Switchability follows the current match, not the room's lifetime.** A match starts when the room
   accepts a reliable non-tick intent, and a reset returns it to not started, so a played room becomes
   switchable again without leaving it.
2. **A switch request may ask for that reset.** `TUNNEL_SWITCH` gains an optional `reset` field: the
   plain request keeps refusing a started match, the explicit one clears the started state and
   switches in the same request.
3. **The refusal becomes actionable.** The client keeps the reason next to the button and offers one
   control that resets the match and repeats the switch. No new room, no extra round trip, no new wire
   message.

Out of scope: leaving tunnel mode back to 2D, evicting unused rooms, a switchability field in the
state transport, and arbitration between several players who share a room.

## Prerequisites

`tunnel-match-mode` and `tunnel-mode-view` currently exist only as deltas of the unarchived
`add-3d-tunnel-mode-ui`. Archive that change first, so the requirements modified here have a base in
`openspec/specs`.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `tunnel-match-mode`: what makes a room free to switch, and the explicit reset that returns a started
  match to that state.
- `tunnel-mode-view`: what the client shows after a refusal and how it retries from the same screen.
