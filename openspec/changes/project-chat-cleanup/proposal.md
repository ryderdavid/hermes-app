## Why
A project's chat list keeps growing. The owner asked for a programmatic way to tidy it. Most of the clutter on the server is background work: Kanban workers and one-shot runs. The rest is old chats nobody returns to.

## What Changes
- **Archive a chat.** The chat menu gets Archive above Delete. Archive is the main action: it takes effect at once, with no confirmation, and a snackbar offers Undo. Delete keeps its confirmation.
- **Clean up.** The project page's overflow menu gets "Clean up". A preview reads "Archive N chats idle more than 14 days?" and gives the count; confirming archives them in bulk, with Undo. Pinned and running chats are skipped.
- **Archived chip.** The project's chat section gets an "Archived" filter chip. It lists the project's archived chats, each with a Restore action.
- **Automated chats hidden.** Kanban-worker, one-shot and cron chats (by session `source`) are hidden from the project list by default. A "Show automated" chip shows them.
- The project list loads the project's chats from the last 500 active sessions, not the last 50, so Clean up can see old chats.

## Impact
- App only. It uses stock gateway routes: `PATCH /api/sessions/{id}` with `archived`, and dashboard `GET /api/sessions` with `archived`, `sources` and `cwd_prefix`. No gateway change.
- The gateway's `projects.project_sessions` already leaves out archived chats and the kanban/oneshot/cron sources. The app filters them too, so the behaviour doesn't depend on the gateway.
