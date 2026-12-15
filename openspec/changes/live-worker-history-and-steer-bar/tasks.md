## 1. Data

- [x] 1.1 Controller holds the transcript as `TranscriptItem`; chat-style event reducer (no empty reply items)
- [x] 1.2 Load the worker session's history on open (history source + `HistoryMapper`)
- [x] 1.3 Reload every few seconds while the card runs and the screen is visible; one last load when it ends, then stop
- [x] 1.4 Merge history with live items without duplicates (tool call id, reply/steer text; steers by time); unit tests

## 2. UI

- [x] 2.1 Wire `ApiHistorySource` into the screen
- [x] 2.2 Draw the transcript with the chat's views and list layout; working line at the end while running
- [x] 2.3 Steer bar is the chat `Composer` (`showModelPill = false`, no attachments), hint above it

## 3. Verify

- [x] 3.1 `:app:testDebugUnitTest :app:assembleDebug :app:lintDebug`, contract check
- [x] 3.2 Debug build installs and launches on test phone RFCX40K712T; live view side by side with a chat
- [ ] 3.3 On the Fold8: Watch live on a running card looks like a chat and shows the worker's earlier messages (owner, from the pending build)
