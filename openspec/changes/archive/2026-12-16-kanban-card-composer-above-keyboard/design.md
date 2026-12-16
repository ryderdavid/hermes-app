## Context

`KanbanCardScreen` puts the whole card (now panel, bead, description, log, runs, comments, composer) in one `LazyColumn` inside `HermesScaffold`. The activity is edge-to-edge with `adjustResize`, so the window does not shrink for the keyboard: each screen pads for `WindowInsets.ime` itself (the chat, thread and live worker screens use `imePadding()`). The card screen did not.

## Decisions

- **Keyboard padding on the list, not the composer.** The list's viewport ends at the keyboard's top, so everything above scrolls normally and the composer stays the list's last item. Alternative: pin the composer to the bottom as a bar (changes the screen's layout; not asked for).
- **Subtract what is already padded.** The scaffold padding already reserves the navigation bar and the keyboard inset includes it: `keyboardOverlap(ime, alreadyPadded) = (ime - alreadyPadded).coerceAtLeast(0)`, so no double gap with the keyboard open and none when it is closed.
- **Keep the focused composer in view.** When the keyboard height changes while the composer's field has focus, the composer asks to be brought into view (`BringIntoViewRequester`), so it ends above the keyboard regardless of how the list tracks its focused child.
