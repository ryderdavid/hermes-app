## 0. Gate
- [x] 0.1 Owner picks switch placement on the mock board (composer pill)

## 1. Implementation
- [x] 1.1 KanbanSource.createTask takes goal_mode, skills, workspace_kind (+ unit test on the request body)
- [x] 1.1b Hide the microphone button in every composer (keep voice code; don't pass/render voiceInput)
- [x] 1.2 Autopilot switch in the composer for new project chats with a board
- [x] 1.3 Send with Autopilot on creates the card, links it to the chat, titles the chat
- [x] 1.4 Live autopilot card in the chat (steps, id, worker thread, Stop); later messages post as comments
- [x] 1.5 Ready-to-test and needs_input states mark the chat Needs you (chat + list), with Install / Send back / Answer & resume
- [x] 1.6 Unit tests for the routing and the state mapping
- [x] 1.7 Autopilot pill in the project page's message box (shell composer): its kickoff carries autopilot and the new chat creates the card (+ unit test for the kickoff routing) (hermes-app-5nz)

## 2. Skill (hermes-dev-loop, separate bead)
- [x] 2.1 Autopilot worker procedure: full process, owner-free calls recorded in the spec, finish with dev_offer_app_build (dev-loop 0.2.1, card t_9706a727)
- [x] 2.2 Handoff questions in chat use clarify instead of plain text (dev-loop 0.2.1, card t_9706a727)

## 3. Verify
- [ ] 3.1 Device check on the test phone: send a small autopilot request end to end
