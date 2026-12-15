## Context

Needs you today (`live-session-status`, `ui/chats/ChatsScreen.kt` `SessionRow`) comes from two places: `workspace.attention` (pending clarify/approval requests in chats this app drives) and `workspace.activity.isWaiting` (stock `session.active_list` status `waiting`). Both stop the moment a turn finishes. The chat list's `preview` field is the session's *first* user message (stock `_sql_preview_raw`), so the app cannot see from the list whether the last reply ended with a question.

Stock plugin hooks see every finished reply on every surface: `post_llm_call` carries `assistant_response`, and `on_session_end` (fired per turn by the turn finalizer) carries `completed` / `interrupted` / `failed`. `pre_llm_call` fires once at the start of every turn. The official mobile connector already uses this pair for reply pushes. It is upstream code (NousResearch hermes-official-plugins), so this change does not touch it.

The owner approved the UI on mock-review board `chats-needs-you-for-question-3aadda2e0679aa03` (round 1, approved with no pins).

## Goals / Non-Goals

**Goals:**
- Flag chats whose last completed reply ends with a question, from any surface, while the phone is off.
- Needs you filter chip in Chats, with a count and with chats that are not yet paged in.
- Clear on the next turn or on Mark as handled; opening the chat does not clear it.
- Question replies notify on the Needs you channel.

**Non-Goals:**
- No change to stock Hermes or to the official mobile connector plugin.
- No LLM classification of "is this a question". It is a text rule only.
- Kanban blocked cards don't count as Needs you (unchanged; `BoardParts.kt` keeps them separate).

**Anti-goals:**
- Tinting rows or adding halos (the owner rejected these in the working-row-contrast review).
- Clearing on open, which would lose the reminder the owner asked for.

## Approaches

1. **Owner plugin `needs-you` + app (chosen).** The plugin hooks turn end and turn start, stores `{session_id: {question, asked_at, turn_id}}`, and serves it to the app. It covers every surface and offline turns. Cost: a new small repo to install and keep.
2. **Patch the official mobile connector locally.** It already has the hooks, but edits are lost on every update of an upstream plugin. Rejected by the owner.
3. **App only.** The app checks the last reply of chats it drives or loads. This misses CLI/Telegram/cron/worker turns and turns that end while the app is closed. Rejected because cover-everything is the point.

## Decisions

### Question rule (shared, two implementations with one test table)
Take the reply, drop a trailing fenced code block, strip trailing whitespace and markdown emphasis/closing brackets/quotes (`*_\`)]"'`), and take the last sentence (split on `. ! ?` followed by whitespace/newline). It is a question if that sentence ends with `?`. The question text is that last sentence (or the last paragraph if it is shorter than 200 chars), trimmed to 200 chars with markdown stripped. Python lives in the plugin; Kotlin `QuestionReply.detect()` lives in `data/needsyou/` for push routing. Both are tested against the same `question_cases.json` vectors (copied into both repos).

### Plugin `hermes-needs-you` (`~/Code/HomeAgentic/hermes-needs-you`)
- Hooks: `post_llm_call` stashes `(turn_id, reply)` per session. `on_session_end` with `completed and not interrupted and not failed` and the matching turn_id runs the rule and sets or clears the entry. `pre_llm_call` deletes the session's entry. All three ignore delegated turns (`parent_session_id` set), so subagents never flag or clear the parent.
- Store: one JSON file under the profile's plugin data dir, written atomically under a lock. Entries older than 30 days are pruned on write. Hooks never raise (fail-open, log once).
- Dashboard routes (`/api/plugins/needs-you/`, dashboard auth applies), plain `(status, body)` functions as in dev-loop:
  - `GET sessions` → `{"sessions":[{"session_id","question","asked_at"}]}`, newest first.
  - `POST sessions/{id}/handled` → `{"ok":true}` and removes the entry (204-style idempotent when absent).
