# Design

## Architecture

Single `:app` module, layered by package:

- `core/model`: immutable domain types (`Connection`, `Session`, `TranscriptItem`, `ToolActivity`,
  `PendingRequest`, `CronJob`, `ModelProvider`, `Project`).
- `core/json`, `core/network`: lenient JSON helpers; OkHttp clients `GatewayApi` (Bearer REST),
  `DashboardApi` (three auth modes, single-flight login, retry on 401) and `GatewaySocket`
  (ticket, `gateway.ready` handshake, `client.capabilities`, 15 s ping / 45 s silence, jittered
  1–30 s backoff, server requests never answered with -32601).
- `data/chat`: `ChatTransport` (socket or SSE) → normalized `ChatEvent`s → `ChatController`
  (a reducer that owns one chat's `StateFlow<ChatState>`). Controllers live in the
  `Workspace` scope, not the screen, so turns keep streaming after the person leaves a chat.
- `data/workspace`: `Workspace` = one saved server: clients, socket, open chats, aggregated
  running turns and pending requests.
- `data/connections`, `data/prefs`, `data/secure`: DataStore for metadata and settings; secrets
  sealed with an AES-256-GCM Android Keystore key (`SecretBox`).
- `ui/*`: Compose screens with `ViewModel`s exposing `StateFlow` UI state; manual DI through
  `AppContainer` (no Hilt, to keep builds fast and the graph explicit).
- `service/*`: notifications, approval actions, keep-alive service.

Navigation 3 back stack (`NavDisplay`) with a `ListDetailSceneStrategy`, inside a
`NavigationSuiteScaffold` for the four top-level destinations (Home, Chats, Projects, More).

## Material Expressive conformance

- Theme: `MaterialExpressiveTheme`, `MotionScheme.expressive()` (spatial springs may overshoot,
  effects springs don't), colour roles only. Status colours (success/warning) that the scheme
  has no role for live in `LocalHermesColors`, tuned per brightness — deviation carried over
  from the Flutter `HermesTokens`.
- Shapes: M3 corner scale; segmented groups use 24dp/4dp/2dp from the M3 Expressive lists
  guidance; empty states use `MaterialShapes.Cookie9Sided`.
- Type: M3 scale in Google Sans Flex (bundled variable font, OFL); emphasized styles one
  weight step up — the weight choice is ours (the spec defines emphasized as heavier, not by
  how much).
- Components: `NavigationSuiteScaffold`, `LargeFlexibleTopAppBar`, `LoadingIndicator`,
  `ButtonGroup`, `SplitButton`, `FloatingActionButtonMenu`, `HorizontalFloatingToolbar`,
  `ModalBottomSheet`, `SegmentedButton`, `Switch`, `ListItem`. The chat composer is a custom
  surface (no M3 component covers a multi-line chat composer); it is built from
  `surfaceContainerHigh`, the extraLarge shape and standard `IconButton`s/`FilledIconButton`s.
- Accessibility: 48dp touch targets, roles for toggleable rows, content descriptions on icon
  buttons, reduced motion respected through the motion scheme.
