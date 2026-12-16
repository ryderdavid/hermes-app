## 1. Clear the ground

- [x] 1.1 Remove the dead dock code and unused imports listed in `audit/01-frames-chrome.md` section 3; fix the stale comments; rename `BubbleBarDockTest` and drop its assertions on removed code
- [x] 1.2 `:app:testDebugUnitTest :app:assembleDebug` pass; commit

## 2. One bottom fade

- [x] 2.1 Failing Compose tests: the shared fade is present (test tag) and spans the dock on Home, Chats, Projects, More; present on a pushed page; present once in Chat
- [x] 2.2 Add the shared bottom fade component in `ui/components` with the single curve; unit-test its stops
- [x] 2.3 Shell draws it for every dock route and for tabs on rail layouts; remove `screenOwnsComposer`'s fade opt-out for Home
- [x] 2.4 Chat and the worker thread draw their fade through it; delete `SoftEdge`, `bottomBubbleScrimSpec` and the inline gradients

## 3. Shell-owned launcher on Home

- [x] 3.1 Failing interaction tests on the shell chat box in Home configuration: tap unfolds; Send starts a chat with the text and visual mode; starters button opens the sheet; a Chats draft does not appear on Home or a project page
- [x] 3.2 Per-route configuration and per-route state key for the shell chat box; `shouldShowShellComposer` true for Home; Home's draft stays under its persisted key
- [x] 3.3 Delete Home's own chat box, button, fade and `composerSpace` padding; delete `HomeComposerStyle`, its preference accessors and the Appearance row
- [x] 3.4 Remove `LocalHasFloatingBottomBar` gates on phone layouts and `LocalNewProjectAction`'s round trip where the shell can call the action directly; rail layouts keep the screens' own buttons

## 4. Padding and insets from the frame

- [x] 4.1 Failing Compose bounds tests: last item above the dock on a tab, on the project page with the chat box unfolded, and on the project board; last item clear of an action button; equal end gap on two plain lists
- [x] 4.2 Frames stop zeroing `LocalBottomBarInset`; both frames drop the system bottom inset and return one finished `PaddingValues` (dock or system inset + action button clearance + end gap token)
- [x] 4.3 Replace every guessed bottom padding passed to `belowHeader()`; add a check that `rg "PaddingValues\([^)]*(96|104|120|136)\.dp" app/src/main` is empty
- [x] 4.4 Pushed pages draw edge to edge with the fade over the system navigation area
- [x] 4.5 Reproduce on the test phone, then fix, the double-inset cases (Cron edit, Server edit, Thread reply bar, file preview action row) and the unhandled keyboard on Gemini settings; frames apply the keyboard inset once

## 5. Headers

- [x] 5.1 Chat uses the shared header metric instead of `statusTop + 68.dp`
- [x] 5.2 Worker thread header uses the floating chrome tokens and 52dp pills; transcript scrolls under it with `HeaderScrim`

## 6. Verify

- [x] 6.1 `:app:testDebugUnitTest :app:assembleDebug :app:lintDebug` pass
- [x] 6.2 Debug build on test phone RFCX40K712T: screenshots of the bottom edge on Home, Chats, Projects, Artifacts, More, a project page, the project board, Settings, a chat and a worker thread, in Day and Dark, each scrolled mid-list and to the end; keyboard open on Home, Cron edit and Thread
- [x] 6.3 Evidence board published; states not seen on a device (rail and unfolded layouts) named in the report
