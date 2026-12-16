## 1. Spec

- [x] 1.1 Write this change (extends chat-needs-you); `openspec validate --strict`

## 2. Shared count

- [ ] 2.1 Failing unit tests for `needsYouSummary`: each source alone, combined, every PendingCardState, a chat in two sources counted once
- [ ] 2.2 `NeedsYouState.chats`, `NeedsYouSummary`, `needsYouSummary`, `PendingCardState.needsOwner`
- [ ] 2.3 `Workspace.workerQuestions` and `Workspace.needsYouSummary`

## 3. UI

- [ ] 3.1 Failing Robolectric Compose tests: Waiting build badge 1 and header 1; Building build no badge, card listed; build + question chat + worker question shows 3 on both
- [ ] 3.2 Home draws its Needs you section from the summary (inline sum removed); shell badge reads the summary count
- [ ] 3.3 Checks pass; debug build on the test phone shows the Home badge from Chats with a build ready to install
