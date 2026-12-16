## Context

Today (verified by reading, see `audit/01-frames-chrome.md` for file:line evidence):

- `MainShell` draws the dock (optional chat box or New project button, then the tab bar) over the nav display and a fade behind it, except when `screenOwnsComposer` (Home, Chat).
- `HomeScreen` hosts its own chat box and fade, shown only when unfolded or with the "Stacked bar" setting; its button is hidden whenever the shell shows a dock.
- `HermesScaffold` (pushed) keeps the system bottom inset as padding and sets `LocalBottomBarInset` to 0; `TopLevelScaffold` (tabs) drops the bottom inset and lets lists add `LocalBottomBarInset` through `belowHeader()`.
- Bottom fades: shell (`bottomBubbleScrimSpec` plus an inline curve), Chat, worker thread, Home (`SoftEdge`).

The owner approved Option A and five-layer delivery on the board: https://mac-studio.tail1ed0e3.ts.net:8790/r/unify-the-ui-one-bottom-edge-07e346e3fa5a1628

## Goals / Non-Goals

**Goals:**
- One bottom fade, one dock owner, one source for content padding and insets.
- Home matches Chats: fade plus folded chat box.
- No screen reads or guesses dock, action button or system inset sizes itself.
- Remove the dead dock code.

**Non-Goals:**
- Unifying the chat box hosts' state (fold rules, model picker loading, drafts, attachments): layer 2. This change only moves Home's launcher into the shell host and keys the shell host's state per route so a Chats draft cannot appear on Home or a project page.
- Sheets, dialogs, menus and the full-screen dialogs' top bars: layer 3.
- Rows, cards, pills, loading/empty states, readable width caps: layer 4.
- Shape, motion, ripple, icon tokens: layer 5.
- The launcher on rail layouts (medium width and up): screens keep their own buttons there. Rail layouts do get the bottom fade.
- The Search screen's M3 search bar stays (my call: it is a distinct, standard pattern).

**Anti-goals:**
- A page that looks different after this change other than at its bottom edge, its end-of-list gap, or Home's launcher.
- Any new guessed dp value standing in for a measured size.

## Approaches

1. **Patch Home only**: draw the shell fade on Home and un-hide its button. Smallest, but leaves four fades, the guessed paddings and the opt-out that caused the bug. Rejected: the owner asked for the cause to be removed, not the symptom.
2. **Screens register dock content with the shell** (a host local each screen calls with its launcher). Flexible, but it is the pattern that already failed here (`LocalTopLevelFabHost` is written and never drawn; `LocalNewProjectAction` round-trips a lambda), and content registered from a child flickers on route change.
3. **Shell owns the dock keyed by route; frames own padding and insets; one fade component** (chosen). The shell decides per route what the dock holds from pure functions that are already unit-tested (`shouldShowShellComposer`, `shouldShowStackedFab`), screens only supply an action where needed, and both frames hand lists a finished `PaddingValues`.

The owner picked Option A (chat box on Home) over Option B (round button) and layered delivery over one release.

## Decisions

