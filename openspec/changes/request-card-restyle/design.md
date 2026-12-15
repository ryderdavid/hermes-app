## Context

`RequestCard` renders every `PendingRequest` in chat (`ChatScreen`) and on Home (`NeedsYou`). Answer plumbing (`RequestAnswer`, haptics) stays as is; this change is visual plus the clarify selection model.

## Decisions

- **One card everywhere.** Home passes `context` (chat title) and `onOpenContext`; chat passes neither, so the header shows only the title. Each Home card carries its chat name, replacing the old title row above a chat's cards.
- **Selection model for clarify.** Per question: a set of chosen choices plus a free-text "other" and whether it is active. Single select: tapping a choice clears "other"'s active state; typing activates "other" and clears the choice. Multi select: choices toggle, non-blank "other" is added. The answer string is built by the pure `clarifyAnswer(...)`; multi-select answers join with ", " as before.
- **Questions with no choices** show only the text row, labelled "Your answer".
- **Answered state** keeps the card neutral; the mark shows a check (positive) or block (negative) on `surfaceContainerHighest` with `onSurfaceVariant` ink. The answered chip is unchanged.
- **Differs from the mock:** the mock's "Needs you" pill in the header was dropped in the mock itself (it wrapped the title); the amber mark carries the state.

## Material Expressive conformance

- Components: `Card` (`extraLarge`, 28dp), Compose `RadioButton`/`Checkbox`, `Button`, `TextButton`, `OutlinedButton`, `FilledTonalButton` with `ButtonDefaults.shapes()`.
- Connected list: M3 Expressive Lists guidance (Android 16 settings), the same pattern as `ui/components/ListGroup.segmentShape`, here with 20dp outer / 4dp inner corners because the list sits inside a 28dp card with 8dp inset (28 − 8 = 20, concentric corners). Deviation: 3dp gap instead of `ListGroup`'s 2dp, matching the 3dp `ButtonGroupDefaults.ConnectedSpaceBetween`-like rhythm in the mock; recorded here.
- Selected row shape animates to 20dp all round with `MaterialTheme.motionScheme.defaultSpatialSpec`; colour with `defaultEffectsSpec`; reduced motion snaps.
- Rows are at least 56dp tall (>= 48dp touch floor); the header row is at least 48dp when tappable.
- Mark: 40dp circle, `LocalHermesColors.warning` fill, ink white (light) / `#2A1800` (dark) as `ChatMark` needs-attention; 3:1 graphic contrast holds in both.
- "Suggested" tag: `primaryContainer`/`onPrimaryContainer`, `labelSmall`, full radius.
- Deviation: the "Something else…" field is a `BasicTextField` in a list row rather than an `OutlinedTextField`, so it reads as part of the option list; it keeps a visible placeholder and `onSurfaceVariant` hint colour.
