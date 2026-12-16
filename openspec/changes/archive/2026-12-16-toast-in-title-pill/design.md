## Context

All snackbars already go through one host, `HermesSnackbarHost`, mounted as the `Scaffold` `snackbarHost` in four places: `HermesScaffold` (pushed and top-level frames, `Scaffolds.kt`), `ChatScreen` and `KanbanWorkerThreadScreen`. Each has its own `SnackbarHostState`, and every screen calls `showSnackbar` on it. The headers are `FloatingHeaderRow` (HermesScaffold), `SymmetricalChatTopBar` (chat) and `WorkerThreadTopBar` (live worker).

## Decisions

- **Keep `SnackbarHostState` as the channel.** The 37 call sites stay as they are; only the host moves. The header renders `hostState.currentSnackbarData`, so the queue (one at a time) and `SnackbarResult` (action vs dismiss) keep working.
- **Own the timeout.** Without M3's `SnackbarHost` nothing dismisses the data, so the header toast does: Short 4000ms, Long 10000ms, Indefinite never, passed through `AccessibilityManager.calculateRecommendedTimeoutMillis` like M3 (`toastDurationMillis`). The pie's progress is that same clock.
- **An overlay over the header row, not a re-layout.** `HeaderToastOverlay` is drawn over the header row at the title pill's slot (row bounds inset by the side elements) and lerps to the full row when the notice has an action (`widen`). The title content slides up and fades (`Modifier.headerToastTitle`); side buttons scale to 0.7 and fade (`Modifier.headerToastSide`). One shared `HeaderToast` state drives every header, so the three headers only add modifiers and an overlay.
- **Slots per header.** Chat and worker thread: the space between the 44dp side buttons (44dp + 8dp from each edge of the row). `FloatingHeaderRow`: from after the in-pill navigation button (or the row start when there is none) to the start of the trailing pill, both measured; the full width covers both.
- **Dismiss.** X calls `SnackbarData.dismiss()`; a vertical drag up of 24dp or more dismisses; the action pill calls `performAction()`.
- **Channel for non-scaffold callers.** `LocalHeaderToastHost` (a `SnackbarHostState?`) is provided by each host so `ServerMenuButton` and `ReadAloudButton` can post without a `Toast`. With no host (outside any frame) they show nothing rather than fall back to a system Toast.
- **Copy confirms in the header.** Code-block Copy and reply Copy post "Copied to clipboard" (`postHeaderNotice`, which skips a duplicate of the notice already showing) alongside their inline "Copied" label, so the acceptance case (copy a code block, see the blue pill toast) exists.
- **Warning tone.** `snackbarTone` gains `Warning` for "slow", "retrying", "warning", "may ", "offline", "reconnecting", "not reachable", "unavailable"; error keywords win, then warning, then success, else info.

## Material Expressive conformance

- Surface: floating chrome tokens (`floatingChromeColor`, `floatingChromeBorder`, `floatingChromeShadow`), `CircleShape` (stadium) like the title pill.
- Type: message `bodyMedium`, action `labelLarge`.
- Motion: `MaterialTheme.motionScheme.defaultSpatialSpec()` for the swap and widen; `snap()` under reduced motion.
- Touch: X is a 48dp `IconButton` with content description "Dismiss"; the action pill is 32dp tall inside the header row.
- Deviation: tone colours are fixed hues (Google blue #1a73e8 / #8ab4f8, orange #e8710a / #fcad70, red #d93025 / #f28b82) rather than scheme roles, because the owner asked for "Android blue / orange / red" regardless of the seed. They live in `ui/theme` (`ToastPalette`).
- Deviation: the countdown pie keeps sweeping under reduced motion; it is a progress indicator conveying time, not decorative motion. Only the swap and widen snap.

## Calls made

- Where Back sits during a plain notice on `HermesScaffold` screens: the overlay starts after the in-pill Back button - matches the mock's settings frame where Back stays visible.
- Fallback when no header host is provided: nothing shown - acceptance requires no system Toast anywhere.
- Debug branch-map preview's Toasts: logged instead - preview-only activity with no header.
- Pie under reduced motion: keeps sweeping - it is a timer, not decoration.
