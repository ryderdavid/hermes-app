## Why
The owner wants to branch a chat from its last finished reply while the chat is still working. Stock Hermes refuses `session.mutate branch` while a turn runs, holds the write lease or compression lock, or has queued messages, and it does so on purpose (compression could repoint the pinned reply; mid-turn model picks would make parent and child differ). The owner stays on stock Hermes, so the app waits instead of the gateway.

## What Changes
- While a turn runs, the last finished reply keeps its Branch action (and the Threads sheet keeps "Branch from last reply").
- Tapping it pins that reply and shows "Branches when this turn finishes" under it, with a Cancel button.
- When the chat goes idle (the app's own turn ends and live session status no longer says working), the app sends the branch cut at the pinned reply, not at the newest reply.
- If the gateway still refuses, the app tries once more on the next idle, then shows the error.
- Branching an idle chat is unchanged, except that branching an earlier (non-last) reply now works: history items are keyed `m-<id>`, which the cut never parsed, so it always failed with "This reply is not saved yet".

## Capabilities
- New: `queued-branch`

## Impact
- `data/chat/PendingBranch.kt` (new state machine), `Branching.kt` (pinned cutoff), `ChatController.branch`, `ui/chat/ChatScreen.kt`, `MessageViews.kt`, `ChatHeaderMeta.kt`.
- No gateway or wire change: the same `branch` mutation with `through_message_id`.
