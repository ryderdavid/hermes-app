## Why

A chat only shows Needs you while a turn is blocked on a clarify or approval prompt. When the agent finishes a turn by asking a plain-text question ("Which detection should I build...?"), the chat goes idle with a timestamp, and the owner has no way to find every chat that is waiting on an answer.

## What Changes

- A chat whose last finished agent reply ends with a question shows the Needs you state in the Chats list (solid amber mark + tonal Needs you pill), the same as a pending clarify/approval today. This works for chats run from any surface (app, CLI, Telegram, cron, Kanban workers), including turns that end while the phone is off.
- The Chats filter row gains a **Needs you** filter chip (second, after All) with an amber count. When it is selected, the list shows only chats that are waiting on the owner, including ones not yet paged in. Each row's second line shows the question that was asked. When nothing is waiting, the empty state reads "Nothing needs you".
- The flag clears when the owner (or anyone) sends a new message in the chat, or when the owner picks **Mark as handled** from the row's long-press menu. Opening the chat does not clear it.
- Home's Needs you section and the Home nav badge also count these chats.
- A reply push whose text ends with a question goes to the **Needs you** notification channel instead of **Replies**.
- New owner plugin **needs-you** (in `~/Code/HomeAgentic/hermes-needs-you`, installed with dev-loop). It records question replies per session from stock plugin hooks and serves them at `/api/plugins/needs-you/`. Stock Hermes and the official mobile connector plugin are not changed.

## Capabilities

### New Capabilities
- `chat-needs-you`: which chats count as waiting on the owner (pending prompts, gateway `waiting`, finished replies ending in a question), how the Chats list shows and filters them, how the state clears, and which notification channel a question reply uses.

### Modified Capabilities
None. `live-session-status` keeps its gateway `waiting` scenario unchanged; this change adds a new source of Needs you without changing that requirement.

## Impact

- App: `ui/chats/ChatsScreen.kt` (filter chip, row second line, menu action, empty state), `data/workspace/Workspace.kt` (merged needs-you set), new `data/needsyou/` client and question detector, `ui/home/HomeScreen.kt` and `ui/shell/MainShell.kt` (counts), `data/push/PushRouting.kt` (channel choice).
- New plugin repo `hermes-needs-you` (Python): `post_llm_call` and turn-start hooks, small JSON store, dashboard routes `GET /sessions` and `POST /sessions/{id}/handled`.
- Without the plugin installed, the app behaves as today (the feature hides the question source; the chip still filters prompt/`waiting` chats).
