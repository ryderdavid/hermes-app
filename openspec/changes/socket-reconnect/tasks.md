## 1. Connection resilience (hc-x79)

- [x] 1.1 Last-known-address DNS on the shared OkHttp clients, persisted in SharedPreferences; unit tests with a fake resolver
- [x] 1.2 `GatewaySocket.reconnectNow()`: abandon backoff or a stale attempt, reset the attempt counter; ping a silent Ready socket and replace it only if it stays silent; pure decision function with unit tests
- [x] 1.3 An attempt whose socket fails before `gateway.ready` ends at once; `awaitReady` timing out is an ordinary error, not a cancellation
- [x] 1.4 Call `reconnectNow()` on app foreground and on default-network available/changed

## 2. Say it's reconnecting (hc-x79)

- [x] 2.1 "Reconnecting to <server>…" with Try now on the Projects list, the project page's Chats and Board sections, and the full board, when the socket is not ready and nothing is shown yet
- [x] 2.2 A load that failed while waiting reloads by itself when the socket is ready again
- [x] 2.3 Material Expressive conformance check against openspec/specs/material-expressive-design: `LoadingIndicator` (uncontained, default `primary` on `surface`/`surfaceContainerLow`), `TextButton` "Try now" (48 dp touch target from the component), colour roles only, existing type and shape tokens; no deviations

## 3. Verify (hc-x79)

- [x] 3.1 Unit tests, assembleDebug and lint pass
- [ ] 3.2 On the Fold8: background the app during a DNS outage, return, and see it reconnect at once; Projects shows the reconnecting note, then loads (needs-device-check)
