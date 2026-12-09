# Native Jetpack Compose client

Owner decision 2026-12-09: rewrite the app in Jetpack Compose as a modern, cleanly laid out
Material 3 Expressive "harness" for the Hermes gateway.

## Why

The Flutter client has grown to ~145k lines with Flutter-side reimplementations of Material 3
Expressive (custom menus, springs, shape morphs, loading indicators) because Flutter 3.44 lags
the Compose Material 3 library. Compose Material 3 1.5 ships the Expressive components natively
(`MaterialExpressiveTheme`, `MotionScheme.expressive()`, `LoadingIndicator`, `MaterialShapes`,
button groups, floating toolbars, emphasized type), so a native client gets them for free and
tracks the spec as Google updates it.

## What changes

- New Gradle project under `compose/` (Kotlin 2.5, AGP 9.5, Compose BOM 2026.12, Material 3
  1.5.0, Navigation 3, Material 3 adaptive). Package `com.ryderdavid.hermes`.
- Installs beside the Flutter app as `com.ryderdavid.hermes_you.compose` (`.dev` for debug)
  until it reaches parity; the switch-over to `com.ryderdavid.hermes_you` (same signing key,
  higher versionCode) is a later change.
- Same gateway protocol as the Flutter client (`compose/docs/gateway-protocol.md`): the
  desktop gateway WebSocket (JSON-RPC 2.0) when configured, else the OpenAI-compatible SSE
  stream; gateway REST for sessions and history; dashboard REST for cron, models, skills,
  memory and search.
- Screens: welcome and server setup, servers, Home (attention digest), Chats, Projects, Chat
  (transcript, markdown, tool activity, approval/clarify/secret cards, composer with model
  picker and attachments), Cron, Skills, Memory, Keys, Settings, Appearance, About.
- Android: notifications for finished replies and requests (Approve/Deny actions), a
  data-sync foreground service while turns run in the background, share target, launcher
  shortcut.

## M3 Expressive components and tokens

`MaterialExpressiveTheme` with dynamic colour (wallpaper), seeded `TonalSpot` fallback via
MaterialKolor, pure-black option; `MotionScheme.expressive()` springs; M3 type scale plus the
emphasized styles in Google Sans Flex; shape scale 4/8/12/16/28dp; `NavigationSuiteScaffold`
(bar → rail by window size); `ListDetailSceneStrategy` for Chats on wide windows;
`LargeFlexibleTopAppBar`; `LoadingIndicator` / `ContainedLoadingIndicator`; `MaterialShapes`
marks; connected `ButtonGroup`s; `SplitButton`; `FloatingActionButtonMenu`; `HorizontalFloatingToolbar`;
segmented list groups (24dp outer, 4dp inner corners, 2dp gaps).

## Parity features (owner goal, 2026-12-09: complete rewrite)

The first cut left these out; the owner's goal is a complete rewrite, so they are in scope:

- Agent threads (subagent runs) and project boards (Beads kanban, issue view, execution).
- Canvas artifacts, A2UI surfaces, Vega-Lite charts and MCP Apps, rendered in a sandboxed
  WebView host with the same trust tiers as the Flutter client.
- Remote files browser, chat spaces, Gemini routes settings.
- Turn recovery: a turn interrupted by a dropped socket resumes or settles on reconnect.
- Encrypted config backup and restore, compatible with the Flutter backup format.
- Dictation in the composer and read-aloud (TTS) with a voice picker.
- Settings parity: notification kinds and hidden content, session sources filter, message
  metadata toggle, update check against fork releases.
