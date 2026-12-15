## ADDED Requirements

### Requirement: Every notification spans the whole header
Every notification, with or without an action, SHALL span the full header row while it shows, and the left and right header buttons SHALL be hidden under it. This replaces the "Auto width" rule of `toast-in-title-pill`.

#### Scenario: Saved confirmation on a settings screen
- **GIVEN** Settings > Notifications with a Back button
- **WHEN** "Notification settings saved" shows
- **THEN** the notification spans the whole header row, over where Back was

#### Scenario: Copy in a chat
- **GIVEN** a chat header with Back and Threads buttons
- **WHEN** "Copied to clipboard" shows
- **THEN** the notification spans from the row's left edge to its right edge

### Requirement: The header morphs into the notification
A notification SHALL form from the header: the bar SHALL start at the title pill's slot and spring out to both edges of the row while the side buttons shrink toward it and fade and the title fades out. Its badge, message, action and X SHALL fade in after the bar has formed. With reduced motion the steps SHALL snap.

#### Scenario: Notice appears
- **WHEN** a notice is posted
- **THEN** the bar grows outward from the title pill over the side buttons, then its message fades in

### Requirement: The notification morphs back into the header
When a notification ends (time up, X, swipe up or action), its content SHALL fade out first, then the bar SHALL retract to the title pill's slot while the side buttons and title return, and only then SHALL the bar disappear.

#### Scenario: Dismiss with X
- **GIVEN** a notification showing
- **WHEN** X is tapped
- **THEN** for the first frames the bar is still drawn while it fades and retracts
- **AND** when the retraction ends the bar is gone and the title and Back are shown again