- **Bottom fade**: one composable in `ui/components` taking the solid height and what sits above it (nothing, or a floating element of a given height). One curve for both themes, following the existing rule: solid behind the tab bar or system area, solid through the gap and the lower half of a chat box, dissolving behind its upper half; with nothing floating, a 28dp fade above the solid part. `SoftEdge`, `bottomBubbleScrimSpec`, the inline shell curve and the Chat and worker-thread gradients are replaced by it.
- **Who draws it**: the shell for every route where it shows a dock or where the route is a tab (including rail layouts, solid = system inset). The pushed frame for pushed pages without a dock (solid = system inset). Chat and the worker thread draw it themselves, through the same component, because their chat box is theirs. Exactly one per screen.
- **Home launcher**: `shouldShowShellComposer` is true for Home. The shell's quick chat box takes a per-route configuration (placeholder, starters action, visual-mode toggle, project id, Autopilot target) and keeps draft, attachments and picked model per route key (`home`, `chats`, `project:<id>`). Home's draft stays persisted under its existing key. Home's own chat box, button, fade and `composerSpace` padding are deleted. `HomeComposerStyle` and its Appearance row are deleted; the stored key is left unread.
- **Insets**: `LocalBottomBarInset` always means "height of whatever the shell draws over the bottom of this screen" and is never zeroed by a frame. Both frames drop the system bottom inset from `contentWindowInsets` and give content one `PaddingValues` whose bottom is: dock inset (or system inset when no dock) + action button clearance when the frame has one + one end gap token. `belowHeader()` on `PaddingValues` keeps its name and gains this; callers pass only start/top/end and item-specific extras.
- **End gap token**: 24dp (my call; today's values are 16 and 32 on plain lists). Action button clearance is derived from the button's size plus 16dp, not typed per screen.
- **Keyboard**: frames apply the keyboard inset once, minus what is already padded (the rule `KanbanCardScreen.keyboardOverlap` already implements). Screens drop their own `imePadding()` and `navigationBarsPadding()` where the frame now covers it. Each double-inset case in the audit (items 12, 13) is reproduced on the test phone before it is changed, because it was found by reading only.
- **Headers**: Chat uses the shared header metric instead of `statusTop + 68.dp`. The worker thread header uses `floatingChromeColor/Shadow/Border` and the 52dp pill height; its transcript scrolls under it with `HeaderScrim`.
- **Dead code**: remove everything listed in the audit's section 3 and rename `BubbleBarDockTest` to describe what it tests.

## Risks / Trade-offs

- [Home loses about 60dp of list height to the chat box] → accepted by the owner on the board.
- [~40 screens change their end-of-list gap] → the change is one token; a grep check keeps guessed values out; screenshots of each tab and a sample of pushed pages go on the evidence board.
- [Conflicts with 13 in-flight branches touching `MainShell.kt`/`HomeScreen.kt`] → land dead-code removal and the fade as early, separate commits; rebase before merge.
- [Rail and unfolded layouts cannot be seen on the test phone] → covered by Compose tests with wide qualifiers; the report says they were not seen on a device.
- [Home's starters and visual-mode toggle move hosts] → interaction tests for both on the shell-hosted chat box before Home's copy is deleted.

## Migration Plan

One release. No data migration: the removed preference key is simply not read. Rollback is reverting the merge.

## Open Questions

None blocking. Whether to archive the six older bottom-bar changes is left to the owner.

## Implementation notes (t_0ccbca75)

- 3.4: `LocalHasFloatingBottomBar` stays as the one switch between the shell's dock (phones) and a screen's own launcher (rail layouts), which the constraints keep. `LocalNewProjectAction` stays: the New project dialog's state lives in `ProjectsScreen`, so the shell cannot open it without the callback. No screen re-creates dock content on phones any more.
- Home on a rail layout: its own button opens a new chat, and a Knowledge work card opens a new chat pre-filled with its text (the shell's chat box, which those used before, is not on a rail).
- The shell's chat box on Home gains the attach button Chats has (Home's own box passed no-op attach handlers).
- 4.5, checked on RFCX40K712T (3-button navigation) against main @ 070e259 first: Cron edit, Server edit and the file preview's action row each showed one extra navigation-bar height (~48dp); all three are fixed by the frames no longer padding the system bottom inset. Thread's reply bar was not reproduced (no thread on the test server); it gets the same fix through the same mechanism. Gemini settings' keyboard case was not reproduced (the Gemini row only shows on a server with Gemini routes), so it is left unchanged.
- Keyboard: screens with fields keep their one `imePadding()`; with the frame no longer padding the system inset there is no second application. `Modifier.aboveBottomChrome()` (forms) drops the part of the bottom chrome the open keyboard covers, the `keyboardOverlap` rule. A frame-wide `imePadding()` was not added: MindMap and the Kanban card read the raw keyboard inset and would double it.
- `HermesScaffold(ownsBottomEdge = true)` is for screens whose own bar sits at the bottom edge (Thread's reply bar, the file preview's action row, MindMap's toolbar): no frame fade over the bar and no bottom chrome reported to the content. Thread's list fades into its reply bar through `BottomFade(solid = 0.dp)`.
- The worker thread's fade is solid behind the whole steer column (the steer hint sits above the chat box) and rises 28dp above it, as before; the chat-box curve would have let the transcript show through the hint.
- Search (raw M3 `Scaffold`, its search bar kept) runs its results to the bottom and draws the shared fade over the system navigation area.
- Evidence board: https://mac-studio.tail1ed0e3.ts.net:8790/r/layer-1-evidence-one-bottom-795629a1daa812e7
