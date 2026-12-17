## 1. Detect the pause
- [ ] 1.1 `parseLostTurn` reads the `unknown` row and the held count from a `session.resume` snapshot (unit tests)
- [ ] 1.2 The socket transport emits `ChatEvent.Paused` on every resume and after each send

## 2. Chat state and actions
- [ ] 2.1 `ChatEvent.Paused` stops the turn and sets `ChatState.paused`; a turn starting clears it (unit tests)
- [ ] 2.2 `discardLostTurn` calls `prompt.resolve_unknown` and runs the held messages (unit tests)

## 3. UI and live status
- [ ] 3.1 `PausedCard` replaces the working line, with Discard and New chat
- [ ] 3.2 `SessionActivity` drops paused chats from working (unit tests)
- [ ] 3.3 Debug build checked on the test phone
