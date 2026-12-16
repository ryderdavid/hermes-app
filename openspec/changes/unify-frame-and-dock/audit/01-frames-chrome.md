# UI audit 01: screen frames, bottom chrome, insets, FABs

Repo `/Users/ryder/Code/hermes-app`, branch `main` @ `d799ceb`. Read-only: nothing built, run or changed.
All paths are relative to `app/src/main/java/com/ryderdavid/hermes/` unless they start with `test/`.

**How this was checked.** Every claim below comes from reading the source and ripgrep over `app/src/main` and `app/src/test` (there is no `app/src/androidTest`). Nothing was run on a device or in Robolectric. Items that depend on Compose inset-consumption behaviour at runtime are marked **(by reading, not run)**.

## 0. How the chrome works today (verified)

- **The dock is a solid bar, not a floating one.** `HermesNavBar` paints `colorScheme.surface` behind an M3 `NavigationBar`, 64dp (labels off) or 80dp, plus the system navigation inset (`ui/shell/MainShell.kt:566-574`, `:549`). Lists can only look like they pass "under" it if something draws a fade above its top edge.
- **Who draws that fade.** The shell draws one gradient per dock (`MainShell.kt:414-422`), height `max(spec, solidFloor + 28dp)` (`:393-397`), and skips it when `screenOwnsComposer = top is HomeRoute || top is ChatRoute` (`:392`, `:414`).
- **Bottom inset handed to screens** (`LocalBottomBarInset`, `MainShell.kt:332-337`, provided `:381`):
  - Chat with the nav row showing: nav row height only (`navRowPx`).
  - Any other route with a dock: the whole dock (`dockPx` = optional composer or FAB + nav row), measured at `:428`.
  - Rail/drawer layouts: the system navigation inset.
  - Otherwise 0.
- **Pushed pages zero it again.** `HermesScaffold` (non-`topLevel`) provides `LocalBottomBarInset = 0.dp` to its content (`ui/components/Scaffolds.kt:316`). `TopLevelScaffold` passes the shell's value through (`:408`, `:413`).
- **Route rules** (`MainShell.kt:196-211`), on compact width:
  - Nav bar visible: the 5 tabs, `ProjectRoute`, `ProjectBoardRoute`, `ChatRoute` (`:196-197`). At medium width and above it is a rail on every route.
  - Shell quick Composer: Chats tab and `ProjectRoute` (`:199-203`).
  - Stacked New Project FAB: Projects tab (`:205-208`).
  - Nav row hidden while the keyboard is up: Chat, Project, Home, Chats (`:210-211`).
- **Notifications.** No bottom snackbar exists anywhere. `HermesScaffold`, `TopLevelScaffold`, `ChatScreen` and `KanbanWorkerThreadScreen` each turn their `SnackbarHostState` into a header-pill toast (`Scaffolds.kt:273-274`, `:409-410`; `chat/ChatScreen.kt:482-483`; `boards/KanbanWorkerThreadScreen.kt:188-189`). No `SnackbarHost(` call and no `Toast.makeText` in `ui/`.

## 1. Route inventory

One row per `entry<>` in `ui/shell/HermesNavDisplay.kt:119-160` (40 routes). "Nav bar?" is for compact width (phones).

Frame key: **TLS** = `HermesScaffold(topLevel = true)` → `TopLevelScaffold` (`Scaffolds.kt:398`). **HS-c** = `HermesScaffold`, collapsible large title. **HS-f** = `HermesScaffold(collapsible = false)`, always-folded pill. **raw** = material3 `Scaffold` used directly.

Bottom padding key: "N + inset" = magic N dp passed to `PaddingValues.belowHeader()`, which adds `LocalBottomBarInset` (`Scaffolds.kt:186-194`). "N + sysnav" = magic N dp, and the list viewport is also cut by the Scaffold's system-bar padding through `Modifier.padding(padding)` (so the list ends at the system navigation area and does not draw under it).

### Tabs

