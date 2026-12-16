## Context
The pill's folder comes from `Workspace.projectPathFor`, an index built from `projects.project_sessions`. A null answer meant both "no project" and "lookup failed / gateway has no projects".

## Decisions
- `Workspace.projectLookup` returns `Found(id, path)`, `None` (stored chat, lookup complete, no project) or `Unknown` (no socket, no projects family, a failed read, or a draft). Only `None` shows "No project".
- The move goes through `SocketChatTransport.mutate` (fenced on revision/generation, receipt adopted), so the open chat's fences stay current. Transports without a socket do not offer the item.
- After success the workspace index is updated for that session (assigned → the project, detached → dropped so the next read asks the gateway) and the chat's lookup runs again without passing through "pending", so the pill does not flash.
- The sheet lists `projects.list` minus archived ones. Stock projects carry an optional `color`; the row uses it when it parses, else the theme's secondary container with the project's initial.
