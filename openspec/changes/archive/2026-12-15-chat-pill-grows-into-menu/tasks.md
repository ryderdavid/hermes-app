## 1. Implementation
- [x] 1.1 Pure morph helpers (progress thresholds, lerps) with unit tests
- [x] 1.2 Morph popup in `SymmetricalChatTopBar`: details card from the pill's bounds, actions card sliding out below, Back/Threads fading, reverse on close, reduced motion snaps
- [x] 1.3 Menu cap measured from the pill's top; still 8dp above the composer, scrolls, whole shadows
- [x] 1.4 Compose test: details card starts at the pill's bounds, actions card appears below it; existing top-bar tests pass

## 2. Verification
- [x] 2.1 `./gradlew :app:testDebugUnitTest :app:assembleDebug :app:lintDebug`
- [x] 2.2 Test phone RFCX40K712T: open/close screenshots in a chat, mid-animation and settled
