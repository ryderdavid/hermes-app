# chat-title-context-pill Specification

## Purpose
The chat's title pill says where the chat works (project folder and git branch or worktree), opens its menu below the pill even when the keyboard is up, and the menu lists the beads the chat claimed; the composer's model pill shows context left as a ring and subscription use as a cap dot.

## Requirements

### Requirement: Chat menu opens below the title pill
The chat menu SHALL open below the title pill and SHALL NOT cover it, including when the keyboard was open at the tap. The chat menu SHALL end at least 8dp above the composer and SHALL scroll when its content does not fit in that room.

#### Scenario: Keyboard open
- **WHEN** the owner taps the title pill while the keyboard is open
- **THEN** the keyboard closes and the menu opens below the pill, with the whole pill visible

#### Scenario: Short window
- **WHEN** the menu is taller than the room below the pill
- **THEN** the menu is limited to that room and scrolls

#### Scenario: Menu taller than the room above the composer
- **WHEN** the owner opens the chat menu on a screen where its details and actions do not fit between the title pill and the composer
- **THEN** the menu opens below the pill, ends at least 8dp above the composer, and scrolls to reach the last action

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
