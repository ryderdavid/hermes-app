## Context

Stock Hermes Kanban (`plugins/kanban/dashboard/plugin_api.py`) already exposes everything needed:

- `PATCH /tasks/{id}` with `status: "ready"` on a `blocked` card calls `unblock_task` (re-gated on
  parents; resets the failure counter). `status: "done"` calls `complete_task(force=True)`;
  `status: "archived"` calls `archive_task`.
- The same PATCH accepts `model_override` + `provider_override`; it applies the status first and
  the override second, and the override takes effect on the next dispatch. So "Retry on Opus 5.5"
  is one PATCH: `{status: "ready", model_override: "claude-opus-5-5", provider_override: "anthropic"}`.
  A refused unblock (409) leaves the override unset.
- `POST /tasks/{id}/comments` posts a comment.

`block_task` routes `dependency` to `todo` (never `blocked`), keeps `block_kind` across unblocks,
and the failure breaker parks crashed / timed-out / spawn-failed cards `blocked` with
`block_kind = null` and `last_failure_error` set.

## Decisions

- **Reason -> panel mapping lives in one pure function** (`blockedPanelOf(detail)`), unit tested.
  - `status == "blocked"` and `block_kind == "needs_input"` -> Needs you: Resume.
  - `status == "blocked"` and any other kind (`capability`, `transient`, null) -> Failed: Retry,
    Retry on Opus 5.5, Close card. A blocked `dependency` card with no open parent is treated as
    Needs you (the kernel itself re-kinds that case to `needs_input`).
  - `status == "todo"`, `block_kind == "dependency"` and at least one open parent -> Waiting: links
    to the open parents, no button.
  - anything else -> no panel.
- **Reason text**: the newest `blocked`/`dependency_wait` event's `reason`, else the latest run
  summary, else `last_failure_error`, else the newest run's error. Shown in full (no line cap).
- **Send & resume order**: comment first, unblock only if the comment posted, so the worker that
  picks the card up always sees the note. A failed comment leaves the card blocked and shows an
  error.
- **Close card = archive** (`status: "archived"`), the stock "remove from the board" action; it
  asks for confirmation. Mark done (`status: "done"`) also asks, since it releases child cards.
- **Overflow menu** items are hidden for cards already `done`/`archived`.

## Device check

The debug build was installed, launched and confirmed running on RFCX40K712T. The live
"blocked card -> Resume" step could not be done on the phone:

- the phone's Stock connection has no desktop gateway URL, so Projects (the way to reach a
  board's card screen) is empty there;
- the only blocked card on any board is the owner's real `needs_input` card (t_da33dcb0);
  resuming it would start a real worker that publishes pre-releases;
- a Kanban worker may not block another card, so no scratch blocked card could be made
  (a scratch card, t_8f2e1941, is left `ready` on the `default` board under a non-existent
  profile so it never runs; close it from the new overflow menu).

Covered instead by unit tests (mapping, Send & resume ordering, PATCH bodies), Compose tap tests
for every panel button, and light/dark Robolectric renders of the three panels.

## Calls made on autopilot

- Which route unblocks: `PATCH /tasks/{id}` `{status: "ready"}` - it is the stock dashboard's own unblock path (`_drag_to` -> `unblock_task`).
- Does retry-with-model need a new route: no, the same PATCH carries `model_override`/`provider_override` - stock route already exists, so Retry on Opus 5.5 is implemented.
- What "Close card" does: archive (`status: "archived"`) - stock Kanban's way to take a card off the board; delete would lose history.
- Where crashed / timed-out cards land: the Failed group, keyed on `block_kind` null - that is how the failure breaker parks them.
- How the dependency case is detected: `todo` + `block_kind == "dependency"` + an open parent - `block_task` routes dependency blocks to `todo`, not `blocked`.
- Send & resume ordering on comment failure: do not unblock - the owner's note must reach the worker before it restarts.
- Confirmation dialogs: Close card and Mark done confirm; Resume / Retry do not - only the first two are hard to undo.
- Where the panel sits: its own card directly under the status panel, replacing the two-line reason there - keeps the existing card layout and puts the action first.
- Plain Retry leaves an existing model override in place - the owner only asked for an explicit Opus retry, and clearing silently could change a deliberate override.
