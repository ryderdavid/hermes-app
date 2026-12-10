## 1. Floating pills on detail pages, shipped in 3.0.0-compose.14 (hc-awv)

- [x] 1.1 `HermesScaffold` draws floating lead and actions pills, a top fade, and a large headline that folds into the lead pill; `belowHeader()` pads content
- [x] 1.2 Chat uses the same pills over its transcript

## 2. Nav-tab bars and the footer content scrolls under (hc-9rh)

- [x] 2.1 `HermesScaffold(topLevel = true)`: full-width bar over the soft fade (45% light / 30% dark, 12dp fall-off); Home, Chats, Projects, More opt in
- [x] 2.2 `MainShell` compact: transparent `NavigationBar` overlaid on content with a mirrored fade; `LocalBottomBarInset` pads lists, FAB and snackbar

## 3. Smaller pill title (hc-drz)

- [x] 3.1 Lead pill title `titleSmall`; the large headline scales to it

## 4. Chat header and chat mark (hc-ep6)

- [x] 4.1 `chatHeaderMeta` pure function + unit tests (idle, running, reconnecting, disconnected, warm context)
- [x] 4.2 `Workspace.projectFolderFor` (draft project or cached project → sessions index)
- [x] 4.3 `ChatMark`: hash-picked shape and tone (Flutter-compatible hash), keyword topic icon, busy morph, connection colours, reduced motion; unit tests for the hash and topic match
- [x] 4.4 Chat header: line 2 meta, chat mark opens the chat menu (details + New chat, Rename, Refresh, Share transcript, Insert file); the title pill opens the same menu

## 5. Navigation area (hc-ck5)

- [x] 5.1 Edge-to-edge with transparent navigation bar and no contrast enforcement; chat bottom fade solid for the navigation inset

## 6. Verify

- [x] 6.1 Material Expressive conformance check against `openspec/specs/material-expressive-design` (design.md section) before the device build
- [x] 6.2 `./gradlew :app:testDebugUnitTest :app:assembleRelease` and `openspec validate floating-headers`
- [ ] 6.3 On-device check on the Fold8: nav-tab fades in light and dark, footer scroll-under, nav keys match the footer, detail-page fold, chat header line 2 and mark menu, mark morph while working (needs-device-check)
