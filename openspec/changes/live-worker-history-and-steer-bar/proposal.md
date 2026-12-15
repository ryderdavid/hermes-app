## Why

On 3.0.0-compose.90, Watch live on a running card (t_e5a5d150) showed only one empty "thinking"
bubble. The screen binds the worker's gateway session and waits for streaming events, but a Kanban
worker runs in its own process, so its deltas never reach the phone's stream. The worker's messages
are in the gateway store and served by `GET /api/sessions/{id}/messages`, which the screen never
read. The Steer bar also did not match the app's composer: its field and button had different
heights, and the button was an outlined text pill.

## What Changes

- On open, the Live Worker Thread loads the worker session's stored history (the same history
  source and `HistoryMapper` a chat uses) and shows assistant text and tool cards, oldest first,
  scrolled to the end.
- While the card runs, the screen reloads that history every few seconds; streamed events that do
  arrive still show. A reload never duplicates an item the stream already showed (tool cards by
  tool call id, assistant text by its text). When the card ends, it loads once more and stops.
- The empty state appears only when the session really has no messages; while the first load is
  in flight it reads "Loading worker activity…".
- The Steer bar takes the composer's look: one floating rounded pill (the composer's surface,
  shape, border and shadow) with the field and a round 44 dp send button on one line. The
  "Mid-turn steer · injects after next tool call" hint stays above it.

## Capabilities

### Modified Capabilities
- `kanban-live-worker-thread`: the thread is built from stored session history plus the live
  stream; the Steer composer matches the chat composer.

## Impact

- `data/kanban/KanbanWorkerThreadController.kt`: history load, poll while running, merge with live
  items.
- `ui/boards/KanbanWorkerThreadScreen.kt`: history source wiring, empty/loading state, Steer bar.
- Gateway: none (stock `GET /api/sessions/{id}/messages`).