- Installed through `dev_install_plugin`. Version 0.1.0.

### App
- `data/needsyou/NeedsYouClient.kt` (GET/POST as in `DevLoopClient`), with a 404 → `available = false`, no error shown.
- `Workspace.needsYou: StateFlow<NeedsYouState>` merges plugin entries with `attention` and `activity.waiting` into `Map<sessionId, NeedsYouReason>` (`Prompt(request)`, `Waiting`, `Question(text)`). It refreshes with the chat list, on `session.active_list` polls, and on every local turn end. One `needsYou(id)` replaces the inline checks in `SessionRow`, Home and MainShell.
- Optimistic clear: sending a message or Mark as handled removes the entry locally at once; Mark as handled also POSTs, and restores the entry plus shows the M3E tonal snackbar if the POST fails.
- `ChatFilter` becomes `All, NeedsYou, Active, Pinned`. `NeedsYou` lists sessions in the merged map. Ids not in the loaded pages are fetched with the existing session-by-id call, so paging doesn't hide them. Chip: M3 `FilterChip`, label "Needs you", trailing count capsule `warningContainer`/`onWarningContainer` (`warning`/`onWarning` when selected), `contentDescription "Needs you, N"`, `heightIn(min = 48.dp)` touch target. Hidden count when 0, chip stays.
- Row second line under the Needs you filter: leading 14dp help icon in `warning`, the question (or prompt text) in `onSurface`. Under All the row is unchanged apart from the mark and pill.
- Long-press menu: "Mark as handled" (done-all icon) first, shown only when the reason is `Question`. A pending prompt is answered in the chat, and a gateway `waiting` clears itself.
- Empty state: `MessageState(done-all icon, "Nothing needs you", "Chats that ask you something show up here.")`.
- `PushRouting`: `kind == "reply"` with a non-blank body where `QuestionReply.detect(body)` is true → `PushChannel.Attention` (kind stays `TurnDone`).

### Calls made while building (differ from or add to the mock)
- A question-reply push keeps `NotificationKind.TurnDone`, so the owner's existing "Reply finished" setting still gates it; only the channel moves to Needs you.
- Every selected filter chip now leads with a check icon (M3 filter chip pattern), not only Needs you.
- There is no `onWarning` token in `HermesExtendedColors`; the selected count capsule uses the same ink as the amber `ChatMark` (white in light, `#2A1800` in dark).
- On Home, question chats use the existing attention-toned `WorkerNeedsYou` row (title + the question), with one tap to open the chat; titles are fetched with `api.session(id)`.
- The long-press menu items are built as one list, so their segmented shapes stay right with or without Mark as handled.
- The filter row scrolls horizontally, so four chips plus the Space chip fit narrow screens.

## Material Expressive conformance
- Components: M3 `FilterChip` (selected check, `secondaryContainer`), `DropdownMenuPopup` + `DropdownMenuGroup` segmented items, `MessageState` empty state, `Surface` pills with `CircleShape`.
- Tokens: amber `warning` / `warningContainer` / `onWarningContainer` from `LocalHermesColors`; rows stay on `surfaceContainer` (no tinting, no halos).
- Deviations: the count capsule inside a chip is a small trailing `Surface`, not an M3 `Badge` (a badge is not specified for chips). Recorded here on purpose.

## Risks / Trade-offs

- [Rhetorical or closing questions ("Anything else?") flag chats] → Mark as handled is one long-press away; the rule is the owner's own definition ("ends with a question"). Tune later from real misses.
- [Plugin session id ≠ app list id for some surfaces] → verify on device with a CLI turn and a Telegram turn. If ids differ, map them through `session_key` from `session.active_list`.
- [Two implementations of the rule drift] → the shared vector file runs in both test suites.
- [List refresh cost] → one small GET per refresh; no per-chat fetches.

## Open Questions

None. The owner settled where the check runs (own plugin), the notification channel (include), and the UI (board approved).
