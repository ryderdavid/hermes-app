## 1. Menu stays above the composer (hermes-app-9ac)
- [ ] 1.1 Failing tests: `menuMaxHeightPx` with frame height, composer floor and gap; top-bar interaction test that the open menu is no taller than the room above the floor and still reaches "Insert server file" by scrolling
- [ ] 1.2 Cap the menu with the frame height (popup coordinate space) and the composer top reported by `ChatScreen`
- [ ] 1.3 Material Expressive conformance check against openspec/specs/material-expressive-design (components and margins unchanged)
- [ ] 1.4 Checks: unit tests, assembleDebug, lintDebug
- [ ] 1.5 Device check on the test phone at a short display size (wm size 1080x1700) and full size: menu below the pill, above the composer, scrolls
