# kanban-live-worker-thread Specification

## Purpose
A running Kanban worker session appears as a live, real-time chat thread in the app, with a Steer composer that sends mid-turn course corrections to the worker.

## Requirements

### Requirement: Resolve active worker gateway session from Kanban task events
The data layer SHALL parse `owner_admitted` events from `GET /api/plugins/kanban/tasks/{task_id}` (and live board event streams) to extract the active worker's gateway `session_id` and `run_id`, alongside latest heartbeat/activity metadata.

#### Scenario: Running task has an owner_admitted event
- **GIVEN** a Kanban task with status `running` and a current `run_id`
- **WHEN** `KanbanClient.task(board, taskId)` parses the task's `events`
- **THEN** the newest `owner_admitted` event for the current `run_id` exposes its `session_id` on `KanbanTaskDetail`
- **AND** when no `owner_admitted` event exists for the current run, `activeSessionId` is `null` without failing parsing

### Requirement: Running Kanban cards surface live activity and Watch Live affordance
On the Kanban board screen, cards in the `InProgress` (`running`) column SHALL display a pulsing live status badge with elapsed runtime, assignee chip, latest tool/heartbeat activity preview, and a `Watch Live` pill button.

#### Scenario: User taps a running Kanban card
- **GIVEN** an in-progress card is displayed on the Kanban board
- **WHEN** the user taps the card body
- **THEN** the app navigates to the Task Detail screen (`KanbanCardScreen`)
- **WHEN** the user taps the `Watch Live` pill on the card
- **THEN** the app navigates directly to the Live Worker Thread screen for that card's active `session_id`

### Requirement: Task Detail displays a Live Worker tonal banner
When viewing a `running` task on `KanbanCardScreen`, the screen SHALL render a Material 3 Expressive rounded tonal Live Worker banner (`16dp`–`18dp` radius, no left border stripes, Material/SVG icons only) above the specification and event timeline.

#### Scenario: User opens Task Detail for a running task
- **GIVEN** a task is in `running` status
- **WHEN** `KanbanCardScreen` renders
- **THEN** the Live Worker banner displays the live status badge, elapsed time, assignee, current activity line, a primary `Open Live Thread` pill button, and a tonal danger `Stop` button
- **WHEN** the user taps `Open Live Thread`
- **THEN** the app opens the Live Worker Thread screen for the task's active `session_id`
- **WHEN** the user taps `Stop` and confirms
- **THEN** the app calls `KanbanSource.terminateRun(board, runId, reason)`

### Requirement: Live Worker Thread streams the worker's gateway session
The Live Worker Thread screen SHALL show the worker's gateway session as a chat transcript: on open it SHALL load the session's stored history (`GET /api/sessions/{id}/messages`, mapped the same way a chat's history is) and show it oldest first, scrolled to the end; while the card is running it SHALL reload that history every few seconds and also show any events that stream live on the bound session, without showing the same item twice. The transcript SHALL be drawn with the chat's own views and list layout (assistant replies without a card, the person's bubbles, tool groups, notices, the chat's working line, spacing, width and density), so it is indistinguishable from a chat apart from the header and the steer hint.

#### Scenario: Worker is actively executing tools
- **GIVEN** the user opens the Live Worker Thread for a running Kanban task
- **WHEN** the worker emits assistant text and tool calls on its gateway session
- **THEN** the thread streams messages and tool-call cards live, drawn by the same views as a normal chat
- **AND** the top bar uses the Material 3 Expressive symmetrical circular button layout (Back on left, centered live Title Pill with pulsing dot and assignee/task id, Stop/Terminate circular button on right)

#### Scenario: Worker was running before the screen opened
- **GIVEN** a running worker whose session already has stored messages
- **WHEN** the user opens the Live Worker Thread
- **THEN** the thread shows the stored messages and tool cards, oldest first, scrolled to the end
- **AND** while the card runs the thread reloads the history every few seconds and shows new messages
- **WHEN** the card leaves `running`
- **THEN** the thread loads the history once more and stops reloading

#### Scenario: A streamed item and a reload carry the same item
- **GIVEN** a tool call, reply or steer already shown from the live stream
- **WHEN** a history reload contains the same tool call id, or the same reply or steer text
- **THEN** the thread shows it once

#### Scenario: No empty bubble
- **WHEN** a reply has started but has no text yet
- **THEN** no bubble or card is drawn for it
- **AND** while the worker runs and no reply text is streaming, the chat's working line shows at the end of the thread, with the status line when there is one

### Requirement: Steer composer replaces the normal chat compose box
While the worker run is active, the bottom of the Live Worker Thread screen SHALL display the chat's composer as the Steer composer (same field, round send button, height, background and folding as in a chat, without the model pill or attachments), with the hint `Mid-turn steer · injects after next tool call` above it, routing submissions to mid-turn steering (`session.steer` / run steer endpoint) without interrupting the worker.

#### Scenario: User sends a mid-turn steer
- **GIVEN** the Live Worker Thread is open for a running worker
- **WHEN** the user enters guidance in the Steer composer and taps the round send button
- **THEN** the app dispatches the steer text to `session.steer` (or the API server run steer endpoint)
- **AND** the steer appears in the thread the way a chat shows a message sent mid-turn (the person's bubble)
- **AND** displays a Floating Tonal Pill Snackbar (`24dp` radius) reading `Steer queued — applies after next tool call`
- **AND** if the worker run has ended (`done`, `review`, `blocked`, or terminated), the Steer composer is disabled and displays the terminal run state
