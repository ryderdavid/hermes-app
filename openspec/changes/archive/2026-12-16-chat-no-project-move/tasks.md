## 1. Project lookup
- [x] 1.1 Workspace reports a lookup result (found / none / unknown) and takes a moved chat's new project into its cache
- [x] 1.2 The chat re-reads its project after a move

## 2. UI
- [x] 2.1 "No project" pill segment and menu detail row
- [x] 2.2 "Move to project…" menu item and project sheet
- [x] 2.3 Sidebar `project_membership` mutation through the chat transport; refusal as header toast

## 3. Tests
- [x] 3.1 No-project segment shows only after the lookup finished
- [x] 3.2 Moving sends `project_membership` and the meta shows the project's folder
