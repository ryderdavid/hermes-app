## 1. Indicator

- [x] 1.1 Failing Compose test: a refreshing `LoadContent` under a top-level and a pushed `HermesScaffold` rests its indicator at or below `headerFadeBottom()`
- [x] 1.2 Add `headerFadeBottom()` and use it in `HeaderScrim`
- [x] 1.3 Add `HeaderRefreshIndicator` in `ui/components`
- [x] 1.4 Use it in `LoadContent`, the project page and Artifacts; leave `ProjectBoardScreen`

## 2. Verify

- [x] 2.1 `:app:testDebugUnitTest :app:assembleDebug :app:lintDebug` pass
- [x] 2.2 Debug build installed and launched on test phone RFCX40K712T; full-pull screenshot (Home) shows the spinner clear of the fade; the refreshing rest is the same slot, pinned by the Compose test
