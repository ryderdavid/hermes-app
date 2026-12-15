## 1. Logic
- [ ] 1.1 Session carries `cwd` and `project_id`
- [ ] 1.2 `ProjectChatCleanup`: automated filter, visible list, cleanup candidates, project membership (+ unit tests)
- [ ] 1.3 `GatewayApi.setArchived`, dashboard `sessions(archived, sources, cwdPrefix)` lists

## 2. UI
- [ ] 2.1 Archive above Delete in the chat menu, with Undo snackbar (project list and Chats tab)
- [ ] 2.2 Project overflow "Clean up" with a count preview, bulk archive, Undo
- [ ] 2.3 "Archived" chip with restore; "Show automated" chip
- [ ] 2.4 Restore on the global Archived chats screen

## 3. Verify
- [ ] 3.1 Checks pass (unit tests, assembleDebug, lint, contract check)
- [ ] 3.2 Test phone: worker chats hidden by default, Clean up count, archive + Undo, Archived chip restores
