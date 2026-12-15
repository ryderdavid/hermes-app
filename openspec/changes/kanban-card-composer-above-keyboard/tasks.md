## 1. Fix

- [x] 1.1 Failing tests: `keyboardOverlap` subtracts the padded nav bar; with a 300dp keyboard opening after the composer is focused, the composer ends above the keyboard
- [x] 1.2 Pad the card list for the keyboard and keep the focused composer in view

## 2. Verify

- [x] 2.1 `:app:testDebugUnitTest :app:assembleDebug :app:lintDebug` pass
- [x] 2.2 On the test phone: focus the composer on a card; it sits above the keyboard
