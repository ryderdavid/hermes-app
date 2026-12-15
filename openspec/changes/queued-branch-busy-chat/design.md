## Context
`ChatController.branch(item)` sends stock's `session.mutate branch` with `through_message_id`, or with no cut when the item is the chat's last finished reply ("whole chat"). While a turn runs, the Branch action is hidden, because stock refuses. The busy signal the header already uses is `state.running || liveActivity.isWorking(sessionId)`.

## Decisions
- **State machine is pure** (`data/chat/PendingBranch.kt`): `PendingBranch.request/idle/refused/succeeded/cancel` return the next state plus an action (`Fire(pin)` or `Fail(message)`), so the acceptance cases are unit tests with no coroutines.
- **Pinned cut is explicit.** A queued branch must not use the "whole chat" shortcut: by the time it fires, the chat has a newer reply. `branchCutoff(..., pinned = true)` always cuts through the pinned reply's row (reading saved history when the reply streamed in this session and has no row id yet).
- **Idle edge drives firing.** The screen watches `busy`; when it is false and a branch is waiting, it fires. A refused attempt waits a short settle delay (1.5 s) before the retry fires on idle, since the chat may already be idle when the refusal arrives.

## Calls made on autopilot
- Where the pending state lives: chat screen state (`remember`) driven by the pure machine - leaving the chat cancels the queued branch, so a new chat never opens over another screen.
- Which replies can queue a branch: only the last finished reply while running - the owner's words say "from last turn" and older replies are already pinned by their row and branch the same way.
- What counts as idle: `!state.running && !liveActivity.isWorking(sessionId)` - the existing live-status signal the header uses.
- Which failures retry: any failure of a queued branch - stock's refusals are plain errors with no stable code to tell them apart.
- When the retry fires: on idle after a 1.5 s settle - a refusal can arrive while the app already sees idle, so waiting for a fresh busy->idle edge could hang forever.
- Pending indicator: a row under the pinned reply ("Branches when this turn finishes" + Cancel) using the existing reply-footer styling - smallest change, no new screen; no mock board, autopilot asks no design questions.
- Immediate (idle) branch failures: shown at once with no retry - "Branching an idle chat works as today".
- Pin identity across a history reload: follow the newest finished reply with the pinned text when its live key is gone - resync re-keys streamed replies by stored row and the pending pill would otherwise vanish.
- Stored row ids: parse `m-<id>` keys (`storedRowId`) - found on the test phone: every pinned or non-last branch failed "not saved yet" because HistoryMapper's keys were never numeric; fixing it is required for the queued branch to work at all.
- Diagnostics: `HermesBranch` log lines for fire/refuse/success - the device check could not be read otherwise.
