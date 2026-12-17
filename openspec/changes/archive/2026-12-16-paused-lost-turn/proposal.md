## Why
When Hermes restarts in the middle of a turn, the gateway cannot tell whether that turn finished. It pauses the chat (`unknown_execution`): the lost turn is held as an `unknown` admission, and every later message is saved behind it but not run until someone discards the lost turn or resets. The app had no idea. It kept showing the working line with a ticking timer and marked the chat Working on Chats and Home. The owner's next message ("Are you stuck?") sat queued under a spinner with no agent running. Typing `/discard` would not help either: the app sends slash commands through `prompt.submit`, so that would queue behind the pause too.

## What Changes
- The chat reads the pause from the gateway's `session.resume` snapshot (`pending` rows with `status: "unknown"`, and the `queued` rows held behind them). It checks on every bind and reconnect, and after a send when no turn starts within 2.5 s.
- A paused chat shows a paused card instead of the working line. The card says the last turn's outcome is unknown and how many messages are held. **Discard** drops the lost turn through `prompt.resolve_unknown`, the verb Desktop's Discard uses (it never re-runs the lost input), and the held messages then run. **New chat** starts a fresh chat, which is what the gateway's `/reset` advice means.
- A paused chat is not working: its turn stops (no timer), Home's Running list drops it, and its Chats row has no Live pill. This holds even though `session.active_list` reports it `starting`, because it has queued rows.

## Impact
- `data/chat`: `LostTurn`, `parseLostTurn`, `ChatEvent.Paused`, `ChatState.paused`, `ChatController.discardLostTurn`, `ChatTransport.resolveLostTurn` and its socket implementation.
- `data/workspace`: `SessionActivity` takes the app's paused chats and does not count them as working.
- `ui/chat`: `PausedCard` replaces the working line while the chat is paused.
- Gateway: none (stock, read only).
- Limit: a paused chat the app has not opened since it started still shows Live on Chats. The gateway's `session.active_list` says `starting` for it, and no read-only verb tells the app it is paused without attaching to it.
