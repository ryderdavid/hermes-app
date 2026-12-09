# Project page: chats above an always-visible board (hc-81a)

## Why

The project page showed the project's chats with a "Board" row at the top; the Beads board
opened only when tapped. Ryder expected the board to be part of the project page, always
visible, with the chats above it, as in the Flutter app's plan and in the mock
`docs/mockups/pinned-and-board/project-page.mock.json` (made in a Hermes chat on 2026-12-09).

## What changes

- The project page has two sections: **Chats**, then **Board**.
- Chats shows the newest chats (four), with "Show all N chats" to expand the list in place.
  With no chats, a short line says new chats land here, above the board.
- Board is always shown below: a header with the open-issue count, when it was read and a
  refresh button; then epic-run strips, column chips with counts (In progress, Ready,
  Blocked, Other open, Done) and the issue cards of the chosen column. Wide windows show the
  open columns side by side as lanes.
- The board's own states show inline in its section: loading, not available on this
  connection or Hermes, no Beads in the project's folder, and a read error with Retry. A
  board error never hides the chats.
- The full-screen board stays reachable from the top bar, and an issue opens its detail page.
- The server menu (the server badge at the top right) is one menu: servers, a divider, then
  Manage servers and Settings. It was two menu groups with no spacing, each with its own surface
  and shadow, so they looked like two cards stacked on each other.

## Impact

- `ui/projects/ProjectsScreen.kt` (project page), `ui/boards/` (board section composables),
  `ui/shell/ServerMenu.kt`;
  no data or protocol changes.