| Route (NavDisplay line) | Screen file:line | Frame | Header | Bottom padding | Bottom fade | FAB / launcher | IME | Nav bar? |
|---|---|---|---|---|---|---|---|---|
| HomeRoute (119) | `ui/home/HomeScreen.kt:233` | TLS | Floating pills, greeting + server menu | Measured: `bottomBar + composerSpace + 16` then `.belowHeader()` adds the inset a second time (`:257`) | **None by default.** Own `SoftEdge` only when `showComposerBox` (`:404-406`); shell skips (`MainShell.kt:392`) | **None on phones.** Own FAB (rounded 20dp, primary) hidden when `LocalHasFloatingBottomBar` (`:424-434`); own Composer box only when unfolded, draft present or "Stacked bar" style (`:250`) | Reads `WindowInsets.ime`, lifts box by `max(bottomBar, ime) + 8` (`:247`, `:411`); shell hides nav row | Yes |
| ChatsRoute (120) | `ui/chats/ChatsScreen.kt:288` | TLS | Floating pills, tab icon | 96 + inset (`:323`); inset = dock incl. shell Composer | Shell scrim | Shell quick Composer (`MainShell.kt:430-504`); own circle 58dp FAB only without a dock (`:297-305`) | Shell: dock has `imePadding` (`MainShell.kt:413`), nav row hidden | Yes |
| ProjectsRoute (121) | `ui/projects/ProjectsScreen.kt:154` | TLS | Floating pills, tab icon | 104 + inset (`:189`); inset = dock incl. FAB | Shell scrim | Shell stacked circle 58dp primary FAB (`MainShell.kt:505-521`), action registered through `LocalNewProjectAction` (`:150-153`); own extended FAB only without a dock (`:159-163`) | None; nav row is not hidden, dock rides above keyboard | Yes |
| ArtifactsRoute (122) | `ui/artifacts/ArtifactsScreen.kt:187` | TLS | Floating pills, tab icon | 104 + inset (`:206`); no FAB to clear | Shell scrim | None | None | Yes |
| MoreRoute (123) | `ui/more/MoreScreen.kt:53` | TLS | Floating pills, tab icon | 104 + inset (`:61`); no FAB to clear | Shell scrim | None | None | Yes |

### Pushed pages that keep the nav bar

| Route (line) | Screen file:line | Frame | Header | Bottom padding | Bottom fade | FAB / launcher | IME | Nav bar? |
|---|---|---|---|---|---|---|---|---|
| ProjectRoute (124) | `ui/projects/ProjectsScreen.kt:627` | HS-f | Floating pills, back | 136 + sysnav (`:677`, `:669`); inset is zeroed, so 136 is a guess at the dock height | Shell scrim | Shell quick Composer; own extended FAB only without a dock (`:661-665`) | Shell: dock `imePadding`, nav row hidden | Yes |
| ProjectBoardRoute (150) | `ui/boards/ProjectBoardScreen.kt:189` | HS-f | Floating pills, back | sysnav only (`:199`); columns use 12 or 16dp (`:312`, `:342`); nothing accounts for the nav row | Shell scrim | None (New card is a header action, `:195`) | None; nav row not hidden | Yes |
| ChatRoute (127) | `ui/chat/ChatScreen.kt:484` | raw `Scaffold`, `contentWindowInsets = 0` (`:487`) | Own `SymmetricalChatTopBar` (`:782`, in `ui/chat/ChatHeader.kt`) + own `HeaderScrim` call (`:713`); header inset hand-written as `statusTop + 68.dp` (`:495`) | Measured: `composerArea + 8` (`:122`, `:521`, `:567`); composer padded by `LocalBottomBarInset + 8` (`:833-850`) | Own gradient (`:814-832`); shell skips | Own Composer; 44dp scroll-to-latest button (`:693-709`) | `imePadding` on root Box (`:496`); shell hides nav row | Yes |

### Pushed pages without the nav bar (compact)

