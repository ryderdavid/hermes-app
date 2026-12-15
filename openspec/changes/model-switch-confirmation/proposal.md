## Why
Picking Claude Opus 5.5 in a long Gemini chat did nothing on the server: Hermes guards some switches (an expensive model, or a large cached context the switch re-sends) and answers `session.mutate` with `status: confirmation_required`. The app showed that as a passing error but kept the new model in the pill, so the chat kept running (and failing) on Gemini while it looked like Opus.

## What Changes
- A guarded switch opens a dialog with Hermes's own warning: **Switch anyway** re-sends the same mutation with `payload.confirm` = Hermes's token (stock's `GatewayMutations` protocol); **Keep current model** leaves the chat as it is.
- The model pill shows a pick only once Hermes has it. A refused, cancelled or failed switch puts back the model the chat still runs.
- A new chat started with a model waits for the answer before its first message.
