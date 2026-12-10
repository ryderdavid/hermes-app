# Floating headers: Expressive pills on detail pages, soft-fade bars on nav tabs, richer chat header (hc-awv, hc-9rh, hc-drz, hc-ep6, hc-ck5)

## Why

Ryder replaced the hide-on-scroll headers from `chat-polish` (hc-0lq) with headers that never leave the screen and let content scroll underneath. 3.0.0-compose.14 shipped floating pills on every page (hc-awv) without an OpenSpec change; this change records that work and the refinements Ryder approved on the device and in mocks v3 to v8:

1. **Nav-tab pages** (Home, Chats, Projects, More) read better with a traditional full-width bar, still never hiding, with content scrolling under it. No frosted glass: a short, soft fade below the bar, and the same fade above the bottom navigation bar, which stops being a solid block (hc-9rh).
2. **Detail pages** keep the floating lead pill (back + title) but the title is too big in the pill; a smaller title shows more of it, like ChatGPT (hc-drz).
3. **The chat header** shows only the chat name. There is room for the working folder, the selected model and the context left. The overflow button becomes the chat's own Expressive shape mark from the Flutter app, which opens the chat menu (hc-ep6).
4. **The Android navigation buttons** sit on a grey system scrim that does not match the footer (hc-ck5).

## What changes

- `HermesScaffold` gains a top-level style: a full-width bar (title + subtitle + actions) that never hides, over a soft fade; detail pages keep the floating pills and the title that folds into the lead pill.
- `MainShell` draws the compact bottom navigation bar over the content with a transparent container and a soft fade above it; content adds the bar's height to its bottom padding (`belowHeader()`) and scrolls underneath. Wide layouts keep the navigation rail.
- The lead pill title uses `titleSmall` (14sp) instead of `titleMedium` (16sp).
- Chat header line 2: folder (project chats only) · model · context left; "Working · 12s" replaces the folder; "Reconnecting" (warning) or "Disconnected" (error) replaces the model and context, as a coloured word with no dot. Context left turns warning-coloured above 80% used.
- The chat mark (hash-picked `MaterialShapes` shape and tonal container, topic icon from keyword matching, chat-bubble fallback) replaces the overflow button and, like the title pill, opens a menu with the chat details and New chat, Rename, Refresh, Share transcript, Insert file. It morphs while a turn runs, turns warning-coloured and pulses while reconnecting, and turns error-coloured and round, held still, when disconnected; reduced motion holds it still.
- Edge-to-edge without the system navigation-bar contrast scrim; the app's surface (and footer fade) shows under the navigation buttons.

**Components and tokens.** `TopAppBar`-equivalent row built from `Surface`/`Text`/`IconButton`; `NavigationBar` with a transparent container; `DropdownMenuPopup`/`DropdownMenuGroup` for the chat menu (the app's Expressive menu); `MaterialShapes` (`Cookie9Sided`, `Cookie6Sided`, `Cookie4Sided`, `Clover4Leaf`, `Clover8Leaf`, `Sunny`, `SoftBurst`, `Flower`) with `Morph` for the busy mark. Colour roles: `surface`, `surfaceContainerHigh` (pills), `primaryContainer`/`secondaryContainer`/`tertiaryContainer` (mark tones), `onSurfaceVariant` (meta line), the theme's warning and `error` roles (connection words). Type: `titleSmall` (pill title), `bodySmall` (meta), `titleLarge` (nav-tab bar title), `headlineLarge` (large detail headline). Shape: `CircleShape` pills. Motion: `MotionScheme.expressive()` springs; reduced motion disables the morph and pulse.

## Impact

- `ui/components/Scaffolds.kt`, `ui/components/Loadable.kt`, `ui/shell/MainShell.kt`, `MainActivity.kt`
- `ui/chat/ChatScreen.kt`, new `ui/chat/ChatHeader.kt`, new `ui/components/ChatMark.kt` (+ `ChatTopics`)
- `data/workspace/Workspace.kt` (folder lookup for a chat through its project)
- Top-level screens (`HomeScreen`, `ChatsScreen`, `ProjectsScreen`, `MoreScreen`) opt into the top-level style
- Supersedes the hide-on-scroll header requirement in the unarchived `chat-polish` change (group 4.1 and 4.2).
- No wire protocol or gateway API changes; the folder comes from existing project calls.
