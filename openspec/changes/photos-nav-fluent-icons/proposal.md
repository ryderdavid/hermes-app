# Google Photos-style navigation, M3E floating pill, Fluent icons, inline HTML previews, and empty-chat fix (hc-5hl, hc-gpb, hc-0cv)

## Why

1. **Empty-chat badge squash (`hc-gpb`)**: Opening the keyboard on an empty chat shrinks the vertical space above the composer so `MessageState`'s `96.dp` `Cookie9Sided` surface gets clamped vertically while staying `96.dp` wide, flattening it into an oval and clipping the title/body.
2. **Iconography (`hc-5hl`)**: Ryder wants Microsoft Fluent-style icons—specifically a round chat bubble icon—across top-level navigation, chat lists, empty states, and primary actions instead of Material's rectangular chat bubble.
3. **Google Photos-inspired top-level chrome (`hc-5hl`)**: Exploring a more spacious top-level layout where the top header scrolls smoothly out of view on scroll down and returns immediately on scroll up (`enterAlways`), while compact bottom navigation becomes an M3 Expressive floating pill bar with contextual Search inside the pill and a contextual companion Create FAB beside it on the right (approved in `assets/hermes-photos-nav-fluent-v2.html`).
4. **Inline HTML previews (`hc-0cv`)**: `MEDIA:*.html` artifacts previously rendered only as a tap-to-open card, and `ArtifactPage` mounted bare `WebView` without `MATCH_PARENT` layout params, collapsing viewport-height HTML pages to `0px`.

## What changes

- **Inline HTML previews (`hc-0cv`)**: `HtmlArtifactCard` auto-downloads and renders `MEDIA:*.html` inline in a chromeless `24.dp`-rounded preview with a floating Expand button (`SurfaceWorkspaceDialog`), mounted via `HostedView` (`MATCH_PARENT`) with adaptive light/dark theme sync.
- **Empty-chat badge sizing (`hc-gpb`)**: `MessageState` keeps its `Cookie9Sided` badge strictly square (`aspectRatio(1f)`), scales it down cleanly when vertical space is tight (e.g., IME open), and allows vertical scrolling so content is never squashed or clipped.
- **Fluent icons (`hc-5hl`)**: Add `FluentIcons` Compose `ImageVector` set (Regular + Filled, including round chat bubble `ChatRegular`/`ChatFilled`, `ChatAddFilled`, `Home`, `Folder`, `FolderAdd`, `More`, `Search`, and key workspace icons) and wire them across top-level tabs, chat lists, empty states, and More.
- **Google Photos `enterAlways` header + M3E floating bottom bar (`hc-5hl`)**:
  - Top-level screens (`Home`, `Chats`, `Projects`, `More`) use `TopAppBar` with `TopAppBarDefaults.enterAlwaysScrollBehavior()` so the header scrolls out of view and reappears immediately when scrolling back up.
  - On compact screens (`TopLevel` destinations), `MainShell` displays a floating M3 Expressive stadium pill bar with the 4 tabs + a contextual **Search** icon (visible on Home, Chats, and Projects; hidden on More) and a companion **Create** FAB to the right of the pill (New chat on Home/Chats, New project on Projects, hidden on More).
  - Wide/unfolded screens keep the `NavigationRail` and screen-level actions without duplicate FABs.

## Impact

- `ui/artifacts/HtmlArtifactViews.kt`, `ui/webhost/ArtifactWebView.kt`
- `ui/components/States.kt`, `ui/components/Scaffolds.kt`, `ui/components/FluentIcons.kt`
- `ui/shell/MainShell.kt`, `ui/shell/HermesNavDisplay.kt`
- `ui/home/HomeScreen.kt`, `ui/chats/ChatsScreen.kt`, `ui/projects/ProjectsScreen.kt`, `ui/more/MoreScreen.kt`, `ui/chat/ChatScreen.kt`
- No wire protocol or gateway API changes.
