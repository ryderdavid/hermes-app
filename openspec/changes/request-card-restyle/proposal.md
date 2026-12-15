## Why

The agent's request cards (clarify question, command approval, secret, project scope) flood the whole card in `warningContainer` peach, show clarify choices as uneven two-line filter chips with "· suggested" appended as text, end in a large outlined form field, and on Home float the chat name as a loose link above the card. Nothing else on Home or in chat looks like this. The owner picked option A on mock review `request-cards-question-appro-b1b2b43b3a579968`.

## What Changes

- Request cards use the neutral `surfaceContainer` card like the rest of Home and chat. Amber appears only in a 40dp solid `warning` mark in the header (ink as `ChatMark`'s needs-attention state). Once answered, the mark turns neutral with a check or block icon.
- On Home the chat name moves into the card header as a one-line supporting text with a trailing chevron; tapping the header opens the chat. The separate title row above the cards goes.
- Clarify choices become an M3 Expressive connected list (segmented rows, 20dp outer / 4dp inner corners, 3dp gaps) with a `RadioButton` (or `Checkbox` for multi-select), a tonal "Suggested" tag on the recommended choice, and a final "Something else…" row with an inline text field. Selected rows take `secondaryContainer` and round fully. Send stays an explicit second tap.
- Approval, secret and scope cards keep their controls but get the same header and neutral surface.

Components and tokens: `Card`/`Surface` on `surfaceContainer`; rows on `surfaceContainerLowest` (light) / `surfaceContainerHigh` (dark); `secondaryContainer` selection; `LocalHermesColors.warning` mark; `RadioButton`, `Checkbox`, `BasicTextField`, `Button`, `TextButton`, `OutlinedButton`, `FilledTonalButton`; type `titleMedium`, `bodyLarge`, `bodySmall`, `labelSmall`; shape `extraLarge` card; corner motion from `MotionScheme.defaultSpatialSpec`.

## Capabilities

### New Capabilities
- `request-cards`: how a pending agent request card looks and is answered on Home and in chat.

### Modified Capabilities
None.

## Impact

- `ui/chat/RequestCards.kt` (restyle, new `context`/`onOpenContext` parameters, clarify list).
- `ui/home/HomeScreen.kt` (`NeedsYou` passes the chat name into each card).
- New Robolectric tests in `app/src/test/.../ui/chat/RequestCardsTest.kt`.
- No gateway or transport changes; answers are sent exactly as today.
