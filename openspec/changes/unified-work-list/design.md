## Context

`KanbanBoardState` already holds everything: `tasks` (cards), `workers`, `beads` (bridge links by
card) and `projectBeads`. The section renders them as two lists behind `DualBoardSwitcher`.
Cards made by "Run in Kanban" are not bridge links: `BeadDagPlanner.submit` titles them
`[<bead-id>] <title>` and starts the body with `Bead: <bead-id>`.

## Goals / Non-Goals

**Goals:** one list, one filter row, no row shown twice, no work hidden.
**Non-Goals:** changing the full board screen, the card screen, the live worker thread, the bead
detail sheet's content, or any server API.

## Decisions

1. **Join in a pure function** (`workItems(state)` in `ui/boards/WorkList.kt`), not in the
   controller. It is derived data, cheap, and unit-testable without coroutines.
2. **How a card finds its bead**, first match wins: the bridge link for the card; a bead whose
   `linkedTaskId` is the card; a `[bead-id] ` title prefix; a `Bead: <id>` first body line. The id
   must be a bead in the project's list, otherwise the card stays a card-only row.
3. **A bead with several cards shows one**: the most alive (running, review, blocked, queued,
   done), then the newest. Re-runs leave old done cards behind; they must not win.
4. **Stage rules.** A closed bead is Done whatever its card says. Otherwise the card decides when
   it is open: running / review / ready, todo, triage, scheduled are Active; blocked is Blocked. A
   done card on a still-open bead falls back to the bead's own state. With no card: in_progress is
   Active ("In progress in a chat"), blocked is Blocked, anything else is Up next.
5. **Blocked beats Active for a blocked card.** A blocked card needs the owner; putting it under
   Blocked with an error-container tile keeps Active to things that are moving.
6. **Card-only rows reuse `KanbanCardTile`** unchanged. They count as tickets for the kind filter.
7. **Default pill**: the first of Active, Up next, Blocked, Done that has rows.
8. **Wide layout**: three lanes (Active, Up next, Blocked) replace the old queue lanes. "Show
   done" and a lane's "N more" list that stage in full below the lanes; the full board has no
   beads, so it cannot be where Done lives.
9. **Running rows offer "Open card" and "Watch live"**, not the mock's "Steer": steering already
   lives inside the live worker thread, so a second entry point would duplicate it.

## Material Expressive conformance

Components: `ToggleButton` with `ToggleButtonShapes` (stage pills), `SplitButtonLayout` (kind),
`Surface(shape = shapes.large)` tiles, `Button`, `FilledTonalButton`, `OutlinedButton`,
`LoadingIndicator`. Tokens: colour roles only. Tiles sit on `surfaceContainerLow` (blocked on
`errorContainer`) so tone-90 strips and pills stand out; live strips are solid (`primary`/`onPrimary`
running, `tertiary`/`onTertiary` in a chat, >= 3:1 against the tile, like the chat list's solid
"Live"); `surfaceContainerHighest` queued, `LocalHermesColors.warningContainer` needs review.
Outlined tile buttons keep the primary label on an `outlineVariant` border, taking the tile's ink
only on blocked tiles; type `titleSmall` / `labelMedium` / `labelSmall` / `bodySmall`.
Motion: `animateItem()` (spring) on rows; the existing `PulsingLiveDot` is reused unchanged.
Touch targets: tiles are at least 48dp tall; stage pills were 43dp and are raised to a 48dp
minimum here; action buttons keep the Material minimum interactive size.

Deviations: none new. `PulsingLiveDot` uses a fixed `tween(900)`; it predates this change and is
reused as is.

## Risks / Trade-offs

- A card whose title happens to start with `[something]` that is a real bead id is joined to that
  bead. Accepted: that is what the prefix means everywhere else in the app.
- Queue detail (Queued vs Review as separate tabs) is gone from the page; the full board keeps it.
