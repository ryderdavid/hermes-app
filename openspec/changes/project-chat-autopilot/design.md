## Context
- "Needs you" today comes only from a pending gateway prompt or `session.active_list` waiting (`ui/chats/ChatsScreen.kt` SessionRow: `activity.isWaiting` / `workspace.attention`).
- `KanbanSource.createTask` (`data/kanban/KanbanClient.kt`) sends only title/body/assignee/priority/parents. Stock `CreateTaskBody` (`plugins/kanban/dashboard/plugin_api.py`) also accepts `goal_mode`, `goal_max_turns`, `skills`, `workspace_kind`.
- The composer already has a toggle pill (`VisualModePill` in `ui/chat/Composer.kt`). Worker threads (`KanbanWorkerThreadScreen`), card steer comments, and dev-loop build offers (`ui/devloop/OfferCards.kt`) already exist.

## Approaches
1. **Autopilot card from the app** (picked). Send creates a goal_mode card with pinned skills. The judge loop keeps the worker going, and the app reuses the worker thread, comments and offer cards. Costs: the chat has to know its card (local link chat → card id).
2. Autopilot as a chat mode: the agent in the chat is told to skip the go/no-go questions. It's cheaper, but it ties up the chat session, there's no board visibility, and a stop mid-run loses the work. Rejected.
3. A gateway plugin that intercepts the first message. It hides the routing from the app and adds a plugin to maintain. Rejected: the app already speaks the Kanban REST API.

## Decisions
- The worker makes small design calls itself and lists them in the spec and in its handoff summary (owner's pick). It blocks `needs_input` only when it can't settle the answer from the request or the repo.
- The pill shows only in a project chat with a Kanban board, before the first message. It's off by default for each new chat (calls made for the owner; the mock asks only about placement).
- Card: title from the request's first line, body = the owner's words plus an autopilot preamble (run the full process, don't ask permission, finish by offering a test build). It sets `goal_mode=true` and `skills=[superpowers:brainstorming, openspec:openspec-propose, dev-loop:app-worker]`, uses the board's default workspace, and gets an assignee from the board default.
- The chat stores `kanbanTasks` (existing `ChatViewModel.setKanbanTasks`), so the work-context pill and beads resolve as they do today.
- Return signals: a card in `review`/offer or `blocked` + `needs_input` marks the chat Needs you through `workspace.attention`.

## Settled on the mock board (round 1)
- Switch placement: composer pill (option A). All other recommendations approved as mocked.
- Hide the composer microphone button for now, everywhere (chat and Home composers), to give the pills room. The owner has a different plan for voice; keep the voice code, just don't render the button.
