# Design: floating headers

Mocks: `assets/floating-headers-v2.html` (detail-page fold, shipped in 3.0.0-compose.14) and `assets/chat-header-info-v8.html` (nav-tab bar, fades, chat header, chat mark, navigation area; approved).

## D1. Two header styles

- **Top-level (nav-tab) pages**: a full-width row: `titleLarge` title, optional `bodySmall` subtitle, trailing actions. It never hides. Behind it a vertical gradient: `surface` solid down to the bar's bottom edge, then `surface` at 45% (light) / 30% (dark) falling to transparent over 12dp. Dark starts lower because a dark fade over lighter cards reads as a shadow (Ryder, v5 to v7: the long fade "feels far above the content").
- **Detail pages**: the 3.0.0-compose.14 floating pills (back + title in a lead pill, actions in a second pill, large headline folding into the lead pill). The pill title is `titleSmall` (14sp).

`HermesScaffold(topLevel = true)` selects the first; the four `TopLevel` destinations pass it.

## D2. Footer that content scrolls under

On compact widths `MainShell` stops using `NavigationSuiteScaffold`'s bar: content fills the screen and a `NavigationBar` with a transparent container sits at the bottom over the same soft fade, mirrored (solid below the bar's top edge plus the system navigation inset). `LocalBottomBarInset` carries the bar height plus the navigation inset so `PaddingValues.belowHeader()` pads lists at the bottom, and `HermesScaffold` lifts its FAB and snackbar by it. Medium and wider widths keep `NavigationSuiteScaffold` (rail).

## D3. Navigation buttons

`enableEdgeToEdge(navigationBarStyle = SystemBarStyle.auto(Transparent, Transparent))` and `window.isNavigationBarContrastEnforced = false` (API 29+). What shows under the buttons is the app: the footer fade on top-level pages, `surface` elsewhere, the composer fade in chat, which is solid for the navigation inset.

## D4. Chat header

`chatHeaderMeta(...)` is a pure function returning ordered segments, unit-tested:
- connection Reconnecting or Disconnected: [status word, folder]
- running: [Working · elapsed, model, context]
- otherwise: [folder, model, context]

Context is "N% left" from `contextUsed/contextMax`, flagged warm above 80% used. Folder is the last path segment of the chat's project `primaryPath`, found through `Workspace.projectFolderFor(sessionId, draftProjectId)` (draft project directly; otherwise a cached project → session-id index from `projects()` + `projectSessionIds`). Chats outside a project show no folder. When the line overflows, the folder ellipsizes first (it is the only `weight(fill=false)` segment), then the model drops; context and status never drop.

## D5. Chat mark

`chatMarkStyle(id)` hashes the session id (chat key for drafts) exactly as the Flutter `chatMarkStyle` (×31 hash, then bit mixing) to pick one of eight `MaterialShapes` and one of three container tones. `matchChatTopic(title)` maps keywords to a Material rounded icon; no match shows the chat-bubble glyph. The mark is a 48dp touch target drawing a 44dp shape. Busy: `Morph` between consecutive shapes, slow rotation; reconnecting: warning fill, gentle scale pulse; disconnected: `error` fill, circle, still. Reduced motion (`LocalReducedMotion`/animator scale 0) holds the shape still. The connection is also spelled out in the meta line, so colour and motion are never the only cue. Content description: "Chat menu, <title>".

## Material Expressive conformance

- **Components**: `NavigationBar` (transparent container, a documented container-colour override), `Surface` pills, `IconButton`, `DropdownMenuPopup` + `DropdownMenuGroup` (the app's converted Expressive menu), `MaterialShapes` + `Morph` (Expressive shape library).
- **Tokens**: colour roles listed in the proposal; `titleSmall`, `titleLarge`, `bodySmall`, `headlineLarge`; `CircleShape`; motion from `MotionScheme.expressive()`.
- **Deviations**:
  1. No top app bar component: floating pills and a custom bar row, because M3's `TopAppBar` cannot let content scroll under a partly transparent edge; reason: Ryder's approved design (mock v2, v8).
  2. Fade alpha (45% light, 30% dark) and 12dp fall-off are not spec values; tuned with Ryder in mocks v6 and v7 ("softer" chosen).
  3. Navigation bar container transparent rather than `surfaceContainer`; reason: content scrolls under it (D2).
  4. Mark morph uses a slow rotation plus shape morph rather than the `LoadingIndicator` sequence; it follows the Flutter ChatMark behaviour Ryder asked to bring back.
- **Accessibility**: the mark and the pills are 48dp targets with labels; status words carry the connection state in text; reduced motion stops the morph and pulse; the meta line truncates the folder before dropping information and never drops status or context.