| Route (line) | Screen file:line | Frame | Header | Bottom padding | Bottom fade | FAB | IME | Nav bar? |
|---|---|---|---|---|---|---|---|---|
| SearchRoute (125) | `ui/chats/SearchScreen.kt:99` | raw `Scaffold` | M3 `TopSearchBar` in `topBar` slot (`:100-115`); content does not scroll under it | 16, no `belowHeader` (`:123`); sysnav via `padding(padding)` (`:117`) | None | None | None | No |
| ArchivedRoute (126) | `ui/chats/SearchScreen.kt:142` | HS-c | Collapsing title | 32 + sysnav (`:147`) | None | None | None | No |
| CronRoute (130) | `ui/cron/CronScreens.kt:95` | HS-c | Collapsing title | 104 + sysnav (`:109`) | None | Extended FAB in Scaffold slot (`:99-101`) | None | No |
| CronEditRoute (131) | `ui/cron/CronScreens.kt:216` | HS-f | Folded pill | 16 all round (`:218`) | None | None | `.padding(padding).imePadding()` (`:218`) | No |
| CronRunsRoute (132) | `ui/cron/CronScreens.kt:284` | HS-c | Collapsing title | 32 + sysnav (`:287`) | None | None | None | No |
| SkillsRoute (133) | `ui/workspace/WorkspaceScreens.kt:66` | HS-c | Collapsing title | 32 + sysnav (`:69`) | None | None | None | No |
| MemoryRoute (134) | `ui/workspace/WorkspaceScreens.kt:96` | HS-c | Collapsing title | 32 + sysnav (`:101`) | None | None | None | No |
| KeysRoute (135) | `ui/workspace/WorkspaceScreens.kt:122` | HS-c | Collapsing title | 32 + sysnav (`:129`) | None | None | None | No |
| SettingsRoute (136) | `ui/settings/SettingsScreens.kt:123` | HS-c | Collapsing title | 32 + sysnav (`:126`) | None | None | None | No |
| AppearanceRoute (137) | `ui/settings/SettingsScreens.kt:209` | HS-c | Collapsing title | 32 + sysnav (`:212`) | None | None | None | No |
| AboutRoute (138) | `ui/settings/SettingsScreens.kt:381` | HS-c | Collapsing title | 32 + sysnav (`:384`) | None | None | None | No |
| ServersRoute (139) | `ui/servers/ServersScreen.kt:39` | HS-c | Collapsing title | 96 + sysnav (`:48`) | None | Extended FAB (`:42-44`) | None | No |
| ServerEditRoute (140) | `ui/servers/ServerEditScreen.kt:85` | HS-f | Folded pill | form padding | None | None | `.padding(padding).imePadding()` (`:102-103`) | No |
| FilesRoute (141) | `ui/files/FilesScreen.kt:239` | HS-c | Collapsing title | List: 32 + sysnav (`:284`, `:246`). Preview: action row adds `navigationBarsPadding()` inside the already padded Box (`:374`) | None | None | None | No |
| SpacesRoute (142) | `ui/spaces/SpacesScreen.kt:96` | HS-c | Collapsing title | 104 + sysnav (`:104`) | None | Extended FAB (`:100`) | None | No |
| GeminiRoute (143) | `ui/gemini/GeminiSettingsScreen.kt:251` | HS-f | Folded pill | 32 + sysnav (`:267`) | None | None | None, though it has text fields (`:396`, `:479`, `:555`) | No |
| SessionSourcesRoute (144) | `ui/spaces/SpacesScreen.kt:362` | HS-c | Collapsing title | 32 + sysnav (`:365`) | None | None | None | No |
| NotificationSettingsRoute (145) | `ui/settings/NotificationSettingsScreen.kt:109` | HS-c | Collapsing title | 32 + sysnav (`:112`) | None | None | None | No |
| VoiceSettingsRoute (146) | `ui/voice/VoicePickerScreen.kt:85` | HS-c | Collapsing title | 32 + sysnav (`:111`) | None | None | None | No |
| DefaultModelRoute (147) | `ui/settings/DefaultModelScreen.kt:100` | HS-c | Collapsing title | 96 + sysnav (`:114`) | None | Conditional extended FAB (`:105-111`) | None | No |
| ProvidersRoute (148) | `ui/settings/ProvidersScreen.kt:158` | HS-c | Collapsing title | **120** + sysnav (`:162`); no FAB in the file | None | None | None | No |
| ThreadRoute (149) | `ui/threads/ThreadScreen.kt:89` | HS-f | Folded pill | 16 (`:102`); reply bar is a fixed row below the list, with `navigationBarsPadding()` (`:245`) | None (list ends in a hard edge at the reply bar) | None | `.padding(padding).imePadding()` (`:99`) | No |
| KanbanCardRoute (151) | `ui/boards/KanbanCardScreen.kt:153` | HS-f | Folded pill | 32 + sysnav (`:489`, `:214`) | None | None | Own helper: `keyboardOverlap(ime, alreadyPadded)` shrinks the list (`:259-261`, `:482-488`) | No |
| KanbanWorkerThreadRoute (152) | `ui/boards/KanbanWorkerThreadScreen.kt:190` | raw `Scaffold`, `contentWindowInsets = 0` (`:205`) | Own `WorkerThreadTopBar` in `topBar` slot (`:191-202`, defined `:322`): `statusBarsPadding`, 44dp circles, `surfaceContainerHigh`; content does not scroll under it, no `HeaderScrim` | Measured: `chatListBottomPaddingDp(composerArea)` (`:226`); composer uses `navigationBarsPadding()` + 10 (`:254-258`) | Own gradient (`:230-246`) | Own Composer (steer) | `imePadding` on root Box (`:207`) | No |
| SurfacesSettingsRoute (153) | `ui/surfaces/SurfacesSettingsScreen.kt:39` | HS-c | Collapsing title | 32 + sysnav (`:42`) | None | None | None | No |
| IntelligenceRoute (154) | `ui/assist/IntelligenceScreen.kt:91` | HS-c | Collapsing title | 32 + sysnav (`:103`) | None | None | None | No |
| ExtensionsRoute (155) | `ui/extensions/ExtensionsScreen.kt:110` | HS-c | Collapsing title | 32 + sysnav (`:118`) | None | None | None | No |
| ExtensionRoute (156) | `ui/extensions/ExtensionsScreen.kt:217` | HS-c | Collapsing title | 32 + sysnav (`:234`) | None | None | None | No |
| McpAppsRoute (157) | `ui/mcp/McpAppsSettingsScreen.kt:76` | HS-c | Collapsing title | 32 + sysnav (`:85`) | None | None | None | No |
| MindMapsRoute (158) | `ui/mindmap/MindMapsScreen.kt:59` | HS-c | Collapsing title | 104 + sysnav (`:77`) | None | Extended FAB, only when the list is non-empty (`:63`) | None | No |
| MindMapRoute (159) | `ui/mindmap/MindMapScreen.kt:131` | HS-f, `contentWindowInsets = 0` (`:136`), ignores Scaffold padding (`:187`) | Folded pill | Own: reads `WindowInsets.navigationBars`; outline uses `navBottom + 320.dp` (`:189-194`) | None | Own bottom toolbar, padded by `ime ∪ navigationBars` + 12 (`:227-232`) | Own: `windowInsetsPadding(ime.union(navigationBars))` (`:230`); canvas reads `WindowInsets.ime` (`mindmap/MindMapCanvas.kt:166`) | No |
| DevelopmentRoute (160) | `ui/devloop/DevelopmentScreen.kt:110` | HS-c | Collapsing title | 104 + sysnav (`:113`); no FAB in the file | None | None | None | No |

