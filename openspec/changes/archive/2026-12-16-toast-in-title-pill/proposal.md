## Why

Snackbars float at the bottom of the screen, over the last message and next to the composer, and two places still use system `Toast`s. The owner (hermes-app-128): "All toast notifications should take over the title pill at the top... have a dismiss X button on the right. When I say toasts, I do also mean snack bars. Color code it Android blue for good or okay information, orange for warnings, red for errors. And make the countdown be a pie shape behind the thematic icon that animates away." Round 3 of the mock was approved with the Auto width.

## What Changes

- Every transient notification (all `SnackbarHostState.showSnackbar` calls and the two `android.widget.Toast` calls) shows inside the floating header's title pill instead of at the bottom of the screen. The title slides up out of the pill and the notification drops in; when it ends the title drops back. Composer and keyboard are untouched.
- The notification row: a 32dp tone badge, the message (max 2 lines), an optional action pill (`SnackbarVisuals.actionLabel`), and a dismiss X `IconButton` on the right. X or a swipe up dismisses early.
- Tones: blue for success and info, orange for warnings (new `SnackbarTone.Warning`), red for errors, on the badge icon, a 12% badge fill, a ~7% pill tint and the action pill.
- Countdown: a pie behind the badge icon in the tone colour (~38% alpha) sweeps away over the snackbar's duration (Short 4s, Long 10s, accessibility-adjusted; Indefinite has no pie and stays until X or the action). No hairline.
- Width (Auto): plain notices take the title pill's slot between the side buttons; notices with an action spring out to the full header width while the side buttons scale and fade away, then return.
- One at a time (the existing `SnackbarHostState` queue). Reduced motion snaps the swap.
- The bottom `HermesSnackbarHost` is removed; `ServerMenuButton` and `ReadAloudButton` post to the header channel (`LocalHeaderToastHost`).

Components and tokens: M3 `Surface` floating chrome (`floatingChromeColor`, `floatingChromeBorder`, 2dp shadow), `IconButton` (X), `CircleShape`, `typography.bodyMedium` / `labelLarge`, `MotionScheme.expressive()` spatial spring for the swap and widen; tone colours come from a new `ToastPalette` in `ui/theme`.

## Capabilities

### New Capabilities
- `header-toasts`: transient notifications in the floating header's title pill.

### Modified Capabilities

## Impact

`ui/components/HermesSnackbar.kt` (bottom host replaced by the header toast), `ui/components/Scaffolds.kt`, `ui/chat/ChatHeader.kt`, `ui/chat/ChatScreen.kt`, `ui/boards/KanbanWorkerThreadScreen.kt`, `ui/shell/ServerMenu.kt`, `ui/voice/VoiceControls.kt`, `ui/theme/Theme.kt`, the debug branch-map preview; unit and Robolectric Compose tests. No gateway or wire change.
