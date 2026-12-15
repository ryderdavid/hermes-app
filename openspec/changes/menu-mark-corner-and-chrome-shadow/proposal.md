## Why

The owner (t_e5a5d150, hermes-app-8qk): "The spinning icon is a little too close to the edge, and should retain its distance from the corner that it has when it's inside the pill. Additionally, the shadow on this menu looks a little muddy. Compare it to the border and shadow pairs you've made for things like the composer or the header pills, and figure out what's different about it."

What is different, measured on the test phone:

- **Mark.** In the title pill the 30dp chat mark sits 6dp from the pill's start, nearly concentric with the pill's rounded end, so it clears the curve by about 6dp all round. When the pill grows into the chat menu, the header row keeps the same 6dp padding but the card's top corners grow from the pill's ~22dp radius to 28dp, so the mark ends up about 4dp from the curve at the diagonal.
- **Shadow.** The composer, the header pills and the toast all use the floating chrome pair: `floatingChromeBorder()` with a 2dp shadow (`floatingChromeShadow()`). The menu's two cards use the same border but a 3dp shadow (`MenuCardShadow`, "Material menu elevation"). The 3dp shadow spreads wider and greyer along the sides (pixels fade 215→247 over 14px vs the composer's 233→253 over 9px), and the two cards' shadows stack in the 4dp gap between them into a grey band.

## What Changes

- The chat menu header's mark keeps the clearance from the card's rounded top-start corner that it has from the pill's rounded end: as the corner grows during the open morph, the mark is nudged inward (towards the corner's centre) just enough to keep that clearance; at the start of the morph it does not move, so the pill and card still match exactly. The title and chevron do not move.
- Both chat menu cards use the floating chrome's shadow (`floatingChromeShadow()`, 2dp) instead of 3dp, so the menu wears the same border and shadow pair as the composer and the header pills. The details card no longer lerps its shadow during the morph (it was already 2dp as the pill).

## Capabilities

### New Capabilities

### Modified Capabilities
- `chat-title-context-pill`: the chat menu header's mark keeps its corner clearance; the menu's cards use the floating chrome shadow.

## Impact

`ui/chat/ChatHeader.kt`, `ui/chat/ChatHeaderMeta.kt` (pure geometry), `ChatMenuMorphTest`. No gateway or wire change.
