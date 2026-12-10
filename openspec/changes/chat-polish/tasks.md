## 1. Transcript scroll & workspace insets (hc-2va, hc-1ga)

- [x] 1.1 Remove `.animateItem()` from transcript rows in `ChatScreen.kt`
- [x] 1.2 Apply `.navigationBarsPadding().imePadding()` to `SurfaceWorkspaceDialog` content in `SurfaceWorkspace.kt`

## 2. Draft retention (hc-5o7)

- [x] 2.1 Store `DraftState` (text + selection) in `ChatController` and expose it through `ChatViewModel`, clearing on send
- [x] 2.2 Bind `ChatScreen` composer text to `ChatViewModel.draft` and add unit tests in `ChatControllerTest`

## 3. Typography, code blocks, and auto-folding composer (hc-3db)

- [x] 3.1 Update `hermesTypography` in `Type.kt` to Flutter Google Sans Flex spacing (`16/22/+0.25`, `14/18/+0.125`, `12/15/+0.20`) and add `HermesTypographyTest`
- [x] 3.2 Render fenced code blocks in `MessageViews.kt` as quiet `18.dp`-rounded syntax-highlighted cards with language label and Copy button, plus `6.dp` inline code pills
- [x] 3.3 Add `folded` single-row pill mode to `Composer.kt` and fold on upward scroll or transcript tap in `ChatScreen.kt`

## 4. Verify

- [x] 4.1 Run `./gradlew :app:testDebugUnitTest :app:compileDebugKotlin` and `openspec validate chat-polish`
- [ ] 4.2 On-device check on Fold8: rigid scroll, tightened typography, rounded code blocks, folded pill, draft survives rotation, fullscreen preview clears 3-button nav bar (needs-device-check)