### Full-screen surfaces that are not routes

| Surface | File:line | Frame |
|---|---|---|
| Server folder picker (Dialog) | `ui/files/ServerFolderPicker.kt:84-101` | raw `Scaffold` + M3 `TopAppBar` + `bottomBar` with `navigationBarsPadding()` |
| Surface workspace (Dialog) | `ui/surfaces/SurfaceWorkspace.kt:62-70` | `Surface` + `Column` + M3 `TopAppBar`; body `navigationBarsPadding().imePadding()` |
| Onboarding | `ui/onboarding/OnboardingFlow.kt:67` | Plain `Box` with `safeDrawingPadding()` |

## 2. Inconsistencies

Each item: evidence, what the user sees, one-line direction.

1. **Home has no bottom fade.** The shell skips its scrim for Home (`MainShell.kt:392`, `:414`) on the assumption Home draws its own, but Home draws `SoftEdge` only when `showComposerBox` (`home/HomeScreen.kt:404-406`), which is false by default (`:250`; default style `MorphingFab`, `data/prefs/Appearance.kt:38`; folded, `:176`).
   - User sees: Home's cards are cut off in a straight line at the top of the nav bar; on Chats, Projects, Artifacts and More they fade out.
   - Direction: one owner for the dock fade, with no per-route opt-out.
2. **Home has no new-chat launcher on phones.** The morphing FAB is gated on `!LocalHasFloatingBottomBar` (`home/HomeScreen.kt:424`), which is true whenever the nav row shows (`MainShell.kt:331`, `:382`). `shouldShowShellComposer` is false for Home (`MainShell.kt:202`; the test comment at `test/.../ui/shell/BubbleBarDockTest.kt:145` says "Home has its own composer"). The Composer only appears after a Knowledge starter is picked (`HomeScreen.kt:357-360`), when a saved draft exists, or with the "Stacked bar" setting (`settings/SettingsScreens.kt:295-301`).
   - User sees: no button or box to start a chat on Home, and the "Floating button" appearance option shows no button.
   - Direction: decide one launcher per tab in the shell and remove the per-screen gates.
