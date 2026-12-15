## Why

The owner (t_e5a5d150, hermes-app-8qk): "The spinning icon is a little too close to the edge, and should retain its distance from the corner that it has when it's inside the pill. Additionally, the shadow on this menu looks a little muddy. Compare it to the border and shadow pairs you've made for things like the composer or the header pills, and figure out what's different about it."

What is different, measured on the test phone (screenshots, pixel columns across the edges):

- **Mark.** In the title pill the 30dp chat mark sits 6dp from the pill's start, nearly concentric with the pill's rounded end, so it clears the curve by about 6dp all round. When the pill grows into the chat menu, the header row keeps the same 6dp padding but the card's top corners grow from the pill's ~22dp radius to 28dp, so the mark ends up about 4dp from the curve at the diagonal.
- **Shadow.** The composer, the header pills and the menu cards all use the same border (`floatingChromeBorder()`). The difference is size: the chrome is 44-52dp tall, the menu cards are several hundred dp each way. A large card blocks far more of Android's area light, so at a similar elevation (the cards used 3dp, the chrome 2dp) it casts a darker shadow about twice as wide: next to the border, the cards measured 215→249 over ~17px where the Threads button measures 232→252 over ~10px. Shadows that wide and grey also stack in the 4dp gap between the two cards.

## What Changes

- The chat menu header's mark keeps the clearance from the card's rounded top-start corner that it has from the pill's rounded end: as the corner grows during the open morph, the mark is nudged inward (towards the corner's centre) just enough to keep that clearance; at the start of the morph it does not move, so the pill and card still match exactly. The title and chevron do not move.
- The menu cards' shadow drops to 1dp (`MenuCardShadow`), which on the test phone gives the cards the same edge as the composer and header pills (220→252 over ~9px). The details card starts at the pill's 2dp and settles at 1dp as it opens. The border is unchanged (already the chrome's).

## Capabilities

### New Capabilities

### Modified Capabilities
- `chat-title-context-pill`: the chat menu header's mark keeps its corner clearance; the menu's cards cast a shadow that matches the floating chrome's.

## Impact

`ui/chat/ChatHeader.kt`, `ui/chat/ChatHeaderMeta.kt` (pure geometry), `ChatMenuMorphTest`. No gateway or wire change.
