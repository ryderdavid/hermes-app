## Why
Chat marks in the Chats list did not animate while a chat was working unless this app was the one driving the turn, and only when the chat was opened from its session id (a chat started here keeps a `draft-` key, so it missed too). Chats working from the CLI, the desktop or another device showed a tonal "Live" pill taken from `is_active`, which only means "activity in the last five minutes": idle chats said Live and working ones never moved.

## What Changes
- One source for "is this chat working": the app's own chats (matched by controller key and by session id) merged with the gateway's `session.active_list` (`working` and `starting` mean working; `waiting` means a pending approval or question, shown as Needs you). Read every 4 s while a screen that shows it is visible.
- Chats list: the mark animates and the solid Live pill shows for every working chat; Needs you shows for waiting ones. When the gateway answers, an idle chat no longer shows Live, and the Active filter keeps only working and waiting chats. Without an answer (an old gateway, or no socket) the old five-minute rule stays.
- Chat header: the mark animates when the gateway says the chat is working, even if this app did not start the turn.

## Impact
- `data/workspace/LiveSessions.kt` (new), `Workspace.kt`, `ui/chats/ChatsScreen.kt`, `ui/chat/ChatScreen.kt`.
- New socket read: `session.active_list` (stock, read-only).
