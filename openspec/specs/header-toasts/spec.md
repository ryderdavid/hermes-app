# header-toasts Specification

## Purpose
Toasts and snackbars appear inside the floating header: the header (title pill) morphs into the notification and back, instead of the app showing a separate overlay.

## Requirements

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

### Requirement: Notifications take over the header title pill
Every transient notification (snackbar or toast) SHALL be shown inside the floating header's title pill slot, never at the bottom of the screen, and the app SHALL NOT use system `Toast`s. While a notification shows, the title content SHALL be hidden (slid up out of the pill) and it SHALL return when the notification ends. The composer and keyboard SHALL NOT move.

#### Scenario: Copying a code block in a chat
- **GIVEN** a chat with a code block
- **WHEN** the owner copies it
- **THEN** the title pill shows a "Copied to clipboard" notification with a blue check badge, a countdown pie and a dismiss X, within the header's bounds
- **AND** tapping X restores the title at once

#### Scenario: Notification on a settings screen
- **GIVEN** Settings > Notifications
- **WHEN** a setting is saved and a confirmation is shown
- **THEN** it appears in the header's title pill slot, not at the bottom

### Requirement: Notification content and dismissal
A notification SHALL show a 32dp tone badge, its message on at most two lines, its action label (if any) as a pill, and a dismiss X on the right. X, or a swipe up on the notification, SHALL dismiss it early; the action pill SHALL perform the action.

#### Scenario: Dismiss with X
- **WHEN** the X is tapped
- **THEN** the notification is dismissed and the title is shown

#### Scenario: Action
- **GIVEN** a notification with action "Retry"
- **WHEN** Retry is tapped
- **THEN** the caller receives the action-performed result

### Requirement: Tone colours
A notification's tone SHALL be blue for success and information, orange for warnings and red for errors, applied to the badge icon, a 12% badge fill, a faint pill tint and the action pill.

#### Scenario: Classifying messages
- **WHEN** a message mentions failure ("could not", "failed", "error") it is red; a warning ("slow", "retrying", "warning") orange; anything else blue

### Requirement: Countdown pie
A timed notification SHALL show its remaining time as a pie behind the badge icon that sweeps away over its duration (Short 4s, Long 10s, accessibility-adjusted) and then dismisses it. An indefinite notification SHALL have no pie and stay until dismissed or acted on.

#### Scenario: Short notification expires
- **GIVEN** a Short notification
- **WHEN** its duration passes
- **THEN** it is dismissed and the title returns

### Requirement: Auto width
A notification without an action SHALL occupy the title pill's slot between the header's side buttons; a notification with an action SHALL widen to the full header width while the side buttons scale and fade away, and they SHALL return when it ends. Notifications SHALL show one at a time. With reduced motion the swap and widening SHALL snap.

#### Scenario: Failed send with Retry
- **GIVEN** a failed send in a chat
- **WHEN** its error notification with "Retry" shows
- **THEN** it spans the full header width in red and the Back and Threads buttons are hidden until it ends
