## Why
On a shorter screen the chat menu (details group + actions group) ran down over the floating composer. When it was a little taller still, Material's positioner could not fit it below the title pill and pinned it at the top margin, over the pill. Two causes: the height cap ignored the composer, and it measured the room from the visible frame's bottom edge while the popup positions against the frame's height with the anchor in window coordinates (an error the size of the status bar).

## What Changes
- The chat menu's height is capped to the room between the title pill and 8dp above the composer pill, and never past the window's 48dp menu margin. Content past the cap scrolls inside the menu.
- The cap uses the same coordinate space as the popup positioner (visible frame height, anchor in window coordinates), so a capped menu always fits below the pill.

Components and tokens: unchanged. `DropdownMenuPopup` with two `DropdownMenuGroup`s (`MenuDefaults.groupShape`), `DropdownMenuItem`; Material's 48dp menu vertical margin; 8dp gap to the composer (the app's standard chrome gap). No colour, type, shape or motion change.

## Impact
- `ui/chat/ChatHeader.kt` (`SymmetricalChatTopBar`, `ChatSplitMenuPopup`), `ui/chat/ChatHeaderMeta.kt` (`menuMaxHeightPx`), `ui/chat/ChatScreen.kt` (reports the composer's top).
- Bead: hermes-app-9ac.
