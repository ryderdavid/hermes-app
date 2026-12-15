## ADDED Requirements

### Requirement: Work in chat reopens the chat working on the bead

"Work in chat" on a bead (the Project page Work list tile and the bead detail sheet) SHALL open the
chat already working on that bead when one is found, and SHALL open a new chat with
"Work on bead <id>: <title>" filled in only when none is found.

#### Scenario: Nothing found
- **WHEN** no saved link exists and no chat claimed the bead
- **THEN** a new chat opens with "Work on bead <id>: <title>" in the composer

### Requirement: A saved link is checked first

The app SHALL save a bead -> chat link on this phone when a chat opened by "Work in chat" gets its
session id, and SHALL open that chat on later taps without searching the server. A saved link whose
chat the server reports gone (HTTP 404) SHALL be dropped and the lookup SHALL continue.

#### Scenario: Saved link wins
- **WHEN** the person taps "Work in chat" on a bead whose chat this phone saved
- **THEN** that chat opens and the server is not searched

#### Scenario: Saved chat was deleted
- **WHEN** the saved chat no longer exists on the server
- **THEN** the link is dropped and the server lookup runs

### Requirement: The server lookup keeps only chats that claimed the bead

Without a usable saved link, the app SHALL search the server's chats for the bead id and keep only
chats whose tool calls claimed the bead (the claim check of the chat title pill), skipping archived
chats and `kanban`, `cron` and `subagent` sessions. It SHALL open the most recently active one and
save its link. A failed lookup SHALL fall back to a new chat.

#### Scenario: Mentions are not claims
- **WHEN** the search returns a chat that only mentions the bead id and an older chat that claimed it
- **THEN** the chat that claimed it opens, and its link is saved

#### Scenario: Most recently active claiming chat wins
- **WHEN** several chats claimed the bead
- **THEN** the most recently active one opens

### Requirement: Work in chat shows progress while it looks

While the lookup runs, the "Work in chat" button SHALL keep its label, show a small spinner in
place of its icon, and ignore further taps.

#### Scenario: Spinner during lookup
- **WHEN** the person taps "Work in chat" and the lookup has not finished
- **THEN** the button shows a spinner with the label "Work in chat"
