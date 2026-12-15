## 1. Menu stays above the composer (hermes-app-9ac)
- [x] 1.1 Failing tests: `menuMaxHeightPx` with frame height, composer floor and gap; top-bar interaction test that the open menu is no taller than the room above the floor and still reaches "Insert server file" by scrolling
- [x] 1.2 Cap the menu with the frame height (popup coordinate space) and the composer top reported by `ChatScreen`
- [x] 1.3 Material Expressive conformance check against openspec/specs/material-expressive-design (components and margins unchanged)
- [x] 1.4 Checks: unit tests, assembleDebug, lintDebug
- [x] 1.5 Device check on the test phone at a short display size (wm size 1080x1700) and full size: menu below the pill, above the composer, scrolls

## 2. Shadows not cut by the scroll area (hermes-app-9ac)
- [ ] 2.1 Failing test: the scroll area leaves at least 8dp above the first group and below the last group
- [ ] 2.2 Pad the scrolled content by 8dp vertically; offset the popup up by 8dp; grow the cap by 8dp
- [ ] 2.3 Material Expressive conformance check (menu elevation token unchanged)
- [ ] 2.4 Checks: unit tests, assembleDebug, lintDebug, contract check
- [ ] 2.5 Device check: pixel column below the last group shows a soft gradient at 1080x1700 (scrolled to end) and 2340 (fits)
