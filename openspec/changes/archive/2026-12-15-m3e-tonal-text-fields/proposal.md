## Why
Text inputs across the app use the stock `OutlinedTextField`: a thin 1 dp outline and, where no
shape is passed, the 4 dp `extraSmall` corner. Next to the app's 28 dp cards, stadium pills and
circular icon buttons (for example the "Steer the worker" comment composer on the Kanban card
screen) they read as boxy and out of the Material 3 Expressive language (bead hermes-app-nx5).

## What Changes
- New shared component `ui/components/HermesTextField.kt`: a tonal filled text field
  (`TextFieldDefaults.DecorationBox` on `BasicTextField`), no indicator line, rounded from the
  shape scale, with a 2 dp focus ring in the accent colour (primary by default) and an error ring.
- Every `OutlinedTextField` in `app/src/main` (29 call sites, 20 files) moves to `HermesTextField`.
  Single-line fields are stadium pills (`shapes.extraLarge`, 28 dp on a 56 dp field); multi-line
  form fields use `shapes.large` (16 dp); composers next to a round send button pass
  `shapes.extraLarge` so the pill matches the button.
- The Kanban worker-thread steer field keeps its warning accent, now as the focus ring colour on a
  tonal fill instead of a warning outline on `surface`.
- Out of scope: the chat `Composer` and mind-map node editors, which are custom `BasicTextField`s
  already drawn inside the app's own pills/nodes.

## Components and tokens
Compose Material 3 `TextFieldDefaults.DecorationBox` / `TextFieldDefaults.colors()` (filled text
field), colour roles `surfaceContainerHighest` (filled container, M3 default), `primary` focus,
`error`, shape scale `extraLarge` / `large` from `HermesShapes`, motion via
`MaterialTheme.motionScheme.fastEffectsSpec()` for the focus-ring colour.

## Impact
UI only. No gateway or data change.
