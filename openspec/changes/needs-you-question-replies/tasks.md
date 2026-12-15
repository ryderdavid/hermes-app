## 1. Shared question rule

- [x] 1.1 Write `question_cases.json` (≥20 cases: plain question, question then code block, question in earlier paragraph only, markdown-bold question, quoted question, "e.g.?" edge, empty, emoji tail, URL with `?` query)
- [x] 1.2 Kotlin `data/needsyou/QuestionReply.kt` `detect(text): String?` with JUnit over the vectors (RED first)

## 2. Plugin hermes-needs-you (~/Code/HomeAgentic/hermes-needs-you)

- [x] 2.1 Scaffold repo (plugin.yaml, __init__.py, dashboard/manifest.json + plugin_api.py, tests/), git init, first commit
- [x] 2.2 Python `detect()` passing the same vectors (pytest)
- [x] 2.3 Store: atomic JSON, lock, 30-day prune; tests
- [x] 2.4 Hooks post_llm_call / on_session_end / pre_llm_call, ignoring delegated turns and incomplete turns; tests with fake hook kwargs
- [x] 2.5 Routes GET sessions, POST sessions/{id}/handled; tests
- [x] 2.6 Install with dev_install_plugin, restart gateway, verify with a real CLI turn ending in a question (curl the route)

## 3. App data

- [x] 3.1 `NeedsYouClient` (404 → unavailable) with fake-HTTP tests
- [x] 3.2 `Workspace.needsYou` merge of plugin + attention + waiting; pure merge function unit-tested
- [x] 3.3 Optimistic clear on send and Mark as handled, rollback on failed POST; tests
- [x] 3.4 `PushRouting` question reply → Attention channel; tests incl. hidden-content case

## 4. App UI (M3E)

- [x] 4.1 `ChatFilter.NeedsYou` chip with count capsule, 48dp target; Robolectric tap test
- [x] 4.2 Needs you filter list incl. not-yet-paged sessions; question second line; empty state; tests
- [x] 4.3 SessionRow uses `needsYou(id)`; Mark as handled menu item; tap test asserts callback
- [x] 4.4 Home section + nav badge counts (device-verified only: Home needs a live Workspace, so no Compose test; merge counting is unit-tested)

## 5. Verify and ship

- [x] 5.1 `:app:testDebugUnitTest :app:assembleDebug` (--no-watch-fs), read totals from XML
- [x] 5.2 Device E2E on RFCX40K712T: chat ending in a question from CLI shows Needs you; filter; Mark as handled; reply clears; light + dark screenshots; push on Needs you channel (device: all but the empty state, a real question push and in-app reply clearing; those are covered by tests and the live CLI check, listed on the evidence board)
- [ ] 5.3 Evidence board (mock-review gallery); owner certifies; install on owner phone
- [ ] 5.4 Close bead, archive OpenSpec change
