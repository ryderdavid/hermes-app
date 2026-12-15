## 1. Data

- [ ] 1.1 `KanbanSource.updateTask` over `PATCH /tasks/{id}` (status, model/provider override, summary)
- [ ] 1.2 Parse `link_tasks` and the newest block reason on `KanbanTaskDetail`
- [ ] 1.3 `blockedPanelOf(detail)` reason -> actions mapping, with unit tests
- [ ] 1.4 Controller: resume (Send & resume posts the comment first), retry, retry on a model, mark done, close; tests

## 2. UI

- [ ] 2.1 Blocked panel on the card screen: full reason, per-reason actions, parent links
- [ ] 2.2 Overflow menu: Mark done, Close card (with confirmation)
- [ ] 2.3 Compose interaction tests for the panel buttons

## 3. Verify

- [ ] 3.1 `:app:testDebugUnitTest :app:assembleDebug :app:lintDebug`, contract check
- [ ] 3.2 Test phone RFCX40K712T: blocked card shows the full reason and the right button; Resume moves it out of Blocked
