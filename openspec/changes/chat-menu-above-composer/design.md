## Context
`ChatSplitMenuPopup` limited the menu to `frame.bottom - anchorBottom - 48dp`, with `frame` from `getWindowVisibleDisplayFrame` (screen coordinates) and the anchor from `boundsInWindow`. Compose's `PopupLayout` (ui 1.13.1) passes the positioner `windowSize = frame.width x frame.height` and the anchor from `positionInWindow`, then places the menu below the anchor only if `anchorBottom + menuHeight <= frame.height - 48dp`. With an edge-to-edge window `frame.top` is the status bar, so our cap was too generous by that much, and in that band Material falls back to `y = 48dp`, covering the pill. The cap also never considered the composer, which floats over the chat list and sits well above the window's 48dp bottom margin.

## Decisions
- Room = `min(frame.height - 48dp, composerTop - 8dp) - anchorBottom`, never under 160px (unchanged floor). `composerTop` is the composer pill's top in window coordinates, reported by `ChatScreen` from `onGloballyPositioned` on the composer box's content (inside its padding).
- No floor (0) keeps the old behaviour minus the coordinate error, for callers without a composer.
- Scroll inside the menu (already the pattern) rather than shrinking rows or dropping the details group; the details are what the owner opens the menu to read.

## Material Expressive conformance
- Components: `DropdownMenuPopup`, `DropdownMenuGroup` with `MenuDefaults.groupShape(i, 2)`, `DropdownMenuItem` with `MenuDefaults.itemShape` — unchanged.
- Spacing: Material's `MenuVerticalMargin` (48dp) at the window edge; 8dp to the composer, the gap used between floating chrome elements in this app.
- Deviation: the menu may end above the window margin (at the composer) and scroll; M3 menus scroll when they exceed the available height, so this is the spec'd behaviour with a tighter available height. Reason: the composer is floating chrome the menu must not cover.
