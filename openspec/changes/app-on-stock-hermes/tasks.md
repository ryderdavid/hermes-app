# Tasks

Epic: `hermes-agent-i48d`. Each section names its bead. Close a bead with
`--reason="... spec: app-on-stock-hermes"`.

## 0. Done before this change (2026-12-13)

- [x] 0.1 Stock Hermes v1.0.3 at `~/.hermes`; fork home archived; fork services unloaded and disabled.
- [x] 0.2 Stock gateway service on the tailnet (`:9120`), password and session-token sign-in, API server on 8443.
- [x] 0.3 Google AI Ultra sign-in; default model `gemini-4-hydrogen`, low reasoning.
- [x] 0.4 Release signing moved to the standalone `apk-sign` tool; release build signs through it.
- [x] 0.5 App: accept the suffixed session cookie; return every sign-in cookie; no `route` without triage.

## 1. Chat works (`hermes-agent-i48d.1`)

- [x] 1.1 Replay the app's send sequence over the socket; find the field behind `invalid_params`. (Missing `submission_id`; `inline_images` on resume.)
- [x] 1.2 Fix it in the app; unit test for the case.
- [x] 1.3 On the Mac: a turn completes and the session resumes. Then a device build, tagged. (A35, dev 16.)

## 2. Contract check (`hermes-agent-i48d.2`)

- [x] 2.1 Script: list every method and parameter the app sends.
- [x] 2.2 Compare with stock's contract models; report missing methods and rejected keys.
- [x] 2.3 Fail on an ungated mismatch; document how to run it (and to rerun after a stock update).

## 3. Hide what stock cannot serve (`hermes-agent-i48d.3`)

- [x] 3.1 Capability gate from `client.capabilities` and the plugin list.
- [x] 3.2 Gate self-build, scope decisions, key testing and assist entry points.
- [x] 3.3 "Unknown method" turns a feature off for that server; no error shown.
- [x] 3.4 Contract check passes with the gates in place.

## 4. Session-token sign-in (`hermes-agent-i48d.4`)

- [x] 4.1 Token field in server settings, stored with the other secrets.
- [x] 4.2 REST header and socket ticket from the token; test.

## 5. Board and runs from stock Kanban (`hermes-agent-i48d.5`)

- [x] 5.1 Client for `/api/plugins/kanban/`: board, task, log, runs, active workers, projects, boards.
- [x] 5.2 Live updates from its `/events` socket.
- [x] 5.3 Create a card, comment on one, stop a run.
- [x] 5.4 Project and board screens read from it; fork calls removed.
  Done on branch `stock/board` (phone check outstanding): the project board, full board and card
  screens read the plugin; `projects.beads`, `projects.beads.issue`, `epic_runs.live`,
  `epic_runs.card` and `kanban.thread.transcript` are gone. A project's board: a board scoped to
  the project (`project_id`), else one whose default folder is the project's folder, else the
  project's cards (`project_id`) on the active board; none of those is the page's empty state.
  `kanban.threads` (a chat's own cards) and `threads.*` stay: stock has no equivalent.

## 6. Community plugins (`hermes-agent-i48d.6`)

- [x] 6.1 Install `hermes-beads`, `kanban-stream`, `openspec`; record pinned commits.
- [x] 6.2 `hermes plugins validate`; confirm each loads on v1.0.3.
- [x] 6.3 Try each one's tools against a real repository; note what works and what does not.

## 7. Bridge plugin (`hermes-agent-i48d.7`)

- [x] 7.1 Fixed-argument helper for `bd` (and `openspec`).
- [x] 7.2 Ingress: ready beads become cards, bead id in metadata.
- [x] 7.3 Worker start: claim the bead (Kanban sessions only).
- [x] 7.4 Write-back on completed and blocked.
- [x] 7.5 REST route: the bead for a card.
- [x] 7.6 One real bead end to end: card, worker run, bead closed.

## 8. Bead on each card (`hermes-agent-i48d.8`)

- [x] 8.1 Board card and card detail show bead id and state; nothing when the bridge is absent.

## 9. Push (`hermes-agent-i48d.9`)

- [x] 9.1 Read the connector's pairing and relay protocol (`openapi.yaml`, `push/`).
- [x] 9.2 Relay service: accept `/notify`, send through Firebase; runs outside Hermes.
- [x] 9.3 App pairs with the connector; notification opens the chat.

## 10. Rich cards (`hermes-agent-i48d.10`)

- [x] 10.1 Install `hermes-rich-ui`; document its directive and card format.
- [x] 10.2 Native renderer for the read-only card set.

## 11. Leave the fork (`hermes-agent-i48d.11`)

- [ ] 11.1 Release scripts no longer call fork commands.
- [ ] 11.2 Move the app, with history, to its own private repository.
- [ ] 11.3 With Ryder's yes: remove dead Tailscale forwards (9119, 9129) and the stale 1Password item.

## 12. Remove self-build from the app (bead: see epic)

- [x] 12.1 Remove self-build screens, calls, settings and navigation entries.
- [x] 12.2 App checks pass; contract check shows no `selfbuild.*` call.

## 13. Development loop (bead: see epic)

- [x] 13.1 `dev-loop` plugin: routing (skill / extension / app), states choice and reason, creates linked cards.
- [x] 13.2 Skill target: write, load check, agent-run check, install, rollback.
- [x] 13.3 Extension target: change in plugin repo, checks, install into gateway, rollback on load failure.
- [x] 13.4 App target: checks, `apk-sign`, tag, offer build; previous build kept.
- [x] 13.5 App entry point to start a request and follow its cards.
- [x] 13.6 One skill, one extension change and one app change through the loop, started from the app.

## 14. Approval card for the owner's phone (bead: see epic)

- [x] 14.1 Offer record (version, commit, changes) from the loop; approval card in the app.
- [x] 14.2 Refusal blocks the install; shown working on the A35.

## 15. Owner (not done by the agent)

- [ ] 15.1 Decide the open questions in the proposal (`hermes-agent-i48d.12`).
- [ ] 15.2 Fold check (`hermes-agent-i48d.13`): chat, resume, approvals, subagents, board, a run with its bead, a push, a rich card.
