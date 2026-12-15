## 1. Resolver

- [x] 1.1 Unit tests for `BeadChatResolver`: saved link wins; server fallback filters to claiming chats; most recent wins; none -> new chat; gone saved link dropped
- [x] 1.2 `BeadChatLinks` store (SharedPreferences + memory) and `BeadChatResolver`
- [x] 1.3 `DashboardApi.search` hits carry `last_active`, `source`, `archived`

## 2. UI

- [x] 2.1 `ChatRoute.beadId`; `ChatScreen` saves the link once the chat has a session id
- [x] 2.2 `ProjectScreen.workBeadInChat` resolves before navigating; `openingChatBeadId` spinner on the Work tile and the bead detail sheet

## 3. Verify

- [x] 3.1 `./gradlew :app:testDebugUnitTest :app:assembleDebug :app:lintDebug`, contract check
- [x] 3.2 Test phone RFCX40K712T: claimed bead reopens its chat; unclaimed bead opens a new chat with the prompt
