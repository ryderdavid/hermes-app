# Graft Spec: mock-review `wake=false` Copy

## Target
- **Plugin:** `mock-review` (`~/.hermes/plugins/mock-review`)
- **Upstream:** `https://github.com/apelabs-dev/hermes-mock-review`
- **File:** `mockreview/board/board.js`
- **Baseline commit:** `e66a199` (v2.5.0)
- **Patch file:** `board-wake-copy.patch`

## Intent
When `hermes-app` opens a `mock-review` board inside its Android WebView, the app's native review bridge intercepts review submission and wakes Hermes automatically. Because the board server itself runs with `wake=false`, upstream `board.js` renders:

> `Saved. This board does not ping Hermes: tell it in chat.`

in the top banner, send bar, and toast. That copy is misleading inside `hermes-app` because the app bridge *does* wake Hermes.

Replace the `state && state.wake === false` copy in `savedCopy(state, otherwise, sub)` with a neutral confirmation:

> `Feedback saved.`

## Invariants
1. When `state && state.wake === false`, `savedCopy(...)` MUST return `'Feedback saved.'` and MUST NOT tell the user that Hermes was not pinged or to "tell it in chat".
2. Non-owner / guest copy (`STORED_GUEST_COPY`, `OWNER_ONLY_COPY`, `!ownerSends()`) and `wake !== false` code paths MUST remain untouched.
3. The patch MUST stay minimal, idempotent, and cleanly reversible via `git apply`.

## Sync & Self-Healing Procedure
Run `./apply.sh` (or the Hermes cronjob `mock-review-wake-copy-sync`):

1. **Already applied:** `git -C ~/.hermes/plugins/mock-review apply --reverse --check tools/plugin-patches/mock-review/board-wake-copy.patch` succeeds → exit cleanly, no changes needed.
2. **Clean reapply (after upstream update):** `git -C ~/.hermes/plugins/mock-review apply --check ...` succeeds → apply the patch.
3. **Drift / conflict (upstream refactored `board.js`):**
   - Read this `graft.md` and inspect `~/.hermes/plugins/mock-review/mockreview/board/board.js` for the `wake === false` branch in `savedCopy` (or its replacement).
   - Apply the intent above while preserving all invariants.
   - Regenerate `board-wake-copy.patch` with:
     ```bash
     git -C ~/.hermes/plugins/mock-review diff mockreview/board/board.js > /Users/ryder/Code/hermes-app/tools/plugin-patches/mock-review/board-wake-copy.patch
     ```
   - Update the baseline commit in this file if appropriate and report the adaptation.
