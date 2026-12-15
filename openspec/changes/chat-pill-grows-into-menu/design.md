## Context
`SymmetricalChatTopBar` shows the chat menu with Material's `DropdownMenuPopup` anchored below the title pill: two `DropdownMenuGroup`s (details, actions) that scale in from the pill's bottom edge. Option C (mock board chat-menu-above-the-composer, round 3) wants the pill itself to become the details card, with the actions card sliding out under it, the same motion reversed on close.

## Decisions
- **One popup, anchored at the pill's top.** A `Popup` with its own position provider: horizontally centred in the window, its top at the pill's top minus the 8dp shadow room. The popup is as wide as the open menu (window width minus 2 × 12dp, at most 560dp) plus the shadow room, so its size only changes in height while it animates and the provider never moves it sideways.
- **Container transform by hand.** A custom `Layout` lays out the details card at `lerp(pill, open card, p)` for its left, width and height, and its corners at `lerp(pill radius, 28dp top / 8dp bottom, p)`. The card's content is measured at the current width, so the header row (the pill's own row: mark, title, folder · branch, chevron) keeps its pill layout at p = 0 and the chevron rides the card's right edge.
- **One spring drives everything.** `p` animates with `MaterialTheme.motionScheme.defaultSpatialSpec()` (the composer fold's spatial spring under `MotionScheme.expressive()`), `snap()` when `reducedMotion()`. The detail rows fade in over p 0.35..1 and the actions card over 0.25..0.75 while it slides from 24dp up and 60% height (top origin) to rest: thresholds on the same spring, so an interrupted open turns around smoothly and the close is the exact reverse.
- **Pill hand-off.** While p > 0.02 the real pill draws at alpha 0 and the popup's card stands in for it; at p = 0 both are pixel-identical, so the swap is invisible. The popup stays composed until the close settles (p = 0). The popup and app windows need not share an x origin (they don't under Robolectric), so the pill's left in the popup is measured on screen from both sides (`positionOnScreen`); the popup draws invisible for its first frame while it measures.
- **Header closes.** The card's header is a button ("Close chat menu"); outside taps and Back dismiss through the focusable popup; actions close the menu then run.
- **Cap.** `menuMaxHeightPx` now measures from the pill's top (the menu starts there), still floored 8dp above the composer and scrolling inside; the scroll column keeps 8dp vertical padding inside the scroll so shadows are whole (as on main).
- **Surfaces.** Both cards use the floating chrome colour, border and a 3dp shadow, matching mock C and the pill they grow from (`floatingChromeColor`/`floatingChromeBorder`); actions are `DropdownMenuItem`s with `MenuDefaults.itemShape`.

## Material Expressive conformance
- Motion: `MotionScheme.expressive()` spatial spring for bounds, thresholds for fades (the effects spring is not used separately, so every part reverses together). Reduced motion snaps.
- Shapes: 28dp outer / 8dp inner corners for the connected two-card menu (M3E connected group shape), stadium for the pill.
- Deviation: the menu is not a Material `DropdownMenu` any more (Material's popup scales in from the anchor and cannot start at the anchor's bounds). Reason: the owner's chosen container transform.

## Calls made on autopilot
- Scrim behind the open menu (mock C drew a 32% scrim): no scrim - the card body asks to keep the menu as on main, which has none, and a full-window popup would mix coordinate spaces.
- Width of the open card: window width minus 12dp each side, max 560dp - matches mock C's 12dp side insets; the cap keeps tablets/unfolded sane.
- Back and Threads while open: fade out with p - mock C hides them; the full-width card covers them anyway.
- Full title: the header keeps the pill's one-line title; when that title is cut at the open width, the details start with the full title (3 lines) - mock C's header would otherwise truncate it, and changing the header's line count mid-morph would make it jump.
- Menu items: `DropdownMenuItem(shape = MenuDefaults.itemShape(...))` as on main - the Compose tests run under Robolectric native graphics, because legacy graphics cannot hit-test those Path outlines.
- Fade timing: thresholds on the one spatial spring instead of a separate effects spring - keeps the reverse exact and interruptions smooth.
- Card colours: floating chrome colour for both cards - mock C used the chrome colour and the card is the pill.
- Shadow: 3dp for the open cards (pill keeps its 2dp, lerped) - Material menu elevation, as the groups on main.
- Old `ChatSplitMenuPopup`/`ChatMarkMenuButton`: left as they are - `ChatMarkMenuButton` has no callers in the app, out of scope.
