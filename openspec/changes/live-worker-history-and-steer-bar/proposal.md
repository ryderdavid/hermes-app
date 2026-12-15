## Why

On 3.0.0-compose.90, Watch live on a running card (t_e5a5d150) showed only one empty "thinking"
bubble. The screen binds the worker's gateway session and shows what streams after that, but it
never loaded the session's history, so everything the worker did before the screen opened was
missing. Those messages are in the gateway store and served by `GET /api/sessions/{id}/messages`.

The owner also found the whole view "looks terrible and off": it hand-rolled its own widgets
(assistant text in grey rounded cards, a bare loading indicator inside an empty card, tool rows
floating between them) and a Steer bar whose field and button did not line up. It should look
exactly like a normal chat transcript.

## What Changes

- On open, the Live Worker Thread loads the worker session's stored history (the chat's history
  source and `HistoryMapper`) and shows it oldest first, scrolled to the end. While the card runs it
  reloads every few seconds; live events still stream in. A reload never repeats an item the stream
  already showed (tool calls by id, replies and steers by text). When the card ends it loads once
  more and stops.
- The transcript is held as the chat's `TranscriptItem` and drawn with the chat's own views
  (`AssistantMessage`, `UserMessage`, `ToolGroup`, `NoticeRow`, the working line), with the chat's
  list layout: same spacing, width, density settings, newest at the bottom, bottom fade.
- No empty bubble: a reply with no text is not drawn. While the worker runs and no reply text is
  streaming, the chat's working line shows at the end (with the status line when there is one).
- A steer shows the way the chat shows a message sent mid-turn: the person's own bubble.
- The Steer bar is the chat's `Composer` (same field, round send button, height and background,
  folding to the one-line pill), without the model pill or attachments, with the hint
  "Mid-turn steer · injects after next tool call" above it. `Composer` gains `showModelPill`.

## Capabilities

### Modified Capabilities
- `kanban-live-worker-thread`: the thread is the worker session's stored history plus the live
  stream, drawn as a chat transcript; the Steer composer is the chat composer.

## Impact

- `data/kanban/KanbanWorkerThreadController.kt`: `TranscriptItem` state, history load and poll,
  merge with live items, chat-style event reducer. `WorkerThreadItem` is removed.
- `ui/boards/KanbanWorkerThreadScreen.kt`: chat transcript views and layout, `Composer` as the
  Steer bar.
- `ui/chat/Composer.kt` (`showModelPill`), `ui/chat/ChatScreen.kt` (`WorkingLine` made internal).
- Gateway: none (stock `GET /api/sessions/{id}/messages`).
