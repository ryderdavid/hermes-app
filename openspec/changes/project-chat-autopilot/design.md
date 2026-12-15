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

## Calls made while building (card t_98ef2a7c)
- Which board counts as the project's: only a board scoped to the project or whose default folder is the project's folder (ProjectKanbanBoard steps 1-2); the active-board fallback does not show the pill - a worker there would not work in the project.
- Where the chat → card link lives: on the phone (SharedPreferences, by server and session id), like branch links - stock Hermes has no field for it, and the session id is known right after the new chat binds.
- Pill availability: only once the new chat has its session id - the link and the rename need it.
- Workspace kind: not sent; the board's default applies (stock `workspace_kind=None` uses the board project's worktree when scoped).
- Assignee: not sent; the board's default assignee applies.
- How the chat shows steering notes: the request and later notes are shown as the owner's messages from the stored link; the card's own comments stay on the card screen.
- How the steps advance: from the worker's heartbeat notes and run summaries (keywords for spec, bead, build/test, offer); steps never go backwards.
- Calls in Ready to test: `metadata.calls` from the worker's completion, else the `Calls:` tail of its summary.
- Stop: ends the active run and parks the card `blocked` with a fixed reason, so the chat tells a stop from a question; a reply resumes it (comment, then `ready`).
- Send back: refuses the waiting offer, comments "Sent back after testing: ...", and re-opens the card (`ready`).
- Needs you only for an offer still waiting and for `needs_input`; other blocks (failed checks) show their reason in the chat without Needs you, as the spec names only those two.
- Polling: every 15 s while the app is in front, only cards not finished (done, stopped, or an answered offer).
