## Why

A blocked Kanban card shows its reason cut off after two lines and offers no way to restart it:
a comment lands on the card but nothing unblocks it. The owner asked for "some sort of clear and
obvious action to get things moving again" and picked option A from the mock review
`blocked-cards-one-clear-acti-c101ce774d7e67b7`.

## What Changes

- The card screen shows a **Blocked panel** with the full reason and one action set chosen by why
  the card stopped (stock Kanban `block_kind`):
  - `needs_input` ("Needs you"): **Resume**; with a note typed it becomes **Send & resume**, which
    posts the note as a comment, then unblocks.
  - `capability` / `transient` / untyped (the failure breaker after crashes, time-outs, spawn
    failures): **Retry**, **Retry on Opus 5.5** (model override `claude-opus-5-5`, provider
    `anthropic`) and **Close card**.
  - `dependency` (the card waits in `todo` on open parents): a link to each open parent card and no
    button; it resumes by itself.
- The card screen's top bar gets an overflow menu with **Mark done** and **Close card**.
- `KanbanSource` gains `updateTask` over the stock plugin's `PATCH /tasks/{id}` (status
  `ready` / `done` / `archived`, optional model override). No gateway change.

## Capabilities

### New Capabilities
- `kanban-blocked-card-actions`: per-reason actions that get a blocked card moving from the app.

## Impact

- `data/kanban`: `KanbanClient`/`KanbanSource` (`updateTask`), `KanbanModels` (linked cards, block
  reason), new `KanbanBlock.kt` (reason -> panel mapping), `KanbanCardController` (resume, retry,
  mark done, close).
- `ui/boards/KanbanCardScreen.kt`: Blocked panel, overflow menu.
- Gateway: none (stock `PATCH /api/plugins/kanban/tasks/{id}` and `POST …/comments`).
