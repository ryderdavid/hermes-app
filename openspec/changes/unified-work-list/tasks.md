## 1. Join and stages (bead hermes-app-nzg)

- [x] 1.1 `workItems(state)`: join cards to beads (bridge link, linked task id, title prefix, body line), failing tests first
- [x] 1.2 Most-alive card wins when a bead has several
- [x] 1.3 Stage and phase rules, Active ordering, counts, default stage, kind filter

## 2. Work section UI (bead hermes-app-nzg)

- [x] 2.1 Stage pills and `WorkItemTile` (worker strip + per-phase actions) with Compose interaction tests
- [x] 2.2 Replace the dual board in `boardSection`; remove the switcher, queue tabs and bucket pills
- [x] 2.3 Wide lanes
- [x] 2.4 Wire `ProjectScreen`; rename "Run in Kanban" to "Hand to a worker"; show Active after a hand-off

## 3. Verify (bead hermes-app-nzg)

- [x] 3.1 Material Expressive conformance check against openspec/specs/material-expressive-design
- [x] 3.2 Full unit test suite and debug build
- [ ] 3.3 Install on test device RFCX40K712T, exercise the Work list, screenshots (done on the phone layout: Active, Up next, Done, bead sheet; still to see on a device: a running / review / queued row with a real worker, and the wide lanes)