3. **Four separate bottom-fade implementations, four different curves.**
   - Shell: `bottomBubbleScrimSpec` + a second inline curve (`MainShell.kt:150-173`, `:393-410`); stops at 0.45 or 0.85 alpha.
   - Chat: `fadeHeight = composerArea * 0.6 + 16`, floor clamp 0.4 (`chat/ChatScreen.kt:816-832`); the same formula is copied in `MainShell.kt:160` with clamp 0.05 (`:163`).
   - Worker thread: `composerArea + 20`, three stops (`boards/KanbanWorkerThreadScreen.kt:232-246`).
   - Home: `SoftEdge`, 10dp long (`Scaffolds.kt:128`, `:161-182`; called `home/HomeScreen.kt:405`).
   - User sees: the fade above the bottom chrome has a different length and strength on tabs, in a chat, in a worker thread and on Home with the composer open.
   - Direction: one bottom-fade component taking (solid height, fade length).
4. **Pushed pages get no bottom fade and stop at the system navigation area.** `HermesScaffold` keeps the default `contentWindowInsets` (`Scaffolds.kt:253`, `:279`) and passes the bottom inset on (`:287-291`); nearly every screen applies it with `Modifier.padding(padding)` (for example `settings/SettingsScreens.kt:125`, `workspace/WorkspaceScreens.kt:67`). `TopLevelScaffold` drops the bottom inset instead (`Scaffolds.kt:415`, `:419`). `MainActivity.kt:36-43` makes the system bar transparent on the stated basis that the app draws its own surface there.
   - User sees: on Settings, Skills, Cron and similar pages, rows are cut in a hard line above the gesture or 3-button area; on tabs they fade under the bar.
   - Direction: same edge treatment on both frames.
5. **Project board is not padded for the nav bar that covers it.** The nav row shows on `ProjectBoardRoute` (`MainShell.kt:197`), but `HermesScaffold` zeroes `LocalBottomBarInset` (`Scaffolds.kt:316`) and the board only applies the system-bar padding (`boards/ProjectBoardScreen.kt:199`); column lists end with 12 or 16dp (`:312`, `:342`). **(by reading, not run)**
   - User sees: the last card(s) of each board column sit behind the nav bar and cannot be scrolled clear of it.
   - Direction: pushed pages that keep the dock must receive the measured inset.
6. **Project page clears the dock with a guess.** Same zeroing as item 5; the list uses a fixed 136dp (`projects/ProjectsScreen.kt:677`) while the real dock (Composer + nav row) is measured at `MainShell.kt:428` and changes when the Composer unfolds or tab labels are turned on (64 → 80dp, `MainShell.kt:549`, `:571`).
   - User sees: the last chat row is hidden behind the composer when it is unfolded or when labels are on.
   - Direction: same as item 5.
7. **Magic bottom paddings: 16, 32, 96, 104, 120, 136, 320.** "Clear the FAB" is 96 on Servers, DefaultModel and Chats (`servers/ServersScreen.kt:48`, `settings/DefaultModelScreen.kt:114`, `chats/ChatsScreen.kt:323`) but 104 on Cron, Spaces, MindMaps and Projects (`cron/CronScreens.kt:109`, `spaces/SpacesScreen.kt:104`, `mindmap/MindMapsScreen.kt:77`, `projects/ProjectsScreen.kt:189`). Four screens with no FAB also use FAB-sized values: More 104 (`more/MoreScreen.kt:61`), Artifacts 104 (`artifacts/ArtifactsScreen.kt:206`), Development 104 (`devloop/DevelopmentScreen.kt:113`), Providers 120 (`settings/ProvidersScreen.kt:162`). On Chats the 96 is added on top of a dock inset that already includes the Composer.
   - User sees: uneven blank space after the last item from screen to screen (large on More, Artifacts, Development, Providers and Chats).
   - Direction: named tokens (list end, list end with FAB), applied by the frame.
8. **Home adds the dock inset twice.** `PaddingValues(…, bottomBar + composerSpace + 16.dp).belowHeader()` (`home/HomeScreen.kt:257`) where `bottomBar` is `LocalBottomBarInset` (`:246`) and `belowHeader()` adds it again (`Scaffolds.kt:192`).
   - User sees: Home scrolls one extra nav-bar height of empty space past its last card.
   - Direction: screens never read the inset themselves.
