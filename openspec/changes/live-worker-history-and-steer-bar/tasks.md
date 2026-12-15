## 1. Data

- [ ] 1.1 Controller loads the worker session's history on open (history source + `HistoryMapper`)
- [ ] 1.2 Reload every few seconds while the card runs and the screen is visible; one last load when it ends, then stop
- [ ] 1.3 Merge history with live items without duplicates (tool call id, assistant text); unit tests

## 2. UI

- [ ] 2.1 Wire `ApiHistorySource` into the screen; loading vs. empty state
- [ ] 2.2 Steer bar in the composer's look: floating pill, field and round send button aligned, hint kept

## 3. Verify

- [ ] 3.1 `:app:testDebugUnitTest :app:assembleDebug :app:lintDebug`, contract check
- [ ] 3.2 Debug build installs and launches on test phone RFCX40K712T
- [ ] 3.3 On the Fold8: Watch live on a running card shows the worker's messages and tool cards (owner, from the pending build)
