# Spec Delta

## Purpose

Passing combinations are prepared layouts of owned deflector lines. This delta adds a sixth layout,
shared with the bot, whose five lines make the five-deflector Hockey Goal reachable for both sides.

## ADDED Requirements

### Requirement: A shared five-line preset is available to players and the bot

The game SHALL offer one additional preset arrangement containing at least five deflector lines. It
SHALL be listed in the passing-combination dialog beside the five existing presets and SHALL be
available to the bot as its combination. The dialog and the bot SHALL use the same geometry, and a
bot-applied copy SHALL belong to the bot's side and mirror like a human-applied preset.

#### Scenario: The dialog lists the shared preset

- **WHEN** a player opens the passing-combination dialog
- **THEN** six presets are listed, and the shared preset shows five deflector lines

#### Scenario: The bot places the same geometry

- **WHEN** the bot applies the shared preset
- **THEN** its lines have the same geometry as the dialog preset, mirrored for the bot's side and owned by that side