9. **Five header implementations.**
   - `TopLevelScaffold` (`Scaffolds.kt:398-434`) and `HermesScaffold` (`:244-386`) share `FloatingHeaderRow`.
   - Chat rebuilds the frame by hand: raw `Scaffold`, `statusTop + 68.dp` (`chat/ChatScreen.kt:495`, duplicating `HeaderTopGap + PillHeight + 8`, `Scaffolds.kt:202-203`, `:420`), own `HeaderScrim` call (`:713`).
   - Worker thread: `WorkerThreadTopBar` (`boards/KanbanWorkerThreadScreen.kt:322-350`) uses `surfaceContainerHigh` instead of `floatingChromeColor()`, 44dp circles instead of the 52dp pill, and the transcript stops below it (`:207`).
   - Search: M3 `TopSearchBar` (`chats/SearchScreen.kt:100-115`).
   - Dialogs: M3 `TopAppBar` (`files/ServerFolderPicker.kt:88`, `surfaces/SurfaceWorkspace.kt:64`).
   - User sees: the worker thread, search and the two full-screen dialogs have differently shaped and coloured headers, and content does not fade under them.
   - Direction: one frame with slots for a custom lead pill and a bottom bar.
10. **Seven FAB/launcher variants, four ways to clear the dock.**
    - Shell New Project: circle, 58dp, primary, in the dock column (`MainShell.kt:512-520`).
    - Chats: circle, 58dp, default colour (`chats/ChatsScreen.kt:299-303`).
    - Home: rounded 20dp, default size, primary (`home/HomeScreen.kt:425-430`).
    - Extended FAB on 7 screens (`HermesExtendedFab`, `Scaffolds.kt:638`).
    - Clearing: dock column, `TopLevelScaffold`'s `padding(bottom = inset)` (`Scaffolds.kt:413`), Scaffold slot + system inset, or hand-placed `max(bottomBar, ime) + 8` (`HomeScreen.kt:411`).
    - User sees: New project is a round icon button on a phone but a labelled pill on a tablet; the new-chat button differs in shape and colour between Home and Chats.
    - Direction: one FAB spec and one host.
11. **Screen FABs are hidden by a shell flag instead of being moved.** `LocalHasFloatingBottomBar` gates four screen FABs (`HomeScreen.kt:424`, `ChatsScreen.kt:298`, `ProjectsScreen.kt:160`, `:662`). The shell then re-creates Projects' FAB and calls back through `LocalNewProjectAction` (`ProjectsScreen.kt:150-153`, `MainShell.kt:285`, `:384`, `:513`), and replaces the Chats and Project FABs with a Composer. Home gets no replacement (item 2).
    - User sees: nothing directly; this is the mechanism behind items 2 and 10.
    - Direction: screens declare their action once and the shell places it.
12. **Six IME strategies.**
    - Shell dock `imePadding` + hide the nav row on 4 routes only (`MainShell.kt:210-211`, `:413`).
    - Root `imePadding` (`chat/ChatScreen.kt:496`, `boards/KanbanWorkerThreadScreen.kt:207`).
    - `.padding(padding).imePadding()` (`cron/CronScreens.kt:218`, `servers/ServerEditScreen.kt:102-103`, `threads/ThreadScreen.kt:99`).
    - `keyboardOverlap` helper (`boards/KanbanCardScreen.kt:259-261`, `:482`).
    - `ime.union(navigationBars)` (`mindmap/MindMapScreen.kt:230`).
    - Manual `max(bottomBar, ime)` (`home/HomeScreen.kt:411`).
    - No handling on screens with fields, e.g. Gemini (`gemini/GeminiSettingsScreen.kt:396`, `:479`, `:555`).
    - User sees **(by reading, not run)**: on the three `.padding(padding).imePadding()` screens the system-bar padding and the keyboard inset stack, leaving a strip the height of the navigation area between the field and the keyboard; on Projects, Artifacts, More and the board the nav bar rides up on top of the keyboard; on Gemini settings a focused field can sit under the keyboard.
    - Direction: the frame owns IME; `KanbanCardScreen`'s subtract-what-is-padded rule is the one correct version.
13. **System navigation inset applied twice.** `threads/ThreadScreen.kt:245` and `files/FilesScreen.kt:374` call `navigationBarsPadding()` inside content already padded by the Scaffold's bottom inset (`ThreadScreen.kt:99`, `FilesScreen.kt:246`); `Modifier.padding` does not consume insets and there is no `consumeWindowInsets` anywhere in `ui/`. **(by reading, not run)**
    - User sees: the thread reply bar and the file preview's action row float one navigation-bar height higher than they should, most visible with 3-button navigation.
    - Direction: frame consumes what it pads.
14. **Chat's fade and inset are computed for a screen with no nav bar.** Chat keeps the nav row (`MainShell.kt:197`) and pads its composer by the row height (`chat/ChatScreen.kt:849`), but its fade's solid part is sized from the system inset only (`:816-818`), while the shell skips its own scrim (`MainShell.kt:392`).
    - User sees: in a chat the fade is mostly hidden behind the solid nav bar, so the transcript's soft edge above the composer is shorter than in the worker thread.
    - Direction: covered by item 3.
