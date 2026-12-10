## 1. Contract and mock (hc-ul2)

- [x] 1.1 `docs/push-protocol.md` committed
- [x] 1.2 `tools/mock`: `GET /api/push`, `PUT` and `DELETE /api/push/devices/{id}` (400, 409, 204), `MOCK_PUSH*` switches, `GET /api/selfbuild/mock?start=<text>` to file a run from outside

## 2. Stay connected (hc-ul2)

- [x] 2.1 `DeliveryMode` and "Deliver updates" in Settings, Notifications; stored per phone; unit tests for the rows
- [x] 2.2 `StayConnectedService` (`specialUse`, sticky, own low-importance channel), opens the last-used server when none is open, notification follows the socket state
- [x] 2.3 Back after boot and after an app update (`StayConnectedBootReceiver`); a refused start falls back to the 15-minute check
- [x] 2.4 Emulator against the mock: on, app removed from recents, run filed at the mock, notified in about 2.5 s; network off and on; phone restarted; off stops the service. Screenshots `docs/self-build-screens/push-*.png`

## 3. Firebase extension (hc-ul2)

- [x] 3.1 `:push-api` (`PushProvider`, `PushHost`, discovery by manifest meta-data)
- [x] 3.2 `:push-fcm`, included only with a config file; no google-services plugin; `-PhermesFcm`, `-PhermesFcmConfig`; `google-services.json` gitignored; dummy config under `tools/push`
- [x] 3.3 `PushRegistrar`: register, new token, daily refresh, turn off; `PushApi` over the dashboard REST; unit tests, and tests against a MockWebServer that follows the contract
- [x] 3.4 A known message enqueues one check for the registered servers (`ImprovementSync.syncNow`)
- [x] 3.5 Verified by class listing: no Firebase or Play services class without the file; present with it; R8 release keeps the provider's name
- [x] 3.6 Emulator with the real project: token received, registered at the mock with `provider=fcm` and the project id; off sends DELETE
- [ ] 3.7 A real message delivered from the gateway with the app closed, then the notification (needs the gateway's service account)
- [ ] 3.8 On the Fold8: both modes over a day (battery, Doze, a token refresh)

## 4. Docs (hc-ul2)

- [x] 4.1 "Notifications" in `docs/self-build.md`; one line in CLAUDE.md Build & Test
