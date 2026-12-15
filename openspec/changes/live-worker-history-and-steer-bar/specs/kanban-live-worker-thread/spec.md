## MODIFIED Requirements

### Requirement: Live Worker Thread streams the worker's gateway session
The Live Worker Thread screen SHALL show the worker's gateway session as a thread: on open it SHALL load the session's stored history (`GET /api/sessions/{id}/messages`, mapped the same way a chat's history is) and render assistant messages and tool-call cards oldest first, scrolled to the end. While the card is running it SHALL reload that history every few seconds and also render any events that stream live, without showing the same item twice. Queued steer bubbles SHALL appear in the thread.

#### Scenario: Worker is actively executing tools
- **GIVEN** the user opens the Live Worker Thread for a running Kanban task
- **WHEN** the worker emits assistant text and tool calls on its gateway session
- **THEN** the thread streams messages and tool-call cards live in the same visual language as normal chat threads
- **AND** the top bar uses the Material 3 Expressive symmetrical circular button layout (Back on left, centered live Title Pill with pulsing dot and assignee/task id, Stop/Terminate circular button on right)

#### Scenario: Worker runs in another process
- **GIVEN** a running worker whose events do not reach the app's stream
- **WHEN** the user opens the Live Worker Thread
- **THEN** the thread shows the session's stored assistant text and tool cards, oldest first, scrolled to the end
- **AND** while the card runs the thread reloads the history every few seconds and shows new messages
- **WHEN** the card leaves `running`
- **THEN** the thread loads the history once more and stops reloading

#### Scenario: A streamed item and a reload carry the same item
- **GIVEN** a tool call or assistant message already shown from the live stream
- **WHEN** a history reload contains the same tool call id or the same assistant text
- **THEN** the thread shows it once

#### Scenario: Session has no messages yet
- **WHEN** the first history load is still in flight
- **THEN** the thread reads `Loading worker activity…`
- **AND** the empty state appears only after a load returned no messages

### Requirement: Steer composer replaces the normal chat compose box
While the worker run is active, the bottom of the Live Worker Thread screen SHALL display an amber-accented Steer composer instead of a normal chat compose box, routing submissions to mid-turn steering (`session.steer` / run steer endpoint) without interrupting the worker. The Steer composer SHALL use the chat composer's look: one floating rounded pill (the composer's surface color, `extraLarge` shape, border and shadow) holding the text field and a round icon-only send button of the composer's size on one line, vertically centered, with the hint `Mid-turn steer · injects after next tool call` above it.

#### Scenario: User sends a mid-turn steer
- **GIVEN** the Live Worker Thread is open for a running worker
- **WHEN** the user enters guidance in the Steer composer and taps the round send button
- **THEN** the app dispatches the steer text to `session.steer` (or the API server run steer endpoint)
- **AND** appends a right-aligned amber `Steer queued` bubble to the thread
- **AND** displays a Floating Tonal Pill Snackbar (`24dp` radius) reading `Steer queued — applies after next tool call`
- **AND** if the worker run has ended (`done`, `review`, `blocked`, or terminated), the Steer composer is disabled and displays the terminal run state

#### Scenario: Steer composer matches the chat composer
- **WHEN** the Steer composer renders
- **THEN** the field and the send button sit in one floating pill of the composer's shape, with the button round, icon-only and vertically centered on the field