15. **Rail layout (medium width and up) has no bottom treatment on tabs.** `showBottomDock` is false without a bar (`MainShell.kt:328-331`), so no scrim is drawn (`:386`); tabs still draw edge to edge with inset = system navigation inset (`:335`).
    - User sees: on a tablet or unfolded device with 3-button navigation, tab lists scroll under the transparent system buttons with no fade; pushed pages stop above them (item 4).
    - Direction: the edge fade belongs to the frame, not to the dock.
16. **`HermesScaffold(topLevel = true)` silently drops parameters.** `onBack`, `contentWindowInsets`, `collapsible` are not forwarded (`Scaffolds.kt:259-262`).
    - User sees: nothing today.
    - Direction: two explicit frames, or one with all parameters honoured.
17. **Max content width is uneven.** `ReadableWidth = 760` (`Scaffolds.kt:631`) on some lists (`files/FilesScreen.kt:283`, `extensions/ExtensionsScreen.kt:117`, `boards/KanbanCardScreen.kt:262`), a literal `840.dp` in chat surfaces (`chat/ChatScreen.kt:539`, `chat/Composer.kt:203`, `threads/ThreadScreen.kt:257`, `boards/KanbanWorkerThreadScreen.kt:261`), and none on most settings lists (`settings/SettingsScreens.kt:125-126`).
    - User sees: on a wide window some pages are a centred column and others stretch edge to edge.
    - Direction: width cap applied by the frame.

## 3. Dead and stale code

Confirmed with ripgrep over `app/src/main` and `app/src/test`.

**No production caller (test-only or none):**

| Symbol | Defined | Other references |
|---|---|---|
| `composeFabState`, `ComposeFabState` | `ui/shell/MainShell.kt:178-188` | Only `test/.../ui/shell/BubbleBarDockTest.kt:88-95` |
| `adjacentFabKind(route)` | `MainShell.kt:190-194` | Tests `:76-80`; main callers are only the two dead functions below |
| `adjacentFabKindForRoute` | `MainShell.kt:213-217` | None |
| `shouldShowAdjacentNewChatFab` | `MainShell.kt:219-220` | None |
| `AdjacentFabKind.NewChat` | `MainShell.kt:175` | Only produced by the dead functions above; the live path only yields `NewProject`/`None` (`:205-208`) |
| `LocalTopLevelFabHost` | `ui/components/Scaffolds.kt:104` | Provided at `MainShell.kt:383`; never read |
| `topLevelFab` state | `MainShell.kt:284` | Written at `:383`; never read or rendered |
| `softEdgeAlpha()` | `Scaffolds.kt:125` | None |
| `TopBarHeight` | `Scaffolds.kt:389` | None |
| `enterAlways` parameter | `Scaffolds.kt:255` | Marked unused; no caller passes it |
| `HermesExtendedFab(expanded = …)` | `Scaffolds.kt:638` | No caller passes it; the "collapses while scrolled" comment (`:643`) describes nothing that happens |

**Partly dead:**

- `BubbleBarLayoutSpec` / `bubbleBarLayoutSpec` (`MainShell.kt:124-142`): production reads only `spec.fabSizeDp` (`:517`). `showLabels`, `collapsesOnScroll`, `barHeightDp`, `fabBesideBar`, `fabStackedAboveBar`, `dockGapDp` are read only by `BubbleBarDockTest.kt:22-36`. The values contradict the real bar: `barHeightDp = 58` and `showLabels = false` against a 64/80dp bar with optional labels (`:549`, `:571`, `:588`).
- `shouldShowStackedFab` (`MainShell.kt:205-208`): the `else` branch can never return `NewProject`, because when `top is TopLevel` the current top level equals `top` (`:229-230`) and `ProjectsRoute` was already matched.
- `SoftEdge` (`Scaffolds.kt:161`): one caller left (`home/HomeScreen.kt:405`).

**Unused imports:**

- `MainShell.kt`: `AnimatedVisibility` (7), `animateColorAsState` (8), `animateDpAsState` (9), `spring` (10), `fadeIn` (11), `fadeOut` (12), `scaleIn` (13), `scaleOut` (14), `slideInVertically` (15), `slideOutVertically` (16), `Arrangement` (18), `Row` (21), `RoundedCornerShape` (33), `Close` (36), `KeyboardArrowDown` (38), `KeyboardArrowUp` (39), `Color` (52), `SoftEdge` (72). Each appears once in the file, on its import line.
- `SnackbarHost`: `Scaffolds.kt:36`, `chat/ChatScreen.kt:76`.

