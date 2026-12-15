## Why

A plain notification (no action) pops in the middle of the header, in the title pill's slot, while Back and the right-side buttons stay put. The owner (hermes-app-7dk): "If we are on a page that needs to show a message snack bar, it should form from the whole header morphing into that snack bar, not just popping on the middle of the header there. That means the left and right side morphs into a message snack bar, and then when it's faded out, the original header morphs back from that snack bar."

## What Changes

- Every notification, with or without an action, forms from the whole header: the bar starts as the title pill, its edges spring out to both edges of the header row while the left and right buttons shrink inward and fade into it, and the message, badge and X fade in once the shape has formed.
- When it ends (time up, X, swipe up or action), the reverse runs: the message fades out first, then the bar retracts to the title pill while the side buttons grow back out and the title returns.
- This replaces the "Auto width" rule of `toast-in-title-pill` (plain notices in the title slot, only action notices full width): all notices are full width.
- Reduced motion still snaps.

Components and tokens: unchanged (`HeaderToastOverlay` floating chrome surface, `MotionScheme` spatial spring for the shape, effects spring for the content fade).

## Capabilities

### New Capabilities

### Modified Capabilities
- `header-toasts`: the header morphs into every notification and back (supersedes "Auto width").

## Impact

`ui/components/HermesSnackbar.kt` (choreography, side-button pull), `ui/components/Scaffolds.kt`, `ui/chat/ChatHeader.kt`, `ui/boards/KanbanWorkerThreadScreen.kt` (side-button edge), Robolectric and unit tests. No gateway or wire change.
