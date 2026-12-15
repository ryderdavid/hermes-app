## 1. Mark corner clearance

- [ ] 1.1 Unit tests for `pillMarkGap` and `markCornerNudge` (zero at the pill's radius, keeps the pill's clearance at 28dp, never pushes outward)
- [ ] 1.2 Implement both in `ChatHeaderMeta.kt`
- [ ] 1.3 Apply the nudge to the header mark in the chat menu (draw-time translation, title and chevron unmoved)

## 2. Chrome shadow

- [ ] 2.1 Both chat menu cards use `floatingChromeShadow()`; remove `MenuCardShadow` and the details card's shadow lerp

## 3. Verify

- [ ] 3.1 `:app:testDebugUnitTest :app:assembleDebug :app:lintDebug` pass
- [ ] 3.2 On the test phone: open the chat menu while the chat works; mark clearance and shadow match the composer/pills
