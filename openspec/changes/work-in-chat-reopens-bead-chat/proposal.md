## Why

On the Project page, "Work in chat" always opens a brand new chat with "Work on bead <id>: <title>"
in the composer, even when a chat is already working on that bead. The owner wants it to jump to
the chat that is working on the bead.

## What Changes

- "Work in chat" (bead tile in the Project page Work list, and the bead detail sheet) first looks
  for the chat already working on the bead:
  1. a link saved on this phone when "Work in chat" started a chat (bead -> chat session id);
  2. else the server: `GET /api/sessions/search` for the bead id, keeping only chats whose tool
     calls actually claimed the bead (`claimedBeadIds`, the check the chat title pill already
     uses), the most recently active first;
  3. else a new chat with the prompt filled in, as today.
- The button keeps its label and shows a small spinner while the lookup runs.
- Tracked by bead `hermes-app-9ny`, Kanban card `t_22c77b54`.

## Capabilities

### New Capabilities
- `work-in-chat-resume`: "Work in chat" reopens the chat already working on a bead.

### Modified Capabilities
- None.

## Impact

- `data/chat/BeadChatLinks.kt` (new: saved links + resolver), `core/network/DashboardApi.kt`
  (search hits carry `last_active`, `source`, `archived`), `ui/projects/ProjectsScreen.kt`,
  `ui/boards/BoardSection.kt`, `ui/boards/BeadDetailSheet.kt`, `ui/navigation/Routes.kt`
  (`ChatRoute.beadId`), `ui/chat/ChatScreen.kt` (saves the link once the chat has a session id).
- No gateway change: the app already calls `/api/sessions/search` and `/api/sessions/{id}/messages`.
