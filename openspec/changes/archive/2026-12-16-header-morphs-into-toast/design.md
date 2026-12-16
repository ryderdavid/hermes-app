## Context

`HeaderToast` (`ui/components/HermesSnackbar.kt`) has two animated values: `on` (title out / notice in) and `widen` (bar spans the full row, side buttons scale to 0.7 and fade). Today both animate together on show and hide, and `widen` goes to 1 only when the notice has an action (`toastWidens`). The overlay surface's alpha follows `on`, so a plain notice fades in at the title slot: the "pop in the middle" the owner dislikes. Three headers use it: `FloatingHeaderRow` (HermesScaffold), `SymmetricalChatTopBar` (chat), `WorkerThreadTopBar` (live worker).

## Decisions

- **Always widen.** `toastWidens` is removed; every notice drives `widen` to 1.
- **Two-phase choreography, sequential.** Show: `widen` 0→1 with the spatial spring (the shape), then `on` 0→1 with the effects spring (the content). Hide: `on` 1→0 (content fades), then `widen` 1→0 (shape retracts, sides and title return), then `shown = null`. The countdown starts at once, in parallel with the morph, so durations stay what callers asked for.
- **The shape is `widen`, the content is `on`.** The overlay surface's alpha ramps in over the first quarter of `widen` (`toastShapeAlpha`), so the bar appears as the title pill and then stretches; the row content (badge, message, action, X) uses `on`. The title (`headerToastTitle`) now follows `widen`, so it leaves as the bar forms and returns as it retracts.
- **Sides pull inward.** `headerToastSide(toast, edge)` takes which edge the button is on and scales about its inner edge (`transformOrigin` 1 or 0 horizontally) plus a small inward shift, so Back and the right-side buttons look absorbed into the bar rather than shrinking in place.
- **Interrupting.** A new notice arriving mid-exit cancels the exit and animates from wherever the values are, as before.

## Material Expressive conformance

- Motion: `motionScheme.defaultSpatialSpec()` for the shape, `motionScheme.defaultEffectsSpec()` for the content fade; `snap()` under reduced motion.
- Surface, type, touch targets: unchanged from `toast-in-title-pill`.

## Calls made on autopilot

- Notices with no action: full header width too - the owner asked for the whole header to morph whenever a snackbar shows.
- Order of the morph: shape first, content after (and reverse on exit) - matches "when it's faded out, the original header morphs back".
- Durations: the existing M3 expressive spatial/effects springs, no new tokens - keeps motion consistent with the rest of the header.
- Countdown: starts when the notice is posted, not after the morph - keeps Short at 4s as callers expect.
- Side buttons: scale toward the bar's inner edge with a 12dp inward shift - reads as being pulled into the bar.
- Spec form: an ADDED requirement in `header-toasts` that states it replaces "Auto width" - `toast-in-title-pill` is not archived yet, so there is no base spec to MODIFY.
