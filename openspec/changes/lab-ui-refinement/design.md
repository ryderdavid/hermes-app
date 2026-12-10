# Design

## Extensions are data, not code

A pack is a JSON manifest read by `ExtensionParser` (64 KB cap; at most 12 starters, 8 reply
actions, 8 link rules, 8 variables, 6 fields per starter). It can only: put text in the chat box
or send it, ask a follow-up on a reply (same chat or a new branch), and turn a pattern in a reply
into a link. Link targets are limited to `https`, `http` and `obsidian`; a rule gives a URL or a
prompt, never both. Nothing in a pack runs. That is what makes an imported pack safe to review
in one screen ("open one to read everything it does") and safe to share.

Alternatives rejected: a plugin API with code (review burden, signing, no longer shareable as a
file); hardcoding Obsidian/Beads/OpenSpec (one person's setup in everyone's app).

Built-in packs live in `assets/extensions`; imported ones and the person's choices in DataStore
`hermes_extensions`. Only Thinking tools is on by default.

## Kickoffs

A starter that sends, and a reply action in a new branch, must send a prompt as a chat opens.
The prompt is held in memory under a one-time token (`Kickoffs`) and the route carries only the
token, so a restored back stack never re-sends. `ChatController.sendWhenOpen` waits for history
and the first connect.

## Home

One screen answers three questions in order: what needs me, what is running, what do I start.
Request cards on Home are the chat's own `RequestCard`, not a lookalike, so an answer there is
the same call as in the chat. Workers are read per open chat from `WorkspaceThreads`. The
launcher is the real `Composer` in `launcher` mode: no attachments, and the model pill picks the
model for the next chat started from Home. The pick travels with the kickoff token and is set on
the new session before its first message; it then resets to the gateway default.

## Wide windows

`PaneState` (`LocalPanes`) carries the id of the chat open beside the list and whether the chat
is focused. Focus swaps the scene strategies to none, so the chat shows alone; it resets when the
window narrows or the chat closes.

## Material Expressive conformance

- Components and tokens: see the proposal. All colours come from `MaterialTheme.colorScheme` or
  `ui/theme` (`LocalHermesColors` for the warning tone).
- Deviations, each on purpose:
  1. **Selection uses `secondaryContainer`, not `tertiaryContainer`.** With the dynamic seed the
     tertiary role reads as a foreign pink next to the rest of the screen.
  2. **"Needs you" uses an amber warning container**, outside the M3 role set. An approval must
     not look like an error (red) or like a selection.
  3. **Stop is `inverseSurface`**, not `error`: stopping a run is not destructive.
  4. **Starter tiles are fixed 132 x 96 dp** rather than a carousel component: three fit a phone
     width with the fourth peeking, which signals the row scrolls.
  5. **Pages pan with emphasized easing, not an expressive spring.** A full-width page that
     overshoots at the end of a pan reads as a toy; the pan replaces Navigation 3's default
     back, which shrank the page into a card and dropped it (owner's request, 2026-12-10).
  6. **The inline HTML preview takes no touches.** A web view inside a scrolling list steals the
     scroll; the whole preview is one button that opens the full view.
- Accessibility floors kept: 48 dp targets, state descriptions on switches and sorted columns,
  reduced motion honoured in hosted pages, text scales with the system.
