## Why
The chat menu drops as a separate popup under the title pill, so the pill and its menu read as two unrelated things. On the mock board (chat-menu-above-the-composer, round 3) the owner picked option C: the pill itself grows into the menu's details card and the actions card slides out under it.

## What Changes
- Tapping the title pill morphs the pill (its bounds, shape and content) into the details card of the chat menu, a container transform on the app's expressive spatial spring. The pill's row (mark, title, folder · branch, chevron) stays as the card's header; the detail rows fade in under it.
- The actions card slides out from under the details card a beat later, on the same spring.
- Back and Threads fade out while the card widens over them, and back in on close.
- Closing (tap the card's header, tap outside, Back, or pick an action) plays the same motion in reverse into the pill.
- With reduced motion (animator scale 0) the pill and menu switch at once.
- The menu still ends at least 8dp above the composer, scrolls when it does not fit, and keeps whole shadows.

## Capabilities
### Modified Capabilities
- `chat-title-context-pill`: the chat menu grows out of the title pill instead of opening below it.

## Impact
- `app/src/main/java/com/ryderdavid/hermes/ui/chat/ChatHeader.kt` (`SymmetricalChatTopBar`, new morph popup), `ChatHeaderMeta.kt` (morph geometry helpers).
- Tests: `ChatTopBarInteractionTest`, new `ChatMenuMorphTest`.
