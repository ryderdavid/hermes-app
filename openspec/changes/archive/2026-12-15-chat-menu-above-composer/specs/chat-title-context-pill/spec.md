## MODIFIED Requirements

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

## ADDED Requirements

### Requirement: Chat menu shadows are not cut
The chat menu's group shadows SHALL fade out softly on every side, with no hard edge where the menu's scroll area ends, whether or not the menu scrolls.

#### Scenario: Menu fits
- **WHEN** the owner opens the chat menu and it fits above the composer
- **THEN** the shadow below the last group fades into the background like the composer's shadow

#### Scenario: Menu scrolled to the end
- **WHEN** the menu scrolls and the owner scrolls to the last action
- **THEN** the shadow below the last group is whole
