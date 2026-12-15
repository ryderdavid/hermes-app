## 1. Mark corner clearance

- [x] 1.1 Unit tests for `pillMarkGap` and `markCornerNudge` (zero at the pill's radius, keeps the pill's clearance at 28dp, never pushes outward)
- [x] 1.2 Implement both in `ChatHeaderMeta.kt`
- [x] 1.3 Apply the nudge to the header mark in the chat menu (draw-time translation, title and chevron unmoved)

## 2. Card shadow

- [x] 2.1 Measure the chrome's and the menu cards' shadow edges on the test phone at 3, 2, 1 and 0dp
- [x] 2.2 `MenuCardShadow` = 1dp for both cards; the details card lerps from the chrome's 2dp to it; unit test that it is lighter than the chrome's

## 3. Verify

- [x] 3.1 `:app:testDebugUnitTest :app:assembleDebug :app:lintDebug` pass
- [x] 3.2 On the test phone: open the chat menu while the chat works; mark clears the corner like in the pill, card edges measure like the composer's and pills'
