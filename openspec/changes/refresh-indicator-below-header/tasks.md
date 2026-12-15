## 1. Indicator

- [ ] 1.1 Failing Compose test: a refreshing `LoadContent` under a top-level and a pushed `HermesScaffold` rests its indicator at or below `headerFadeBottom()`
- [ ] 1.2 Add `headerFadeBottom()` and use it in `HeaderScrim`
- [ ] 1.3 Add `HeaderRefreshIndicator` in `ui/components`
- [ ] 1.4 Use it in `LoadContent`, the project page and Artifacts; leave `ProjectBoardScreen`

## 2. Verify

- [ ] 2.1 `:app:testDebugUnitTest :app:assembleDebug :app:lintDebug` pass
- [ ] 2.2 Debug build installed and launched on test phone RFCX40K712T; refreshing screenshot shows the spinner clear of the fade
