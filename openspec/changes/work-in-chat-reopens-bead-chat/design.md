## Context

`ProjectScreen.workBeadInChat` navigates to `ChatRoute(projectId, prefill = "Work on bead …")`
unconditionally. The chat title pill already derives the beads a chat claimed from its tool calls
(`claimedBeadIds` in `data/chat/ChatWorkContext.kt`), reading `GET /api/sessions/{id}/messages`.
`GET /api/sessions/search` searches session ids, titles and FTS5 message content including
`tool_calls`, and returns `last_active`, `source` and `archived` per hit.

## Decisions

- **Resolver as a plain class** (`BeadChatResolver`) taking lambdas for the link store, search,
  claim read and existence check, so it is unit-tested without Android or network.
- **Saved link**: SharedPreferences keyed by `<connectionId>|<beadId>` (same pattern as
  `ProjectFavorites`), installed by `AppContainer`. Saved by `ChatScreen` once a chat opened with
  `ChatRoute.beadId` gets a session id (i.e. after the first send), and by the resolver when the
  server lookup finds a chat.
- **Server lookup**: query is the bead id in double quotes (FTS5 treats `-` as an operator in a
  bare word). Candidates sorted by `last_active` (falling back to `session_started`) newest first;
  read each one's tool calls (up to 5 pages of 200 messages, newest first) and stop at the first
  that claimed the bead, so the newest claiming chat wins with the fewest reads.
- **Spinner**: `ProjectScreen` holds `openingChatBeadId`, threaded beside `submittingBeadId`.

## Calls made on autopilot

- Should the server fallback save the link it finds?: yes - the next tap skips the search.
- Which sessions count as "a chat"?: exclude sources `kanban`, `cron`, `subagent` and archived chats - Kanban worker sessions also claim beads but are not chats the owner works in.
- Saved link to a deleted chat?: drop it on HTTP 404 from `GET /api/sessions/{id}` and keep looking; any other error keeps the link - offline must not forget links.
- Server lookup fails (offline/500)?: open a new chat as today - never leave the tap doing nothing.
- When is the link saved for a new chat?: when the chat gets a session id (first send) - an unsent draft has no session to link.
- FTS query form?: the bead id in double quotes - a bare `hermes-app-9ny` is an FTS5 syntax error.
- How many history pages to scan per candidate?: up to 5 x 200 messages - matches the title pill's older-history read.
- Spinner placement?: replaces the button icon, label unchanged - same as "Hand to a worker".
