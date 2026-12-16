## Context

Before this change there were two counts. `MainShell` badged Home with `needsYou.count` (distinct chats from `mergeNeedsYou`). `HomeScreen` titled its section with `attention.size + sum(worker needsYouCount) + offers + (pending ? 1 : 0) + questionChats.size` and listed rows from separate filters.

## Decisions

- **One summary, rows and count together.** `needsYouSummary(chats, workers, offers, pending)` returns a `NeedsYouSummary` holding the rows (chats, worker chats not already listed, offers, the pending card) and `count`. Home draws the section from it and the shell badge reads `count`, so the number always equals the rows listed.
- **Chats once each.** `mergeNeedsYou` already deduplicates chats by session id (or key for a draft). It now keeps that ordered list (`NeedsYouState.chats`) with the chat key, session id and reason. Home draws one row per entry: the request cards when this phone holds the request, the autopilot line for an autopilot chat, the question for a question reply, and "Waiting for your answer" for a gateway-waiting chat.
- **Workers once per chat, never twice.** A chat whose workers have questions is one row ("A worker has a question" / "N workers have questions"). It is left out when the chat is already listed as a chat row.
- **Pending build rule.** `PendingCardState.needsOwner` is true for Waiting, Failed and Installed, false for Building and Ready. The card shows in every state; only the count follows the rule.
- **Worker questions as a flow.** `Workspace.workerQuestions` combines each open chat's threads controller state (`WorkspaceThreads.forChat`, the same controllers Home created before) with the chat's session id, mapped to distinct values so streaming does not recompute it.
- **Testable section.** The section body is a stateless `NeedsYouSection(summary, ...)` with slots for each row kind, and the shell's tab icon is `HomeTabIcon`-style `TabIcon(destination, selected, badge)`; Robolectric tests drive both from one summary.

## Calls made on autopilot

- Count unit for workers: one per listed chat row, not per worker - the owner asked that the count equal the rows listed.
- Gateway-waiting chats with no request on this phone: list them with a "Waiting for your answer" row rather than drop them from the badge - the badge counts them today and must equal the rows.
- A chat both needing the owner and with a worker question: one row (the chat's) - no double count.
- Header count shown from 1 instead of from 2 - the acceptance test expects "1" on the header.
- Section row order kept as before (autopilot, pending build, offers, workers, questions, requests), with gateway-waiting rows after questions - least visual change.

## Old header error

The old header overcounted by one for each extra pending request in a chat (each request counted, one row), by one for an autopilot chat that also had a request (counted twice), and by N-1 for a chat with N worker questions (one row). Gateway-waiting chats without a request here were in the tab badge but not listed.
