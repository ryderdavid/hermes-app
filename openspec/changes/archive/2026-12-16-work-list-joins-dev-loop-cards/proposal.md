## Why

dev-loop request cards for the Hermes app live on the default Kanban board (project_id NULL,
workspace_path = the app folder) and name their bead on a `Bead: <id> (store: ...)` line that is
not the body's first line. The Project page only reads the project's own board and only reads a
first-line `Bead:` mark, so a running or queued dev-loop card never shows on its bead's row: the
row says "In progress in a chat" or nothing (bead hermes-app-z2u).

## What Changes

- A card's `Bead: <id>` mark is read from any body line; text after the id is ignored.
- A project page that shows the project's own board also shows the default board's cards whose
  workspace is the project's folder and that name one of the project's beads, with their live
  workers, and refreshes when the default board changes.
- On the active-board fallback, such cards count as the project's even without a project_id.
- Such a card opens (Open card, Watch live) on the board it lives on.

## Impact

- `data/kanban/ProjectKanbanBoard.kt`, `KanbanBoardController.kt`, `KanbanModels.kt`, `WorkerCards.kt`
- `ui/boards/WorkList.kt`, `ProjectBoardScreen.kt`, `ui/projects/ProjectsScreen.kt`
