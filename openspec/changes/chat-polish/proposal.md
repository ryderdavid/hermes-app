# Chat polish: rigid scroll, Flutter Google Sans spacing, rounded code blocks, auto-folding composer, draft retention, and workspace insets (hc-2va, hc-5o7, hc-1ga, hc-3db, hc-0lq)

## Why

1. **Jelly / flopping scroll (`hc-2va`)**: `ChatScreen`'s `LazyColumn(reverseLayout = true)` applies `.animateItem()` to every transcript row. Under `MotionScheme.expressive()`, placement animations use a bouncy spring, making messages visibly slide and flop into place when scrolling up.
2. **Lost drafts (`hc-5o7`)**: `ChatScreen` stores draft text in composable-local `rememberSaveable` (and keys `ChatViewModel` on `route.hashCode()` for unbound drafts), so rotating the device, folding/unfolding, or leaving and returning to a chat can wipe the draft.
3. **Fullscreen preview overlap (`hc-1ga`)**: `SurfaceWorkspaceDialog` uses `decorFitsSystemWindows = false` without applying `.navigationBarsPadding()` to its content area, so fullscreen HTML previews draw behind the Android 3-button/gesture navigation bar.
4. **Chat typography, code blocks, and auto-folding composer (`hc-3db`)**: Bring over the Flutter app's tightened Google Sans Flex spacing (`16/22/+0.25`, `14/18/+0.125`, `12/15/+0.20`), replace the harsh rectangular code block with a quiet `18.dp`-rounded syntax-highlighted card with language tag + Copy button + `6.dp` inline code pills, and fold the composer into a compact `52.dp` single-row pill (with draft preview + ellipsis) on scroll-up or tap-away (approved in `assets/hermes-chat-polish-v1.html`).
5. **Hide-on-scroll headers, floating composer, scroll-under fades (`hc-0lq`)**: Ryder wants the Google Photos `enterAlways` header on every page, including inside a chat, and the composer to read as a floating bubble with content fading as it scrolls under the header and below the composer.

## What changes

- **`ChatScreen.kt`**: Remove `.animateItem()` from transcript rows; bind composer text to `ChatController`'s draft state; fold composer on upward scroll or transcript tap and unfold on pill tap.
- **`ChatController.kt` & `ChatViewModel.kt`**: Hold `draft: StateFlow<DraftState>` (text + selection range) in `ChatController` so drafts survive rotation, posture changes, and leaving/returning to the chat; clear on send.
- **`Type.kt`**: Apply Flutter Google Sans Flex line-height and letter-spacing values to `bodyLarge`, `bodyMedium`, `bodySmall`, and their `Emphasized` variants.
- **`MessageViews.kt`**: Render fenced code blocks in a quiet `18.dp`-rounded `surfaceContainerLow` card with hairline border, language label, Copy action, and `12.5.sp / 18.sp` syntax-highlighted monospace; style inline code with soft `6.dp` tonal pills.
- **`Composer.kt`**: Add `folded` single-row pill mode (`52.dp` `CircleShape`) showing `+`, single-line ellipsized draft preview (or placeholder), and Send/Stop, unfolding cleanly on tap.
- **`SurfaceWorkspace.kt`**: Apply `.navigationBarsPadding().imePadding()` to the content region of `SurfaceWorkspaceDialog`.

## Impact

- `ui/chat/ChatScreen.kt`, `ui/chat/ChatViewModel.kt`, `ui/chat/Composer.kt`, `ui/chat/MessageViews.kt`
- `data/chat/ChatController.kt`
- `ui/theme/Type.kt`
- `ui/surfaces/SurfaceWorkspace.kt`
- No wire protocol or gateway API changes.
