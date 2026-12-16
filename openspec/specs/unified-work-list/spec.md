# unified-work-list Specification

## Purpose
The Work list shows each bead as one row joined with its Kanban card(s), including dev-loop cards on the default board, so a row shows whether a worker is running or queued for it.

## Requirements

### Requirement: dev-loop cards on the default board join their beads
A card SHALL also be joined to a project bead by a `Bead: <bead-id>` line anywhere in its body;
text after the id on that line SHALL be ignored. When the Project page shows the project's own
board, it SHALL also show the default board's cards whose workspace is the project's folder and
that name one of the project's beads, with their live workers. Such a card SHALL open on the board
it lives on.

#### Scenario: A running dev-loop card
- **GIVEN** bead `hermes-app-mhs` in progress, and on the default board a running card with
  workspace `/Users/ryder/Code/hermes-app` whose body has the line
  `Bead: hermes-app-mhs (store: /Users/ryder/Code/hermes-app)` after other lines
- **WHEN** the owner opens the Hermes app's Project page
- **THEN** the row for `hermes-app-mhs` says a worker is running, not "In progress in a chat"

#### Scenario: A queued dev-loop card
- **GIVEN** bead `hermes-app-jyn` and a ready card for it on the default board with the project's workspace
- **WHEN** the list is built
- **THEN** the row for `hermes-app-jyn` is Queued

#### Scenario: Another project's card on the default board
- **GIVEN** a default-board card naming a project bead whose workspace is another folder
- **WHEN** the list is built
- **THEN** the card is not shown on this project's page
