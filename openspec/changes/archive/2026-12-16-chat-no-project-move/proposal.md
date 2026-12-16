## Why
A chat outside every project (stored `project_id` empty, working folder matching no project) shows its title alone in the title pill. Nothing says why, so it looks the same as a project chat whose lookup failed, and the app has no way to file the chat under a project.

## What Changes
- The title pill's second line shows a muted "No project" (folder-off icon) once the project lookup has finished and found none for a stored chat. Not while the lookup runs, not while a connection word shows.
- The chat menu's details card shows a "No project" row in place of the folder.
- The chat menu gains "Move to project…" ("Move to another project…" in a project chat) after Rename. It opens a sheet listing the active projects and "No project"; a pick is stock's `session.mutate` operation `sidebar` with `project_membership` (`assigned` + `project_id`, or `detached`), the same edit the desktop sidebar makes. A refusal shows as a header toast.
- After a move the pill re-reads the chat's project at once (folder · branch), without reopening the chat. The agent's working folder does not change.

Approved design: option "menu" on mock board chat-pill-no-project-move-to.
