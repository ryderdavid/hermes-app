## 1. Detect the pause
- [x] 1.1 `parseLostTurn` reads the `unknown` row and the held count from a `session.resume` snapshot (unit tests)
- [x] 1.2 The socket transport emits `ChatEvent.Paused` on every resume and after a send no turn picks up

## 2. Chat state and actions
- [x] 2.1 `ChatEvent.Paused` stops the turn and sets `ChatState.paused`; a turn starting clears it (unit tests)
- [x] 2.2 `discardLostTurn` calls `prompt.resolve_unknown` and runs the held messages (unit tests)

## 3. UI and live status
- [x] 3.1 `PausedCard` replaces the working line, with Discard and New chat, and scrolls into view
- [x] 3.2 `SessionActivity` drops paused chats from working (unit tests)
- [x] 3.3 Debug build checked on the test phone against the real paused session from the report
