## Why

Work handed to a worker from the app did not start. Autopilot cards had no assignee and a scratch
workspace, so the dispatcher never picked them up (t_62cfa9a6 sat in Ready). "Hand to a worker" cards
had an assignee but no project folder and no worker skill; "New card" cards had neither. The owner
wants to drop ideas in as they come, for the Hermes app and for any other project, and have each one
run and land on main without further steps.

## What Changes

- One set of rules for every card the app hands to a worker (`WorkerCards`): assigned to the
  `default` profile, a `dir` workspace at the project's folder, the `merge-queue:project-worker`
  skill (which hands the Hermes app to `dev-loop:app-worker`), and a `[bead] ` title for beads.
- Autopilot, "Hand to a worker" and the board's "New card" all use those rules.
- Handing over a bead that already has an open card reuses that card; its dependents wait on it.
- Autopilot's card text says to land through the merge queue, not to offer a build.

## Impact

`data/kanban` (KanbanClient sends `workspace_path`; BeadDagPlanner; new WorkerCards),
`data/autopilot`, `ui/boards/ProjectBoardScreen.kt`, `ui/projects/ProjectsScreen.kt`.
