## Why
Tapping the chat's title pill while the keyboard was up opened the chat menu on top of the pill (a letter and the chevron poking out at its edges) instead of below it. The menu is taller than the room the keyboard leaves, so Material's dropdown positioner fell back to the top margin. The pill's second line also repeated the model and context that the composer shows, and showed "Working · 0:42", which the spinner and the timeline already say. Meanwhile it said nothing about where the chat is working: the branch, a worktree, or the beads it has claimed.

The composer's model pill showed subscription usage as a bottom hairline bar. The owner chose Option 4 in OpenDesign (`model-pill-option-4-hybrid`): a micro context ring around the provider icon and a usage-cap dot that only appears near the cap.

## What Changes
- The chat menu opens below the title pill. If the keyboard is up, the app closes it first and opens the menu once it is down. The menu's height is also capped to the room below the pill, so it never covers the pill.
- Title pill second line: folder · branch (or worktree name) · claimed beads. "Working · time", the model and the context share leave the title pill. A connection problem still shows its word first.
- Branch and worktree come from the dashboard (`GET /api/git/status`, `GET /api/git/worktrees`) for the chat's project folder. Absent outside a git repository.
- Beads for the chat: ids the chat claimed in its own tool calls (`beads_claim`, or `bd update <id> --claim` / `--status in_progress`), plus beads linked to Kanban cards the chat launched (beads bridge). Each is resolved through the bridge (`GET /beads/{id}`) for its title and status. Closed beads leave the pill but stay listed in the menu. Nothing shows when the bridge is absent.
- The chat menu's details list the full folder path, branch/worktree, each bead (id, title, status), model, and context.
- Composer model pill (Option 4): a 1.8dp ring around the provider icon shows context left (primary; warning at 25% or less; error at 10% or less). A 7dp dot after the model name shows subscription usage: hidden below 75%, warning from 75%, error from 90%. The hairline bar and the inline cap text are removed; the model picker still shows the full usage cards.

## Impact
- `ui/chat/ChatHeader.kt`, `ChatHeaderMeta.kt`, `ChatScreen.kt`, `ChatViewModel.kt`, `Composer.kt`; a new `data/chat/ChatWorkContext.kt`.
- New dashboard reads: `git/status`, `git/worktrees` (stock routes).
