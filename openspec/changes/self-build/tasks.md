## 1. Build channels (hc-9d4)

- [x] 1.1 `-PhermesDevBuild=<n>` gives debug `versionName` `<base>-dev.<n>` and the constant dev `versionCode` 30,000,000; `-PhermesDevBead` and `BuildConfig.CHANNEL`, `DEV_BUILD`, `DEV_BEAD`
- [x] 1.2 Document dev-channel builds in CLAUDE.md "Releases"

## 2. Data (hc-9d4)

- [x] 2.1 Lenient run, build and channel models; an unknown state becomes `Unknown`
- [x] 2.2 `SelfBuildTag.parse` as protocol section 1, with unit tests (leading mention only, hint words, code fences, longer names)
- [x] 2.3 `SelfBuildRepository` in the workspace: `selfbuild.run` for every session, merge by id (newer `updated_at` wins), list on every socket Ready, REST fallback, `supported`, the owner's actions; unit tests
- [x] 2.4 Seen bookkeeping per connection in DataStore, and the pure notice diff; unit tests
- [x] 2.5 A tagged send starts no turn (`ChatController`)

## 3. Install (hc-9d4)

- [x] 3.1 `ApkInstallFlow`: download, verify SHA-256 and package name, commit; delete on mismatch; unit tests
- [x] 3.2 `ApkInstaller`: authenticated streamed download, `PackageInstaller` session, `USER_ACTION_NOT_REQUIRED` for self-updates, pending user action, non-exported result receiver, manifest permissions and package visibility
- [x] 3.3 "Install unknown apps": explain once, open the setting, continue on return
- [x] 3.4 "Updated to <version>" after a silent self-update (marker and `MY_PACKAGE_REPLACED`)

## 4. Notifications (hc-9d4)

- [x] 4.1 Channel "Improvements", kind `Improvement` (default on, in settings, backed up)
- [x] 4.2 Ready, failed, question and promoted notifications with their buttons; pure description with unit tests
- [x] 4.3 Buttons: Install (silent when Android allows), Retry and answers from a receiver; Review, Details and Roll back open the app
- [x] 4.4 15-minute WorkManager check over REST while supported and enabled
- [x] 4.5 Deep link to the Improvements page on a run; snackbar instead of a notification while the page or the run's chat is in front

## 5. UI (hc-9d4)

- [x] 5.1 Mention in the chat and Home composers: suggestion, completion, tint, hint line, App and Gateway, send button
- [x] 5.2 "Report to Hermes…" on long press
- [x] 5.3 `ImprovementChip` under the tagged message, the pending chip, hidden acknowledgement rows; pure chip model with unit tests
- [x] 5.4 Review sheet (bottom sheet, dialog on wide windows) with the two confirmations and the log
- [x] 5.5 Improvements page, More entry with badge, Home section, "New improvement"
- [x] 5.6 About channel line and update offer; "Dev" mark on Home
- [x] 5.7 Material Expressive conformance check against openspec/specs/material-expressive-design: components and tokens as listed in design.md; six deviations recorded there with reasons; 48 dp targets, TalkBack labels and reduced motion checked

- [x] 5.8 Action hierarchy on chip and sheet (Install, Open, then Promote filled only on the build itself; "Open dev gateway"; Stop download), failed promotion and interrupted wording, notes line
- [x] 5.9 Page order (Needs you, In progress, Channels, History), compact channel rows, rollback hidden when it would change nothing, "Rolling back…", list clear of the button, button collapses on scroll, turned-off note
- [x] 5.10 "Filing" chip at once; "Hermes did not pick this up" with "Send again" after 10 seconds

## 6. Mock, protocol and docs (hc-9d4)

- [x] 6.1 `tools/mock/mock_dashboard.py`: tagged prompts, scripted runs, fail and ask, promote, rollback, APK download, REST list, speed switch
- [x] 6.2 `docs/self-build-protocol.md`, pointer from `docs/gateway-protocol.md`

- [x] 6.3 Protocol §8 (server notes) synced from the gateway; `tools/mock/mock_selfbuild.py` follows it: 5081 refusals, the feature switch, a failed promote, an interrupted run, a lost request, a main rollback that finishes later

## 7. Verify (hc-9d4)

- [x] 7.1 Unit tests, assembleDebug and lint pass
- [x] 7.2 Emulator (Hermes_Fold) against the mock: tag, chip to ready, notification, review, install a dev build over itself, fail and retry, question, promote, roll back; folded and unfolded, light and dark
- [x] 7.2b Emulator, second pass: filing and not-picked-up chips, action hierarchy before and after installing the build over itself, failed promote and promote again, interrupted run, main rollback progress, gateway build and "Open dev gateway", feature off; screenshots in docs/self-build-screens replaced
- [x] 7.2c Merge of main v3.0.0-compose.18; `enabled` read from the list; gateway mark; Review kept on one row; rollback hidden for a build that was rolled back
- [x] 7.2d Emulator against a real gateway (temporary, on this Mac): real run listed with its notes and "Attempt 3"; log over `selfbuild.log`; first-sync notification; real download, checksum, install and "Dev 1 · hc-b40"; bare `@Hermes` asked and answered in the chip; target question answered and the run stopped (abandoned, in History). With the app process dead the 15-minute poll ran on its own schedule (worker SUCCESS) and posted nothing twice. Promote and roll back not exercised there (owner only). Screenshots docs/self-build-screens/real-*.png
- [ ] 7.3 On the Fold8 against the real gateway: a tagged message becomes a run and its chip follows it (needs-device-check)
- [ ] 7.4 On the Fold8: the dev app installs a dev build of itself without a prompt; from the main app, installing the dev app shows Android's dialog once (needs-device-check)
- [ ] 7.5 On the Fold8: a run that becomes ready with the app closed notifies within about 15 minutes, once (needs-device-check)
- [ ] 7.6 On the Fold8: mention tint and completion do not disturb Gboard dictation or prediction (needs-device-check)
- [ ] 7.8 Server form: a loopback dashboard needs "Desktop gateway URL" set to the dashboard (the page token is then used); "Dashboard behind a proxy" sends no sign-in and gets 401 there. Consider saying so in the form (follow-up)
- [ ] 7.7 On the Fold8: Play Protect may stop the first self-install with "App scan recommended" (seen on the emulator); confirm what the owner sees and that the install finishes after it (needs-device-check)
