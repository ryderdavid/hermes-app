# Lab UI refinement: extensions, branching, Home as mission control, honest cards (hc-ptd)

## Why

The owner's goal of 2026-12-10: make the Compose client fit the way he works with coding and
reasoning agents (brainstorm, branch when an idea turns up, hand off, mostly unattended after
kickoff), look as if a professional Android design team built it, and stay a tool he could
share. Three gaps stood in the way:

1. **Workflow features were either missing or would have been hardcoded.** Obsidian, Beads,
   OpenSpec, Kanban fan-out and unattended runs are one person's setup. Built into the core they
   would make the app unshareable.
2. **Home did not answer "what needs me, what is running?"** Approvals and questions needed the
   chat opened; workers that outlive a turn were invisible; starting a chat was a FAB.
3. **The Hermes Intelligent UI reports listed card behaviour the client lacked**: card values lost
   on scroll, charts without honest ranges, diagrams that jump between revisions, no frames, no
   table sort, cards that jitter while streaming, an inline HTML preview that fights the scroll.

All of it ships first in a side app, **Hermes Lab** (build type `lab`, id suffix `.lab`), which
installs beside the dev and release builds.

## What changes

- **Extensions (packs).** A pack is a JSON manifest, never code: starters (prompt templates with
  a short form), reply actions (follow-ups, optionally asked in a new branch), link rules
  (a pattern in a reply becomes a link or a prompt) and variables the person sets once. Six packs
  ship with the app: Thinking tools (on by default), Unattended runs, Worker fan-out, Beads,
  OpenSpec, Obsidian wiki. Packs are switched on in More > Extensions, can be read in full,
  imported from a file and shared.
- **Branching.** Any reply can start a branch (`session.branch`); a branch knows its parent and the
  parent lists its branches. A reply action can ask its follow-up in a new branch.
- **Home as mission control.** Needs you (the chat's own request cards, answered from Home; a
  worker's question), Running (status, live timer, workers summary), Start something (starter
  tiles), Pick up where you left off, and the chat composer as the launcher, with its model picker.
- **Wide windows.** A hairline between list and chat, the open chat marked in the list, and Focus
  on this chat / Show the list in the chat header.
- **Reply actions**: Copy, Branch, Read aloud, Share, More. "Needs you" uses the amber warning
  tone everywhere; haptics on send, stop, approve.
- **Cards**: values survive scroll and revisions; honest charts (ranges, forecast band, source,
  illustrative label); diagrams keep node positions with Tidy up; frames stepper; diagrams over 40
  nodes are listed; table sort; streamed cards hold their height and stay inert; hosted pages
  follow reduced motion; no outlined card inside an outlined card.
- **Inline HTML preview** is touch-inert (tap opens the full view) and cached.
- Smaller: a long user message folds at six lines; links in replies are primary colour with an
  underline; an untitled chat is named by its first message; fenced code has no blank first line.

## Material 3 Expressive

Components: `Surface`, `ListItem`-style grouped rows (`ListGroup`), `Switch`, `ModalBottomSheet`,
`AssistChip`, `FilledTonalIconButton`, `DropdownMenu`, `LoadingIndicator`, `NavigationSuiteScaffold`
with `ListDetailSceneStrategy`. Colour roles: `secondaryContainer` for selection and starter tiles,
`surfaceContainer*` for groups, `outlineVariant` for hairlines, the theme's warning container for
"needs you", `inverseSurface` for Stop. Type and shape from the theme scale
(`titleMedium`/`bodyMedium`, `shapes.extraLarge` for tiles and cards). Motion from
`MotionScheme.expressive()`; no new springs on transcript rows.

## Impact

- New: `data/extensions/*`, `ui/extensions/*`, `assets/extensions/*.json`,
  `data/chat/BranchLinks`, `data/surfaces/SurfaceLocal`, `data/surfaces/a2ui/ChartModel`,
  `ui/surfaces/A2uiCharts`, `Frames`, `TableSort`, `ReducedMotion`.
- Changed: `ui/home/HomeScreen`, `ui/chat/*`, `ui/shell/HermesNavDisplay`, `ui/components/ListGroup`,
  `ui/chats/ChatsScreen`, `ui/artifacts/HtmlArtifactViews`, `data/chat/ChatController`,
  `data/workspace/Workspace`, `app/build.gradle.kts` (build type `lab`).
- No gateway change. Uses `session.branch` / `session.branch_whole`, already in the protocol.
