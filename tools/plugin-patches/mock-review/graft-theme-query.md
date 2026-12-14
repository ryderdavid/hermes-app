# Graft Spec: mock-review Host Theme Query & Live Sync

## Target
- **Plugin:** `mock-review` (`~/.hermes/plugins/mock-review`)
- **Upstream:** `https://github.com/apelabs-dev/hermes-mock-review`
- **File:** `mockreview/board/board.js`
- **Baseline commit:** `e66a199` (v2.5.0)
- **Patch file:** `board-theme-query.patch`

## Intent
When `hermes-app` opens a `mock-review` board in its Android WebView, the app's in-app Light/Dark theme setting can differ from the OS `prefers-color-scheme`. Allow the host to pass `?theme=dark` or `?theme=light` in the URL and call `window.__hermesSetTheme('dark' | 'light')` to update the board's theme immediately without reloading.

## Invariants
1. When `?theme=dark` or `?theme=light` is present (or set via `window.__hermesSetTheme`), `boardTheme()` and `designTheme(r)` MUST honor it when valid.
2. When no host theme is set, existing `default_theme` / `prefers-color-scheme` / user preference behavior MUST remain unchanged.
3. The patch MUST stay minimal, idempotent, and cleanly reversible via `git apply`.
