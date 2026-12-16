# chat-title-context-pill Specification

## Purpose
The chat's title pill says where the chat works (project folder and git branch or worktree), grows into its menu (even when the keyboard is up), and the menu lists the beads the chat claimed; the composer's model pill shows context left as a ring and subscription use as a cap dot.

## Requirements

### Requirement: Chat menu grows out of the title pill
The chat menu's details card SHALL start at the title pill's bounds and shape, keep the pill's row as its header, and grow to the menu's size, while the actions card slides out below it; closing SHALL reverse the motion back into the pill. The motion SHALL use the app's expressive spatial spring, and with reduced motion the menu SHALL appear and disappear at once, including when the keyboard was open at the tap.

#### Scenario: Open
- **WHEN** the owner taps the title pill
- **THEN** the details card starts exactly where the pill is, grows into the details card with the pill's row as its header, and the actions card slides out below it

#### Scenario: Close
- **WHEN** the owner taps the details card's header, taps outside the menu, presses Back or picks an action
- **THEN** the actions card slides back under the details card and the details card shrinks back into the pill

#### Scenario: Reduced motion
- **WHEN** animations are off and the owner taps the title pill
- **THEN** the menu shows at its full size at once, and closes at once

#### Scenario: Keyboard open
- **WHEN** the owner taps the title pill while the keyboard is open
- **THEN** the keyboard closes and the menu grows out of the pill, with the pill's row visible as the details card's header

### Requirement: Chat menu fits above the composer
The chat menu SHALL end at least 8dp above the composer and SHALL scroll when its content does not fit between the title pill's top and that limit.

#### Scenario: Short window
- **WHEN** the menu is taller than the room between the pill's top and the window's bottom margin
- **THEN** the menu is limited to that room and scrolls

#### Scenario: Menu taller than the room above the composer
- **WHEN** the owner opens the chat menu on a screen where its details and actions do not fit between the title pill and the composer
- **THEN** the menu grows out of the pill, ends at least 8dp above the composer, and scrolls to reach the last action

### Requirement: Title pill shows where the chat works
The title pill's second line SHALL show the project folder and the git branch or worktree name, and SHALL NOT show bead ids, the model, the context share, or a working timer. The chat menu SHALL list the beads the chat has claimed.

#### Scenario: Chat in a worktree with a claimed bead
- **WHEN** the chat's folder is a linked git worktree on branch `fix/x` and the chat ran `bd update hermes-app-1 --claim`
- **THEN** the second line shows the folder and the worktree's branch, and the chat menu lists `hermes-app-1`

#### Scenario: No git, no claims
- **WHEN** the folder is not a git repository and the chat claimed no beads
- **THEN** the second line shows only the folder

#### Scenario: Claim text in a written file
- **WHEN** the chat wrote a file whose content contains `bd update x-1 --claim`
- **THEN** `x-1` is not shown as a claimed bead

#### Scenario: Connection problem
- **WHEN** the socket is reconnecting
- **THEN** the second line shows "Reconnecting" first, then the folder

### Requirement: Model pill context ring and cap dot
The composer's model pill SHALL show context left as a ring around the provider icon and subscription usage as a dot that appears only from 75% used.

#### Scenario: Healthy
- **WHEN** 66% of context is left and 42% of the subscription is used
- **THEN** the ring is two thirds full in the primary colour and no dot shows

#### Scenario: Near the cap
- **WHEN** 82% of the subscription is used
- **THEN** a warning-coloured dot shows after the model name; from 90% it is error-coloured

#### Scenario: Low context
- **WHEN** 18% of context is left
- **THEN** the ring takes the warning colour; at 10% or less, the error colour

### Requirement: Chat menu shadows are not cut
The chat menu's group shadows SHALL fade out softly on every side, with no hard edge where the menu's scroll area ends, whether or not the menu scrolls.

#### Scenario: Menu fits
- **WHEN** the owner opens the chat menu and it fits above the composer
- **THEN** the shadow below the last group fades into the background like the composer's shadow

#### Scenario: Menu scrolled to the end
- **WHEN** the menu scrolls and the owner scrolls to the last action
- **THEN** the shadow below the last group is whole

### Requirement: Chat menu header mark keeps its corner clearance
The chat mark in the chat menu's header SHALL keep the same clearance from the details card's rounded top-start corner that it has from the title pill's rounded end, throughout the open and close motion, without moving the header's title or chevron. At the start of the motion the mark SHALL be where it is in the pill.

#### Scenario: Menu open
- **WHEN** the owner opens the chat menu
- **THEN** the mark (spinning while the chat works) sits as far from the card's rounded corner as it sits from the pill's rounded end, not closer

#### Scenario: Morph start
- **WHEN** the menu begins to grow out of the pill
- **THEN** the mark has not moved from where it is in the pill

### Requirement: Chat menu cards match the floating chrome's border and shadow
The chat menu's details and actions cards SHALL use the floating chrome's border and SHALL cast a shadow that looks like the composer's and the header pills' (as tight and as light at the edges), using a lower elevation than the chrome's because the cards are much larger.

#### Scenario: Menu open
- **WHEN** the owner opens the chat menu
- **THEN** its cards' edges and shadows look like the composer's and the header pills', with no wider, greyer shadow and no dark band between the two cards
