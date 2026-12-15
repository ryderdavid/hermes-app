## 1. Logic
- [x] 1.1 Session carries `cwd` and `project_id`
- [x] 1.2 `ProjectChatCleanup`: automated filter, visible list, cleanup candidates, project membership (+ unit tests)
- [x] 1.3 `GatewayApi.setArchived`, dashboard `sessions(archived, sources, cwdPrefix)` lists

## 2. UI
- [x] 2.1 Archive above Delete in the chat menu, with Undo snackbar (project list and Chats tab)
- [x] 2.2 Project overflow "Clean up" with a count preview, bulk archive, Undo
- [x] 2.3 "Archived" chip with restore; "Show automated" chip
- [x] 2.4 Restore on the global Archived chats screen

## 3. Verify
- [x] 3.1 Checks pass (unit tests, assembleDebug, lint, contract check)
- [ ] 3.2 Test phone: worker chats hidden by default, Clean up count, archive + Undo, Archived chip restores
