## Why

A full read of the UI code (audit in `audit/01-frames-chrome.md`, `main` at d799ceb) found that the screen frame and bottom chrome are built per screen instead of once. The visible symptom the owner reported: Home's list is cut in a straight line at the tab bar while other tabs fade under it. The shell skips its fade on Home because it assumes Home draws one, and Home only does when its chat box is open; by default Home also has no way to start a chat on a phone.

The same pattern repeats: four bottom fades with four curves, list end padding guessed per screen (32 to 136dp), pushed pages that stop in a hard line above the gesture area, a project board whose last cards sit behind the tab bar, six keyboard strategies, and a block of unused code from earlier bottom-bar designs.

This is layer 1 of five in the UI unification the owner approved on the review board (https://mac-studio.tail1ed0e3.ts.net:8790/r/unify-the-ui-one-bottom-edge-07e346e3fa5a1628): frame and dock, then chat boxes, then sheets/dialogs/menus, then rows/cards/pills/states, then tokens. Each layer is its own change and release.

## What Changes

- One shared bottom fade component with one curve. Every screen has exactly one bottom fade, drawn through it.
- The shell owns the bottom dock (fade, chat box or action button, tab bar) for every route that shows it, with no per-route opt-out. Home shows the same folded chat box as Chats (owner's pick, Option A).
- **BREAKING (setting removed):** the "Home composer" choice in Settings > Appearance (Floating button / Stacked bar) is removed; a stored value is ignored.
- Pushed pages run to the bottom of the screen and fade behind the system navigation area, like tabs.
- Pushed pages that keep the tab bar (project page, project board) receive the measured dock inset instead of zero.
- List end padding comes from the frame (measured dock, action button clearance, one end gap token). Screens stop passing guessed bottom paddings.
- The frame owns keyboard and system navigation insets; the double-inset cases are removed.
- Chat and the worker thread use the shared fade and the shared header metrics; the worker thread header uses the floating chrome tokens.
- Unused dock code, stale comments and the test assertions on them are removed.

## Capabilities

### New Capabilities
- `screen-frame-and-dock`: how every screen meets the top and bottom of the window: the bottom fade, the dock and its launcher, content padding, and keyboard/system insets.

### Modified Capabilities

None. `composer-fold-motion` and `composer-touch-feedback` describe the chat box itself, which this change hosts in one more place without changing its behaviour.

## Impact

- `ui/components/Scaffolds.kt`, `ui/shell/MainShell.kt`, `ui/home/HomeScreen.kt`, `ui/chat/ChatScreen.kt`, `ui/boards/KanbanWorkerThreadScreen.kt`, `ui/boards/ProjectBoardScreen.kt`, `ui/projects/ProjectsScreen.kt`, `ui/settings/SettingsScreens.kt`, `data/prefs/Appearance.kt`, `data/prefs/AppPreferences.kt`, and the bottom `contentPadding` of about 40 list screens.
- Tests: `ui/shell/BubbleBarDockTest.kt` is rewritten (it asserts on dead code); new composed tests for the dock and frame.
- Open changes that describe earlier bottom-bar designs (`bubble-everywhere-chrome`, `day-mode-floating-chrome`, `slide-up-compose-bubble-fab`, `bubble-bar-icon-only-adjacent-fab`, `composer-anchored-nav-artifacts`, `section-nav-pill-on-project-chat`) are not touched here; whether to archive them is the owner's call.
- 13 `dev/*` worktrees are in flight; several touch `MainShell.kt` and `HomeScreen.kt`. Rebase on `main` before merge.
