## Context

Top-level tabs (`TopLevelScaffold`) and pushed screens (`HermesScaffold`) draw content full-screen and float the header over it; lists add `LocalHeaderInset` to their top padding. `HeaderScrim` fades from the status bar down to `statusTop + 8dp + 0.85 * 52dp`. `PullToRefreshBox` indicators were aligned to `TopCenter` of the full-screen box, so they ignored the header.

## Decisions

- One composable, `HeaderRefreshIndicator(state, isRefreshing)`, in `ui/components`, used as the `indicator` of the affected `PullToRefreshBox`es. It wraps `PullToRefreshDefaults.LoadingIndicator` in a full-width box padded down by `LocalHeaderInset`, so the M3 indicator's own clip makes it emerge from under the header's bottom line instead of the screen edge.
- `headerFadeBottom(statusTop)` is the single source for the fade's height; `HeaderScrim` uses it and the test asserts against it.
- Outside a floating header `LocalHeaderInset` is 0, so the indicator behaves exactly as before.

## Calls made on autopilot

- Offset source: `LocalHeaderInset` - lists already use it for their top padding, so the spinner lines up with the first row and follows the collapsible headline on pushed screens.
- Scope: all `LoadContent` users plus the project page and Artifacts - every one sits under a floating header with no top padding from the scaffold.
- Project page (`ProjectsScreen` project detail) included - its box gets no top padding from `HermesScaffold`, same bug.
- Full project board (`ProjectBoardScreen`) left as is - its parent already starts below the header; an offset would double it.
- Reveal edge: the indicator slot starts at the header inset so it slides out from under the header, rather than translating a top-pinned spinner - keeps M3's clip-and-slide motion, smallest change.
- Test: Robolectric Compose test on top-level and pushed `HermesScaffold` with a refreshing `LoadContent` - matches the existing `ScaffoldSnackbarInsetTest` style.
