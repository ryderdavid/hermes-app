## 1. Tests first

- [ ] 1.1 Robolectric: a plain notice spans the full header on HermesScaffold and the chat header; Back hidden
- [ ] 1.2 Robolectric: after X the bar is still drawn for the first frames, then gone with the title back
- [ ] 1.3 Unit: shape alpha ramps in over the first quarter of the morph

## 2. Implementation

- [ ] 2.1 Remove `toastWidens`; every notice widens
- [ ] 2.2 Sequential choreography in `rememberHeaderToast` (shape then content in; content then shape out)
- [ ] 2.3 Overlay surface alpha follows the shape; title follows the shape
- [ ] 2.4 `headerToastSide(toast, edge)` pulls side buttons inward; update the three headers

## 3. Verify

- [ ] 3.1 `:app:testDebugUnitTest :app:assembleDebug :app:lintDebug`
- [ ] 3.2 Debug build runs on the test phone
