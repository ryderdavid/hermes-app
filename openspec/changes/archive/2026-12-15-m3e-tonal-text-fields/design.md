## Decisions
- **Filled, not outlined.** The M3 filled text field already uses the tonal
  `surfaceContainerHighest` container (Compose `FilledTextFieldTokens.ContainerColor`), which sits
  on the app's `surface` and `surfaceContainerLow` cards. An outlined field with a fill would cut
  the fill where the floating label notches the outline.
- **Focus ring instead of an active indicator line.** The filled field's bottom indicator line
  draws a straight underline across a rounded container. It is turned off
  (indicator colours transparent) and replaced by a 2 dp ring around the container only (drawn
  through `DecorationBox(container = ...)`, so supporting text stays outside the ring). 2 dp is the
  M3 focused outline width (`OutlinedTextFieldTokens.FocusOutlineWidth`).
- **Shape rule.** `singleLine` or `maxLines == 1` → `extraLarge` (stadium); otherwise `large`.
  Composers that sit beside a round send button pass `extraLarge` explicitly.
- **One component.** All call sites use `HermesTextField`, so a later style change is one file.

## Material Expressive conformance
- Components: Compose M3 filled text field decoration (`TextFieldDefaults.DecorationBox`,
  `TextFieldDefaults.colors`), labels/placeholders/supporting text unchanged.
- Tokens: colour roles only (`surfaceContainerHighest`, `primary`, `error`, theme warning role for
  the steer field), shape scale `extraLarge` 28 dp / `large` 16 dp (`HermesShapes`), focus-ring colour
  animated with `motionScheme.fastEffectsSpec()` (effects spring, no overshoot).
- Deviations:
  1. No active indicator line on the filled field (spec draws a 1/2 dp bottom line). Reason: an
     underline on a fully rounded container reads as a rendering fault; the 2 dp ring carries the
     focus/error state instead and meets the 3:1 graphics contrast floor (primary/error on
     `surfaceContainerHighest`).
  2. Filled fields with stadium corners (spec filled field has 4 dp top corners only). Reason:
     matches the app's pill chrome; the Expressive shape scale allows larger corners.
