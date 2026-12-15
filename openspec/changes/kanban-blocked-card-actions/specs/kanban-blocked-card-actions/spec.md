## ADDED Requirements

### Requirement: Blocked card panel shows the full reason and per-reason actions
When a Kanban card is blocked, `KanbanCardScreen` SHALL show a Blocked panel with the full block reason (no line limit) and the actions that match why the card stopped, chosen from the card's stock `block_kind`.

#### Scenario: Card needs the owner
- **GIVEN** a card with status `blocked` and `block_kind` `needs_input`
- **WHEN** the card screen renders
- **THEN** the panel shows the full reason and a `Resume` button
- **WHEN** the owner types a note in the panel
- **THEN** the button reads `Send & resume`

#### Scenario: Card's run failed
- **GIVEN** a card with status `blocked` and `block_kind` `capability`, `transient` or none (crashed, timed out)
- **WHEN** the card screen renders
- **THEN** the panel shows the full reason and the buttons `Retry`, `Retry on Opus 5.5` and `Close card`

#### Scenario: Card waits on another card
- **GIVEN** a card with status `todo`, `block_kind` `dependency` and a parent that is not done
- **WHEN** the card screen renders
- **THEN** the panel links to each open parent card and shows no action button
- **WHEN** the owner taps a parent link
- **THEN** the app opens that card

### Requirement: Blocked panel actions use the stock Kanban routes
The panel's actions SHALL call the stock Kanban plugin only: `PATCH /api/plugins/kanban/tasks/{id}` and `POST /api/plugins/kanban/tasks/{id}/comments`.

#### Scenario: Resume
- **WHEN** the owner taps `Resume`
- **THEN** the app sends `PATCH /tasks/{id}` with `status: "ready"`, which unblocks the card

#### Scenario: Send & resume posts the note first
- **WHEN** the owner taps `Send & resume` with a note
- **THEN** the app posts the note as a comment, and only after it posted sends the unblock
- **AND** when the comment fails the card is not unblocked and an error is shown

#### Scenario: Retry on Opus 5.5
- **WHEN** the owner taps `Retry on Opus 5.5`
- **THEN** the app sends one `PATCH /tasks/{id}` with `status: "ready"`, `model_override: "claude-opus-5-5"` and `provider_override: "anthropic"`

#### Scenario: Close card
- **WHEN** the owner taps `Close card` and confirms
- **THEN** the app sends `PATCH /tasks/{id}` with `status: "archived"`

### Requirement: Card overflow menu offers Mark done and Close card
The card screen's top bar SHALL have an overflow menu with `Mark done` (`status: "done"`) and `Close card` (`status: "archived"`), each confirmed before it is sent, and hidden for a card that is already done or archived.

#### Scenario: Owner marks a card done
- **WHEN** the owner opens the overflow menu, taps `Mark done` and confirms
- **THEN** the app sends `PATCH /tasks/{id}` with `status: "done"`
