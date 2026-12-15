## Why
Small fixes the owner files from a project chat stall on "Should I work on this? Reply go to start." That question is plain text, so the chat goes idle with no Needs you, and nothing happens until the owner comes back and remembers to say go. The owner wants to hand a change off and only hear back when there's a build to test.

## What Changes
- **Autopilot pill** in the composer of a new project chat (before the first message). With it on, Send creates a `goal_mode` card on the project's Kanban board instead of starting a chat turn. The card pins the process skills, so the worker still brainstorms, writes the OpenSpec change, files a bead, builds and tests.
- The worker **makes its own design calls** and writes them into the spec. It stops only to offer a test build, or when it blocks with `needs_input` on a question it really can't settle.
- **The chat follows the card.** It is titled from the request and shows one live card (steps, card id, worker thread, Stop). Text typed in the chat afterwards goes to the card as a steer comment.
- **Needs you on return.** A test-build offer or a `needs_input` block turns the chat amber Needs you, in the chat list too, with Install / Send back or an answer field that resumes the card.
- Skill side (hermes-dev-loop, separate bead): an autopilot worker procedure, and handoff questions in normal chats go through `clarify` so they are real prompts. Question-ending replies being flagged Needs you in general is the separate "Chats: Needs you for question replies" board.

## Impact
- App only, plus a dev-loop skill update. No changes to core Hermes: stock `POST /tasks` already takes `goal_mode`, `skills` and `workspace_kind`.
- Mock: https://mac-studio.tail1ed0e3.ts.net:8790/r/autopilot-project-chat-strai-545300288d800118 (owner approved: composer pill; also hide the mic button for now).
