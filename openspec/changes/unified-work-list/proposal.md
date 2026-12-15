## Why

The Project page shows the same work twice. A bead handed to a worker appears in the Beads tab and
again as a card in the Kanban tab, each tab has its own filters, and the owner has to flip the
switcher to learn whether a worker is on a bead. The owner picked "Option A: one work list" from
the three mocked options.

## What Changes

- The Board section becomes one **Work** list. A bead is the row; its Kanban card is the row's
  state. The Beads | Kanban switcher is removed.
- One set of stage pills replaces the two filter rows: **Active** (running, in review, in progress
  in a chat, queued), **Up next**, **Blocked**, **Done**. The Tickets / Epics selector stays.
- A bead with a card shows a worker strip (Running, Needs your review, Queued, Blocked) and the
  matching action (Watch live, Review, Open card).
- A Kanban card that did not come from a bead still appears in the list, as the existing card tile.
- "Run in Kanban" is renamed "Hand to a worker"; after a hand-off the list shows Active.
- Wide windows show Active, Up next and Blocked as side-by-side lanes, with Done listed below on request.
- The Done pill lists every closed bead (the old Closed tab stopped at 12).
- **BREAKING** (UI only): the separate Kanban queue tabs (Running / Queued / Review / Done) and the
  bead bucket pills (Ready / Blocked / Closed, In progress) leave the Project page. The full board
  screen is unchanged.

## Capabilities

### New Capabilities
- `unified-work-list`: the Project page's single Work list, how beads and cards are joined, the
  stage each row lands in, and the actions each stage offers.

### Modified Capabilities
- None. (`project-dual-board-beads-kanban` was archived without a synced spec; this change
  supersedes its switcher and tab requirements.)

## Impact

- `ui/boards/BoardSection.kt` (section rewritten), `ui/boards/WorkList.kt` (new: join and stages),
  `ui/boards/BeadDetailSheet.kt` (label), `ui/projects/ProjectsScreen.kt` (state).
- No gateway, bridge or Kanban API change: the join uses data the board read already returns.
- M3 Expressive: `ToggleButton` stage pills (shape morph 12dp to full), `SplitButtonLayout` kind
  selector, `FilledTonalButton` / `OutlinedButton` / `Button` actions, `Surface` tiles at
  `shapes.large`, colour roles `primaryContainer`, `secondaryContainer`, `errorContainer`,
  `surfaceContainerHighest/Low`, the app's `warningContainer`; type `titleSmall`, `labelMedium`,
  `labelSmall`; list motion via `animateItem()` springs.
