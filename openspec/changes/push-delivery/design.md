# Design notes

- **A second service, not the turn keep-alive.** `TurnKeepAliveService` is `dataSync`, lasts
  one turn, and stops when the app comes to the front, when no turn runs and when the task is
  swiped away. Android (target 35 and later) limits a `dataSync` service to six hours in a
  day and refuses to start one from `BOOT_COMPLETED`. "Stay connected" is therefore its own
  service, `StayConnectedService`, of type `specialUse` with the required subtype text. The
  app is not distributed through Play, so no review of that type applies.
- **No second socket.** The service opens nothing itself. The workspace (one per process)
  already owns the socket, its 15-second ping, its backoff and the network-change reconnect
  (`ReconnectTriggers`). The service keeps the process alive and, when nothing has opened a
  workspace (after a boot, or when Android restarted the service), opens the last-used
  server. `ImprovementNotifier`, attached to every workspace, posts as it does with the app
  open. The service is `START_STICKY`.
- **Which server.** The app holds one workspace: the last-used server. A server without a
  socket (REST only) has nothing to hold; the row and the ongoing notification say that the
  15-minute check is used.
- **No double notices.** The socket path, the 15-minute worker and a push-triggered check all
  go through the per-server "seen" store; with a live workspace the worker only asks it to
  list again.
- **A refused start is not an error.** If Android refuses the foreground start (a process
  started in the background by a worker), the service is skipped and the 15-minute check
  carries on. Boot and app-update broadcasts are exempt from that refusal.
- **The extension seam.** `:app` cannot be a dependency of a library, so the interface lives
  in a third, tiny module, `:push-api` (`PushProvider`, `PushHost`). `:push-fcm` implements
  it and names its class in a manifest `<meta-data>`; the app reads the merged manifest and
  makes the class by reflection (`PushProviders.discover`). Chosen over `ServiceLoader`
  because the merged manifest is easy to inspect (the entry is there or it is not), needs no
  resource file that shrinking might drop, and one consumer keep rule covers R8. `:app` has
  no Firebase import.
- **No google-services plugin.** `:push-fcm` reads `google-services.json` in its own
  build script and compiles in the project id, sender id and, per package name, the app id
  and API key. At run time it starts Firebase from those values for the package it runs as
  (`.compose` or `.compose.dev`; the lab app has none, so Firebase is not offered there).
  `FirebaseInitProvider` is removed from the manifest and messaging auto-init is off: no
  token is made and nothing reaches Google until Firebase is chosen. Turning it off deletes
  the token.
- **Included only with a config.** `settings.gradle.kts` includes `:push-fcm` when
  `app/google-services.json` exists (or `-PhermesFcmConfig=<path>` names a file).
  `-PhermesFcm=true` fails the build when the file is missing; `-PhermesFcm=false` leaves the
  module out even when it is there. `google-services.json` is gitignored.
  `tools/push/dummy-google-services.json` is an obvious dummy for compiling and unit-testing
  the module where no real project exists.
- **Registration lives in the app.** The extension only yields a token. `PushRegistrar` does
  `PUT` and `DELETE /api/push/devices/{id}`, keeps which servers it registered with and when,
  registers again on a new token and once a day (`PushRefreshWorker`), and on turn-off deletes
  everywhere. A gateway that cannot be reached at turn-off is forgotten anyway: the deleted
  token makes Google report it unregistered, and the gateway drops it on its next send.
  The device id is 32 random characters, made once per install.
- **A message means "check now".** A data message with a known `type` enqueues one
  `ImprovementSyncWorker` for the registered servers, expedited on Android 12 and later
  (earlier versions need a foreground notification for expedited work; there it is an
  ordinary one-off). An unknown `type` is ignored.
- **A failed choice changes nothing.** Choosing Firebase stores the choice only after the
  gateway accepted the registration; a refusal (409) is shown in the gateway's own words.
