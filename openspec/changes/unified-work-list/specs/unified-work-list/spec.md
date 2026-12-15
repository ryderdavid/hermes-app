## ADDED Requirements

### Requirement: One Work list on the Project page
The Project page SHALL show a project's beads and Kanban cards as one list titled "Work". It SHALL
NOT show a Beads / Kanban switcher. A bead and the card made for it SHALL appear as one row.

#### Scenario: A bead that was handed to a worker
- **GIVEN** bead `app-1` and a running card linked to it
- **WHEN** the owner opens the Project page
- **THEN** the list has one row for `app-1`, and that row says a worker is running

#### Scenario: A card with no bead
- **GIVEN** a Kanban card that no bead is linked to
- **WHEN** the owner opens the Project page
- **THEN** the card appears in the list as its own row

### Requirement: A card is joined to its bead
A card SHALL be joined to a project bead by, in order: the bridge's link for the card, the bead's
linked task id, a `[bead-id] ` title prefix, or a `Bead: <bead-id>` first line of the card body.
When a bead has several cards the row SHALL show the most alive one: running, then review, then
blocked, then queued, then done; the newest among equals.

#### Scenario: A card made by "Hand to a worker"
- **GIVEN** a card titled `[app-2] Fix the thing` and no bridge link
- **WHEN** the list is built
- **THEN** the card is the state of bead `app-2`

#### Scenario: A re-run bead
- **GIVEN** bead `app-3` with one done card and one running card
- **WHEN** the list is built
- **THEN** the row for `app-3` shows the running card

### Requirement: Rows are grouped into four stages
Each row SHALL be in exactly one stage, chosen with one row of pills that show live counts:
- **Active**: the card is running, in review or queued, or the bead is in progress with no card;
- **Up next**: an open bead with no open card;
- **Blocked**: the card is blocked, or the bead is blocked;
- **Done**: the bead is closed, or a card with no bead is done.

A closed bead SHALL be Done whatever its card says.

#### Scenario: Stage counts
- **GIVEN** one running bead, one queued bead, two open beads and one blocked card
- **WHEN** the owner looks at the pills
- **THEN** they read Active 2, Up next 2, Blocked 1, Done 0

#### Scenario: Choosing a stage
- **WHEN** the owner taps "Up next"
- **THEN** the list shows only the Up next rows

### Requirement: Active order and the opening stage
Within Active, rows SHALL be ordered running, needs review, in progress in a chat, queued, then by
bead priority. The list SHALL open on the first stage that has rows.

#### Scenario: A running bead and a queued bead
- **GIVEN** a queued P0 bead and a running P3 bead
- **WHEN** the owner looks at Active
- **THEN** the running bead is first

#### Scenario: Nothing active
- **GIVEN** only open beads with no cards
- **WHEN** the owner opens the Project page
- **THEN** the list opens on Up next

### Requirement: A row offers the action its state needs
A running row SHALL offer "Watch live" and "Open card". A row needing review SHALL offer "Review",
which opens the card. An Up next bead SHALL offer "Work in chat" and "Hand to a worker". A blocked
card SHALL offer "Open card". Tapping a bead row SHALL open the bead sheet; tapping a card-only row
SHALL open the card.

#### Scenario: Watching a running bead
- **GIVEN** a running row
- **WHEN** the owner taps "Watch live"
- **THEN** the live worker thread for that card opens

#### Scenario: Handing a bead to a worker
- **GIVEN** an Up next bead
- **WHEN** the owner taps "Hand to a worker" and the hand-off succeeds
- **THEN** the list switches to Active and the bead is there as queued

### Requirement: Wide windows show stages side by side
At medium width and wider the list SHALL show Active, Up next and Blocked as three lanes, with
Done (and any lane's overflow) listed below them on request.

#### Scenario: Unfolded phone
- **WHEN** the Project page is at least medium width
- **THEN** Active, Up next and Blocked are visible together without tapping a pill
