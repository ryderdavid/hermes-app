## 1. Tonal rounded text fields (hermes-app-nx5)
- [x] 1.1 `HermesTextField` component (String and TextFieldValue) with shape rule and focus/error ring
- [x] 1.2 Robolectric tests: typing reaches the callback, label shows, shape rule
- [x] 1.3 Migrate every `OutlinedTextField` call site in `app/src/main` to `HermesTextField`
- [x] 1.4 Material Expressive conformance check against openspec/specs/material-expressive-design
- [x] 1.5 Checks: testDebugUnitTest, assembleDebug, lintDebug, contract check
- [x] 1.6 Device check on RFCX40K712T (Kanban card composer, a form dialog), light and dark

Notes: 661 unit tests pass (5 new in HermesTextFieldTest, including a guard that no
`OutlinedTextField(` remains in app/src/main). Device check on RFCX40K712T, light and dark: Kanban card
"Steer the worker" composer at rest and focused (2 dp primary ring, label inside the fill), New project
dialog at rest and focused. Not seen on a device: the worker-thread steer field (warning accent ring)
and error rings; covered by the ring-colour unit test. Found, not fixed here: the Kanban card screen
does not scroll the composer above the keyboard (LazyColumn has no IME padding) — filed separately.
