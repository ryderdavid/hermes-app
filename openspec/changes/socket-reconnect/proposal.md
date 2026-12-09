# Socket reconnect: remember the address, reconnect at once, say so (hc-x79)

## Why

The phone reaches the Mac gateway over Tailscale by name
(`https://mac-studio.<tailnet>.ts.net:9119`). The phone's Tailscale DNS fails now and then
("Unable to resolve host"), while the Mac's Tailscale address stays reachable. The phone's
logcat showed what followed:

- The gateway socket backed off up to 30 s between attempts and kept that backoff when the
  app came back to the foreground or the network came back.
- After a pause in the background mid-attempt, the app waited for the stale attempt to time
  out (15 s) before a fresh attempt connected in under a second.
- A screen waiting on the socket (Projects, the project page's chats and board) showed a bare
  spinner, so a lost connection looked like slow loading. A 20 s wait that ran out left the
  spinner turning for good (the timeout was swallowed as a cancellation).

## What changes

- **Last known address.** When the system cannot resolve the server's name, the app uses the
  addresses that name last resolved to. They are kept on the phone, so this also works after
  a cold start. TLS still checks the certificate against the server's name.
- **Reconnect at once.** When the app comes to the foreground, when the phone's default
  network becomes available or changes, and when the person taps "Try now", a socket that is
  not connected drops its backoff wait or its stale attempt and tries again straight away,
  with the backoff reset. A connected socket that has been silent for over 20 s is pinged;
  only if nothing comes back within 3 s is it replaced. A healthy socket is never torn down.
  An attempt whose socket fails before the gateway is ready ends at once instead of waiting
  out the 15 s ready timeout.
- **Say it's reconnecting.** Where a screen waits on the socket and has nothing to show yet,
  it says "Reconnecting to <server>…" with a **Try now** text button, instead of a bare
  spinner: the Projects list (full page), the project page's Chats section and its Board
  section (inline notes), and the full board. When the socket is back, a load that failed
  while waiting reloads by itself.

M3 Expressive: `LoadingIndicator` (the morphing shape loader) beside the note,
`TextButton` for "Try now" (a low-emphasis action, M3 buttons guidance), the section's
existing `surfaceContainerLow` note surface with `extraLarge` shape, `bodyLarge` /
`headlineSmallEmphasized` type, colours from `MaterialTheme.colorScheme` only. No new motion.

## Impact

- `core/network/LastKnownAddressDns.kt` (new), `core/network/Http.kt`,
  `core/network/GatewaySocket.kt`, `data/workspace/Workspace.kt`,
  `ReconnectTriggers.kt` (new), `AppContainer.kt`, `HermesApplication.kt`.
- UI: `ui/components/States.kt`, `ui/projects/ProjectsScreen.kt`, `ui/boards/BoardSection.kt`,
  `ui/boards/ProjectBoardScreen.kt`.
- No protocol change. `ACCESS_NETWORK_STATE` is already in the manifest.
