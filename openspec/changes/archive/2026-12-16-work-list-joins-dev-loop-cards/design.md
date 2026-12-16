## Decisions

- The shared board is the board with slug `default` (where dev-loop files its cards), used only
  when it is not already the shown board.
- A default-board card belongs to the project only when both hold: its workspace path is the
  project's folder (normalised as board folders are) and its title prefix or `Bead:` line names a
  bead of the project. Workspace alone would pull in bead-less chores; the bead alone could pull in
  another checkout's cards.
- Borrowed cards carry `board`, so card routes open them where they live; the own board's cards
  keep `board = null` (the shown board).
- Shared-board events only trigger a debounced refresh; the own board's stream still owns the
  live/polling mode.
