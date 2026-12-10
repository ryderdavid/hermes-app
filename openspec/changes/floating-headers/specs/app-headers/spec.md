## ADDED Requirements

### Requirement: Headers never leave the screen and content scrolls under them
Every page's header SHALL stay on screen while its content scrolls, and the content SHALL scroll underneath the header behind a fade rather than stopping at a solid bar.

#### Scenario: Scrolling a list
- **WHEN** the user scrolls any list down
- **THEN** the header stays in place and rows pass underneath it, fading out before they reach the header's text

### Requirement: Nav-tab pages use a full-width bar with a soft edge
Home, Chats, Projects and More SHALL show a full-width bar with the page title, optional subtitle and actions. Behind the bar's text the background SHALL be solid; below it, a short fade (about 12dp, starting at 45% surface in light theme and 30% in dark theme) SHALL let rows show as they pass under. There SHALL be no blur.

#### Scenario: Chats tab scrolled
- **WHEN** the Chats list is scrolled so rows are under the bar
- **THEN** the title and subtitle stay fully readable and rows fade out just below the bar

### Requirement: The bottom navigation bar lets content scroll under it
On compact widths the bottom navigation bar SHALL have a transparent container over the same soft edge, mirrored, and lists SHALL be padded so their last item can scroll clear of it.

#### Scenario: End of the Chats list
- **WHEN** the user scrolls to the end of the Chats list
- **THEN** rows fade out as they pass under the navigation bar, and the last row and the FAB sit clear of it

### Requirement: Detail pages fold the title into a floating lead pill
Pushed pages SHALL show the back button and the title in one floating pill at the leading edge and their actions in a second pill. At the top of the content the title SHALL be a large headline that folds into the lead pill as the content scrolls, at 14sp so more of it fits. Form pages SHALL keep the title in the pill.

#### Scenario: Scrolling a settings page
- **WHEN** the user scrolls a settings page down from the top
- **THEN** the large title shrinks into the pill beside the back button, and scrolling back to the top unfolds it

### Requirement: The chat header shows folder, model and context
The chat header SHALL show the chat name on line 1 and, on line 2, the working folder (when the chat belongs to a project), the selected model and the context left. While a turn runs, "Working" with the elapsed time SHALL replace the folder. While the connection is reconnecting or lost, the coloured word "Reconnecting" (warning colour) or "Disconnected" (error colour), with no dot, SHALL replace the model and context. When space runs short the folder SHALL shorten first, then the model drop; the status and context SHALL always show.

#### Scenario: A project chat at rest
- **WHEN** the user opens a chat in the hermes-compose project using Opus 5.5 with 34% of context used
- **THEN** line 2 reads "hermes-compose · Opus 5.5 · 66% left"

#### Scenario: Connection lost
- **WHEN** the socket is reconnecting
- **THEN** line 2 starts with "Reconnecting" in the warning colour and the chat mark turns the warning colour

### Requirement: The chat mark is the chat menu button
The chat header's trailing control SHALL be the chat's mark: a Material Expressive shape and container tone picked from the chat's id (the same for that chat everywhere), holding an icon for the chat's topic or a chat bubble. Tapping it, or the title pill, SHALL open a menu with the chat's details and New chat, Rename, Refresh, Share transcript and Insert file. While a turn runs the shape SHALL morph; while reconnecting it SHALL use the warning colour and pulse; when disconnected it SHALL be an error-coloured circle held still. With reduced motion it SHALL not move.

#### Scenario: Opening the chat menu
- **WHEN** the user taps the chat mark
- **THEN** a menu opens below the header listing the folder, model, context and the chat actions

### Requirement: The navigation buttons sit on the app's footer
The system navigation area SHALL have no system scrim; it SHALL show the app's own footer or surface in the current theme.

#### Scenario: 3-button navigation in dark theme
- **WHEN** the phone uses 3-button navigation and the app is dark
- **THEN** the buttons sit on the same dark surface as the app's footer, with no grey band
