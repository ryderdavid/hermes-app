## Context

The chat menu grows out of the title pill (`ChatMenuMorphPopup` in `ui/chat/ChatHeader.kt`). The pill's row (`TitlePillRow`: 6dp start padding, 30dp `ChatMark`, 8dp gap, title, chevron) is reused as the details card's header. The card's corners lerp from the pill's radius (half its height, ~22.5dp) to `MenuOuterCorner` (28dp) top and 8dp bottom. The floating chrome (`ui/components/Scaffolds.kt`) is `floatingChromeColor()`, `floatingChromeBorder()` (1dp outlineVariant at 55%/40%) and `floatingChromeShadow()` (2dp); the composer, header pills and header toast use exactly that. The menu cards used `MenuCardShadow` = 3dp.

## Goals / Non-Goals

**Goals:** the header mark keeps the pill's corner clearance in the open menu; the menu wears the chrome's border/shadow pair.

**Non-Goals:** changing the menu's corner radii, gap, widths, colours or motion; changing the pill itself; the unused `ChatSplitMenuPopup` (Material dropdown, not reachable from the title pill).

## Decisions

**Mark clearance as geometry.** The pill's clearance `g` is measured from the pill: its end cap is a circle of radius `Rp = pillHeight/2` centred at `(Rp, Rp)`; the mark's centre is `(6 + 15, pillHeight/2)`; `g = Rp - |centre - capCentre| - 15` (= 6dp for a 45dp pill). For the card's current top-start radius `R(t)`, the corner arc is centred at `(R, R)`; if the mark's centre is farther than `R - 15 - g` from it, the mark is nudged straight towards that centre by the excess (`markCornerNudge`). At `t = 0`, `R = Rp` and the nudge is zero, so the morph still starts on the pill exactly. At 28dp the nudge is about (1.5dp, 1.2dp). The nudge is a draw-time translation of the mark only (`graphicsLayer`), so the header's layout, the title's truncation and the `titleCut` measurement are unchanged.

Alternatives: a bigger start padding for the whole header row (moves the title, and the title-cut measurement would need to follow); a smaller top corner (changes the menu's shape the owner did not ask about).

**Shadow.** Both cards take `floatingChromeShadow()`; `MenuCardShadow` is removed. The details card stays at 2dp through the morph instead of lerping 2→3dp. The 4dp card gap is kept: with the lighter shadow the band between the cards fades like the gaps between the header pills.

## Risks / Trade-offs

- The mark is a cookie/flower shape, not a circle; the geometry treats it as its 30dp bounding circle, which is what the eye reads in the pill too.
- Reduced shadow slightly reduces the menu's separation from content behind it; it now matches the composer's, which the owner asked for.

## Calls made on autopilot

- What "this menu" is: the chat menu that grows out of the title pill - its header holds the spinning chat mark the owner compares with "inside the pill".
- How to keep the mark's distance: nudge only the mark towards the grown corner's centre by the clearance it lost, zero at the morph's start - keeps the pill-to-card match and the title in place.
- What clearance to keep: the one measured from the pill's own geometry (about 6dp), not a fixed constant - follows the pill if its height changes.
- What made the shadow muddy: the cards' 3dp shadow vs the chrome pair's 2dp (wider, greyer sides; stacked band in the 4dp gap) - measured on the test phone's screenshot.
- Shadow fix: use `floatingChromeShadow()` on both cards and drop the 2→3dp lerp - the owner asked it to match the composer and header pills.
- Card gap: keep 4dp - the lighter shadow clears the band; the gap is the menu's design, not part of the complaint.
- Unused `ChatSplitMenuPopup`: left as is - not reachable from the title pill.
