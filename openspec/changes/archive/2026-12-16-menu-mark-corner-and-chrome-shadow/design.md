## Context

The chat menu grows out of the title pill (`ChatMenuMorphPopup` in `ui/chat/ChatHeader.kt`). The pill's row (`TitlePillRow`: 6dp start padding, 30dp `ChatMark`, 8dp gap, title, chevron) is reused as the details card's header. The card's corners lerp from the pill's radius (half its height, ~22.5dp) to `MenuOuterCorner` (28dp) top and 8dp bottom. The floating chrome (`ui/components/Scaffolds.kt`) is `floatingChromeColor()`, `floatingChromeBorder()` (1dp outlineVariant at 55%/40%) and `floatingChromeShadow()` (2dp); the composer, header pills and header toast use exactly that. The menu cards used the same colour and border with `MenuCardShadow` = 3dp.

## Goals / Non-Goals

**Goals:** the header mark keeps the pill's corner clearance in the open menu; the menu's border and shadow read like the composer's and the header pills'.

**Non-Goals:** changing the menu's corner radii, gap, widths, colours or motion; changing the pill itself; the unused `ChatSplitMenuPopup` (Material dropdown, not reachable from the title pill).

## Decisions

**Mark clearance as geometry.** The pill's clearance `g` is measured from the pill: its end cap is a circle of radius `Rp = pillHeight/2` centred at `(Rp, Rp)`; the mark's centre is `(6 + 15, pillHeight/2)`; `g = Rp - |Rp - cx| - 15` (= 6dp for a 45dp pill; `pillMarkGap`). For the card's current top-start radius `R(t)`, the corner arc is centred at `(R, R)`; if the mark's centre is inside the corner's square and farther than `R - 15 - g` from that centre, the mark is nudged straight towards it by the excess (`markCornerNudge`). At `t = 0`, `R = Rp` and the nudge is zero, so the morph still starts on the pill exactly. At 28dp the nudge is about (1.2dp, 0.9dp) (3px, 2px on the test phone, measured). The nudge is a draw-time translation of the mark only (`graphicsLayer`), so the header's layout, the title's truncation and the `titleCut` measurement are unchanged.

Alternatives: a bigger start padding for the whole header row (moves the title, and the title-cut measurement would need to follow); a smaller top corner (changes the menu's shape the owner did not ask about).

**Shadow: what was different.** Measured on the test phone, one pixel column across each right edge (border = 224, background = 253):

| Surface | Elevation | Shadow next to the border |
|---|---|---|
| Threads button / title pill (main window) | 2dp | 232, 238, 241, 244 … 252 (~10px) |
| Composer | 2dp | 233, 238, 242, 244 … 252 (~9px) |
| Menu cards, before | 3dp | 215, 220, 225, 229 … 249 (~17px+) |
| Menu cards at 2dp | 2dp | 216, 224, 229, 232 … 252 (~16px) |
| Menu cards at 1dp | 1dp | 220, 231, 236, 242 … 252 (~9px) |

So the elevation value alone was not the difference (2dp cards still read heavy). The cards are large: Android's shadows come from an area light, and a large caster blocks more of it, giving a darker, wider shadow at the same elevation. One check ruled out the popup window: clearing the popup root view's elevation (Compose sets 8dp on it to reserve window room) changed nothing.

**Shadow: the fix.** `MenuCardShadow` = 1dp for both cards; the details card lerps from the chrome's 2dp (as the pill) to 1dp as it opens. The 4dp card gap is kept; with the lighter shadows the band between the cards is gone.

Alternatives: keep 2dp and lighten the spot shadow colour (`Modifier.shadow(spotColor = …)`): more knobs, and `Surface` does not expose the colours; widen the card gap: changes the menu's design.

## Risks / Trade-offs

- The mark is a cookie/flower shape, not a circle; the geometry treats it as its 30dp bounding circle, which is what the eye reads in the pill too.
- 1dp is tuned on one phone (SM-A356U, light theme). Shadows scale the same way on other devices; dark theme shows shadows faintly anyway.

## Calls made on autopilot

- What "this menu" is: the chat menu that grows out of the title pill - its header holds the spinning chat mark the owner compares with "inside the pill".
- How to keep the mark's distance: nudge only the mark towards the grown corner's centre by the clearance it lost, zero at the morph's start - keeps the pill-to-card match and the title in place.
- What clearance to keep: the one measured from the pill's own geometry (about 6dp), not a fixed constant - follows the pill if its height changes.
- What made the shadow muddy: the cards' size (a large surface casts a darker, wider shadow at the same elevation), on top of their 3dp vs the chrome's 2dp - measured on the test phone; matching the chrome's 2dp alone still read heavy.
- Shadow fix: 1dp for the menu cards (details card 2dp→1dp through the morph) - the elevation whose edge measured like the composer's and pills'.
- Border: unchanged - the cards already used the chrome's border.
- Card gap: keep 4dp - the lighter shadow clears the band; the gap is the menu's design, not part of the complaint.
- Unused `ChatSplitMenuPopup`: left as is - not reachable from the title pill.
