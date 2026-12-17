# Tasks

## 1. Data

- [x] 1.1 Parse `apk_url`, `release_url`, `wrapped_at` on `DevOffer` (tests: with and without)
- [x] 1.2 `pendingCardState`: Ready until installed versionCode >= offer's; HandedToInstaller never counts; wrapped state; never hidden by local dismissals (tests)
- [x] 1.3 `listedInNeedsYou` and `DevLoop.pendingNeedsYou` (tests: Keep working, Not yet, hidden Ready)
- [x] 1.4 Remove auto-install; `installPending` only on tap (test: refresh never downloads)
- [x] 1.5 `OfferInstallFlow`: GitHub first, plugin fallback with note, reuse a verified cached file (tests)
- [x] 1.6 Wrap up posts `/wrapped`; installed posts `/installed` (tests)
- [x] 1.7 `loopError` for failed `/health` and `/pending`; retry probe on front (tests)

## 2. Android + UI

- [x] 2.1 System package installer with `MATCH_SYSTEM_ONLY` + `setPackage`; `<queries>` entry
- [x] 2.2 Card: "Install the new version", progress on the button, fallback line, Release notes, Open in Development
- [x] 2.3 Development always shows the card; Home uses `pendingNeedsYou`; error line on both
- [x] 2.4 Re-check installed version on resume

## 3. Verify

- [x] 3.1 `./gradlew :app:testDebugUnitTest :app:assembleDebug :app:lintDebug`
- [x] 3.2 Test phone RFCX40K712T: no chooser with a second APK handler; back out keeps the button; install flips to Installed
