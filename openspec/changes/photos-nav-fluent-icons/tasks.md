## 1. Inline HTML previews (hc-0cv)

- [x] 1.1 Auto-download and render `MEDIA:*.html` inline in `HtmlArtifactCard` with `24.dp` clip, floating Expand button, and loading/retry states
- [x] 1.2 Mount `ArtifactWebView` via `HostedView` (`MATCH_PARENT`), enable viewport sizing, and sync adaptive light/dark theme (`ArtifactHtml.inject`)
- [x] 1.3 Add `HostMessagesTest` unit tests for adaptive color-scheme detection and idempotency

## 2. Empty-chat badge fix (hc-gpb)

- [x] 2.1 Keep `MessageState` `Cookie9Sided` badge 1:1 square with responsive sizing and vertical scroll fallback under IME constraints
- [x] 2.2 Add unit tests for `EmptyStateSizing` badge scaling

## 3. Fluent icons & Google Photos-style M3E navigation (hc-5hl)

- [x] 3.1 Add `FluentIcons` Compose vector set (Regular/Filled, round chat bubble, home, folder, more, search, chat-add, folder-add, workspace icons)
- [x] 3.2 Add `enterAlways` top app bar mode to `HermesScaffold` and enable it on top-level screens
- [x] 3.3 Implement M3E floating bottom pill bar with contextual Search and right-side companion Create FAB in `MainShell` on compact screens (preserving rail on wide screens)
- [x] 3.4 Wire contextual New chat / New project actions and remove duplicate compact FABs and top-bar Search icons
- [x] 3.5 Add unit tests for `TopLevelChrome` contextual Search/Create rules

## 4. Verify

- [x] 4.1 Run `./gradlew :app:testDebugUnitTest :app:compileDebugKotlin` and `openspec validate photos-nav-fluent-icons`
- [ ] 4.2 On-device check (folded & unfolded): inline HTML preview, empty-chat IME badge, enterAlways header scroll, floating pill + contextual Search/Create (needs-device-check)
