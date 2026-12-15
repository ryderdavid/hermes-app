## 1. Data

- [x] 1.1 `KanbanSource.updateTask` over `PATCH /tasks/{id}` (status, model/provider override, summary)
- [x] 1.2 Parse `link_tasks` and the newest block reason on `KanbanTaskDetail`
- [x] 1.3 `blockedPanelOf(detail)` reason -> actions mapping, with unit tests
- [x] 1.4 Controller: resume (Send & resume posts the comment first), retry, retry on a model, mark done, close; tests

## 2. UI

- [x] 2.1 Blocked panel on the card screen: full reason, per-reason actions, parent links
- [x] 2.2 Overflow menu: Mark done, Close card (with confirmation)
- [x] 2.3 Compose interaction tests for the panel buttons

## 3. Verify

- [x] 3.1 `:app:testDebugUnitTest :app:assembleDebug :app:lintDebug`, contract check
- [x] 3.2 Debug build installs, launches and runs on test phone RFCX40K712T; light/dark renders of the three panels checked
- [ ] 3.3 On the phone: open a blocked card, see the full reason and the right button, tap Resume and see it leave Blocked (owner, from the pending build; see design.md "Device check")