**Stale comments and names:**

- "Floating bottom bubble bar" (`MainShell.kt:123`, `:276-279`; `Scaffolds.kt:97`, `:103`; test class name `BubbleBarDockTest`): the bar is a solid anchored `NavigationBar` (`MainShell.kt:566-574`).
- `TopLevelScaffold` doc (`Scaffolds.kt:391-396`): says "full-width bar … solid behind its text with a `SoftEdge` below" and lists four tabs; the code uses floating pills and `HeaderScrim` (`:423-430`) and there are five tabs.
- `LocalBottomBarInset` doc (`Scaffolds.kt:90-95`): "Zero on pushed pages", but Chat (pushed) receives the nav row height (`MainShell.kt:333`) and Project/Board are zeroed while the bar is visible (items 5, 6).
- `LocalHasFloatingBottomBar` (`Scaffolds.kt:97-98`): in use it means "the shell shows a dock, so hide my FAB".
- `BottomBubbleScrimSpec` doc (`MainShell.kt:144`): "matching ChatScreen's composer fade"; the two have diverged (item 3).
- `HomeScreen.kt:402-403`: "either a morphing New Chat FAB (default) or a stacked floating composer bar"; on phones the default shows neither (item 2).
- `BubbleBarDockTest.kt:145`: "Home has its own composer (d41fb11)"; true only when unfolded.
- `SoftEdgeLength` doc (`Scaffolds.kt:127`): "below a bar or above the navigation bar"; neither use exists now.

## 4. Existing tests that touch this chrome

All under `app/src/test/java/com/ryderdavid/hermes/ui/`. There is no instrumented test directory.

| Test file | What it covers | Kind |
|---|---|---|
| `shell/BubbleBarDockTest.kt` (158 lines) | `bubbleBarLayoutSpec` values (`:21-37`, stale, see section 3); `headerScrimAlphaStops` (`:39-56`); `bottomBubbleScrimSpec` numbers (`:58-73`); `adjacentFabKind` (`:75-81`, dead code); `chatListBottomPaddingDp` (`:83-86`); `composeFabState` (`:88-96`, dead code); `shouldShowBottomNav` (`:122-129`); `shouldHideBottomNavForIme` (`:131-139`); `shouldShowShellComposer` (`:141-152`); `shouldShowStackedFab` (`:153-156`) | Pure functions |
| `shell/NavBarLabelsTest.kt` | `HermesNavBar` is 64dp without labels and 80dp with (`:45-65`) | Robolectric Compose |
| `components/RefreshIndicatorPlacementTest.kt` | Pull-to-refresh spinner rests below `headerFadeBottom` in both `HermesScaffold(topLevel = true)` and pushed (`:57-80`) | Robolectric Compose |
| `components/HeaderToastTest.kt` | Header-pill toast inside `HermesScaffold` (`:54-58` and following) | Robolectric Compose |
| `components/HermesSnackbarTest.kt` | Toast tone and duration classification | Pure functions |
| `boards/KanbanCardKeyboardTest.kt` | `keyboardOverlap` and `CardList` ending above the keyboard (`:35-64`) | Mixed |
| `chat/ChatTopBarInteractionTest.kt`, `chat/TitlePillCentringTest.kt`, `chat/ChatMenuMorphTest.kt`, `chat/ChatHeaderMetaTest.kt` | Chat's own top bar: pill taps, centring, menu morph, meta line | Mixed |
| `chat/ComposerFoldTest.kt`, `ComposerFoldMotionTest.kt`, `FoldedComposerTouchTest.kt`, `ComposerInteractionTest.kt` | Composer fold behaviour (the component the dock and Home reuse) | Mixed |
| `components/EmptyStateSizingTest.kt` | Empty-state sizing as the keyboard shrinks the height | Pure functions |

**Not covered by any test:**

- The composed `MainShell` dock (scrim drawn or skipped per route, `dockPx`/`navRowPx` → `LocalBottomBarInset`).
- `HomeScreen` chrome (fade, FAB gate, composer box).
- `belowHeader()` bottom padding and `HermesScaffold` zeroing the inset.
- Any FAB position relative to the dock.
- Any bottom fade as rendered (only the spec numbers are asserted).
- `ChatScreen` and `KanbanWorkerThreadScreen` bottom areas.
- Rail-layout insets.
