## MODIFIED Requirements

### Requirement: Chat menu opens below the title pill
The chat menu SHALL grow out of the title pill: its details card SHALL start at the pill's bounds and shape, keep the pill's row (mark, title, folder and branch, chevron) as its header, and grow to the menu's width and height, and its actions card SHALL slide out below the details card. Closing SHALL reverse the motion back into the pill. The motion SHALL use the app's expressive spatial spring, and with reduced motion the menu SHALL appear and disappear at once. This SHALL hold when the keyboard was open at the tap. The chat menu SHALL end at least 8dp above the composer and SHALL scroll when its content does not fit in that room.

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

#### Scenario: Short window
- **WHEN** the menu is taller than the room between the pill's top and the window's bottom margin
- **THEN** the menu is limited to that room and scrolls

#### Scenario: Menu taller than the room above the composer
- **WHEN** the owner opens the chat menu on a screen where its details and actions do not fit between the title pill and the composer
- **THEN** the menu grows out of the pill, ends at least 8dp above the composer, and scrolls to reach the last action
