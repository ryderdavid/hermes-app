## Why

The owner asked for a badge on the Home tab "when there's something to merge, or really any number of items that have a need you ask". The Home tab already has a badge, but it counts only chats (prompts, the gateway's waiting, question replies). Home's Needs you section header adds up a different sum inline: requests, worker questions, build offers, the pending build and question chats. A build ready to install lights the section and leaves the tab blank (screenshot ~/.hermes/attachments/10640.jpg).

The header sum is also wrong on its own: it counts `attention.size` (every pending request, and an autopilot chat again beside its request), counts each worker question instead of each listed chat, and Home never lists a chat the gateway reports as waiting, which the tab badge does count.

Owner-approved on https://mac-studio.tail1ed0e3.ts.net:8790/r/home-tab-badge-counts-everyt-fbb9a4f341a893af.

## What Changes

- One shared Needs you summary in the data layer (`data/needsyou`), built by a pure function and exposed by `Workspace` as a StateFlow. It holds the rows of Home's Needs you section and their count.
- The Home tab badge (bottom bar and navigation rail; both draw the same icon slot) and the section header both read that count. HomeScreen's inline sum is removed.
- The count is one per listed row: each chat that needs the owner (prompt, gateway waiting, question reply; once per chat), each other chat with a worker question, each dev-loop build offer, and the pending build only while it waits on the owner (Waiting, Failed, Installed; not Building or Ready).
- Home lists a row for a chat the gateway reports waiting that has no request on this phone, so every chat the badge counts is listed.
- The section header shows its count from 1 (it showed nothing below 2).

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `chat-needs-you`: "Home counts question replies" now says the Home tab badge and the Needs you header share one count, covering every item listed under Needs you and the pending-build rule.

## Impact

- `data/needsyou/NeedsYou.kt` (chat list in `NeedsYouState`, new `NeedsYouSummary`), `data/devloop/PendingBuild.kt` (`needsOwner`), `data/workspace/Workspace.kt` (`workerQuestions`, `needsYouSummary`), `ui/home/HomeScreen.kt` (section drawn from the summary), `ui/shell/MainShell.kt` (badge).
- Tests: `data/needsyou/NeedsYouSummaryTest.kt`, `ui/home/NeedsYouBadgeTest.kt` (Robolectric Compose).
