## Context
`ProjectScreen` lists the chats of `projects.project_sessions` (rows carry `source`, `pinned`, `archived`, `cwd`, `project_id`). That call already drops archived chats and the `cron`/`kanban`/`oneshot` sources (`_PROJECT_TREE_EXCLUDED_SOURCES`). It also reads only the newest `session_limit` sessions across every project before grouping them.

## Decisions
- Pure selection logic lives in `data/projects/ProjectChatCleanup.kt` (`isAutomated`, `visibleProjectChats`, `cleanupCandidates`, `belongsToProject`), with unit tests.
- Archive and restore: `GatewayApi.setArchived(id, archived)` sends `PATCH api/sessions/{id}` `{"archived": bool}`.
- Archived and automated chats for one project come from dashboard `GET sessions` (`archived=only`, or `sources=kanban,oneshot,cron`, the 100 most recent), filtered to the project on the client by `project_id`, or, with no `project_id`, by `cwd` under the project's primary path. No server-side `cwd_prefix`: chats assigned by project id often run in the home folder.
- Running means `Session.isActive()` or the live activity says the chat is working.

## Calls made on autopilot
- Does the project list already hide archived chats?: yes on the gateway (include_archived=False). The app adds its own filter anyway - so the list doesn't depend on the gateway.
- Which sources count as automated?: kanban, oneshot and cron - the gateway's own project-tree exclusion list, minus messaging platforms.
- Where "Show automated" gets its chats: dashboard `GET sessions?sources=...`, filtered on the client - the project tree never returns them, and `cwd_prefix` would drop chats assigned by project id.
- Where Archive goes: in the chat menu above Delete, in both the project list and the Chats tab - the request says "on a chat", and both screens use the same row.
- Archive confirmation: none, Undo snackbar instead - the request says archive is primary and reversible.
- Clean up entry point: an overflow (more) menu in the project top bar - it's the request's "menu item", and the top bar already holds two icons.
- What Clean up considers: the chats the list shows now (automated ones too, when shown) - preview and action then match what the owner sees.
- Chats with no known activity time: never selected by Clean up - "idle" can't be proven for them.
- Bulk Undo: restores every chat that one Clean up archived - same Undo as for a single archive.
- Project session window: 500 for the project page (other callers stay at 50) - with 50, chats idle over 14 days rarely load at all.
- Restore control: a visible restore icon on archived rows, plus Restore in the menu - easy to find on a phone.
- Show automated persistence: per screen visit (rememberSaveable), default off - the request says hidden by default.
