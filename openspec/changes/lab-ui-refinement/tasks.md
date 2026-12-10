## 1. Lab side app (hc-ptd.1)

- [x] 1.1 Build type `lab` (id suffix `.lab`, label "Hermes Lab"), installable beside dev and release

## 2. Branching, tone, reply actions (hc-ptd.2)

- [x] 2.1 Branch from any reply; parent and branches linked (`BranchLinks`)
- [x] 2.2 Amber "needs you" tone; Stop on `inverseSurface`; selection on `secondaryContainer`
- [x] 2.3 Reply actions Copy, Branch, Read aloud, Share, More; haptics

## 3. Extensions (hc-ptd.3)

- [x] 3.1 Manifest, parser with limits and scheme allow-list, template rendering, unit tests
- [x] 3.2 Store (enabled, imported, variables), import, share, remove
- [x] 3.3 Six built-in packs
- [x] 3.4 Starters sheet with form; composer button; empty-chat chips; reply More menu; link rules
- [x] 3.5 Kickoffs (one-time tokens) and `sendWhenOpen`

## 4. Cards (hc-ptd.4)

- [x] 4.1 Local card values survive; honest charts; diagram stability and Tidy up; frames stepper
- [x] 4.2 Large diagrams listed; table sort; streaming steadiness; reduced motion; no nested outlines

## 5. Home and wide windows (hc-ptd.5)

- [x] 5.1 Home: Needs you with request cards, Running, starter tiles, launcher composer
- [x] 5.2 Workers that outlive their turn on Home
- [x] 5.3 Pane hairline, selected row, Focus on this chat
- [x] 5.4 Model picker on the Home composer; the pick is set on the new chat before its first message, also with Edit first
- [x] 5.5 Pages pan sideways on open, back and the back swipe

## 6. HTML preview and small polish (hc-ptd.6)

- [x] 6.1 Inline preview touch-inert and cached
- [x] 6.2 User message fold, link style, untitled chat title, code block first line, readable width

## 7. Verify

- [x] 7.1 Material Expressive conformance check against `openspec/specs/material-expressive-design` (deviations in design.md)
- [x] 7.2 `:app:testDebugUnitTest :app:assembleDebug :app:lintDebug :app:assembleLab`
- [x] 7.3 Emulator pass: folded and unfolded, light and dark, against the mock gateway
- [ ] 7.4 Fold8 against the real gateway (hc-ptd.7, `needs-device-check`)

## Not done here

- "Open in canvas" for diagrams over 40 nodes: the canvas is bound to gateway surface ids.
- Selection context (C9b) and a docked workspace pane on wide windows.
- Interactive cards stay off by default (Settings > Interactive cards): the owner's call.
