# Graft Spec: mock-review Canvas Zoom Bar Docked Below Canvas

## Target
- **Plugin:** `mock-review` (`~/.hermes/plugins/mock-review`)
- **Upstream:** `https://github.com/apelabs-dev/hermes-mock-review`
- **Files:** `mockreview/board/board.js`, `mockreview/board/board.css`, `mockreview/board/tw.css`
- **Baseline commit:** `e66a199` (v2.5.0)
- **Patch file:** `board-canvas-zoom-bar.patch`

## Intent
Upstream mounts `.canvas-controls` (hand tool, zoom out/in, percentage readout, fit, 100%) inside `.art-canvas` with `position: absolute; bottom: 12px`, floating over the bottom edge of canvas content. On narrow/mobile viewports (such as the `hermes-app` WebView), that floating bar obscures the bottom of cards and captions.

Move `.canvas-controls` out of `.art-canvas` into its own dedicated `.canvas-bar` section immediately below the canvas inside the artifact `<figure>`, and subtract the bar height (`--cv-barh`, default `52px`) from `.blk-art-canvas .art-canvas` height so the canvas + bar still fit cleanly between the top bar and bottom footer without introducing an extra scrollbar.

## Invariants
1. `.canvas-controls` MUST NOT be a child of `.art-canvas` and MUST NOT float over canvas content.
2. `.canvas-bar` MUST carry `data-mr-no-pin=""` so pin mode cannot drop pins on the zoom bar.
3. `.blk-art-canvas .art-canvas` height MUST subtract `var(--cv-barh, 52px)` so `fitArtifactCanvas()` measures only the unobstructed canvas area and bare canvas boards don't overflow vertically.
4. `tw.css` MUST stay in sync with `board.css` (since `index.html` loads `tw.css`).
5. The patch MUST stay minimal, idempotent, and cleanly reversible via `git apply`.
