# Tasks

## 1. Data

- [ ] 1.1 Parse `apk_url`, `release_url`, `wrapped_at` on `DevOffer` (tests: with and without)
- [ ] 1.2 `pendingCardState`: Ready until installed versionCode >= offer's; HandedToInstaller never counts; wrapped state; never hidden by local dismissals (tests)
- [ ] 1.3 `listedInNeedsYou` and `DevLoop.pendingNeedsYou` (tests: Keep working, Not yet, hidden Ready)
- [ ] 1.4 Remove auto-install; `installPending` only on tap (test: refresh never downloads)
- [ ] 1.5 `OfferInstallFlow`: GitHub first, plugin fallback with note, reuse a verified cached file (tests)
- [ ] 1.6 Wrap up posts `/wrapped`; installed posts `/installed` (tests)
- [ ] 1.7 `loopError` for failed `/health` and `/pending`; retry probe on front (tests)

## 2. Android + UI

- [ ] 2.1 System package installer with `MATCH_SYSTEM_ONLY` + `setPackage`; `<queries>` entry
- [ ] 2.2 Card: "Install the new version", progress on the button, fallback line, Release notes, Open in Development
- [ ] 2.3 Development always shows the card; Home uses `pendingNeedsYou`; error line on both
- [ ] 2.4 Re-check installed version on resume

## 3. Verify

- [ ] 3.1 `./gradlew :app:testDebugUnitTest :app:assembleDebug :app:lintDebug`
- [ ] 3.2 Test phone RFCX40K712T: no chooser with a second APK handler; back out keeps the button; install flips to Installed
