## ADDED Requirements

### Requirement: Work in chat reopens the chat working on the bead

"Work in chat" on a bead (the Project page Work list tile and the bead detail sheet) SHALL open the
chat already working on that bead when one is found, and SHALL open a new chat with
"Work on bead <id>: <title>" filled in only when none is found. The lookup order SHALL be:
a link this phone saved when "Work in chat" started a chat for the bead; else the server's chats
found by searching for the bead id, kept only when their tool calls claimed the bead (the same
claim check as the chat title pill), skipping archived chats and Kanban worker, cron and subagent
sessions, and picking the most recently active one. A saved link whose chat the server reports
gone SHALL be dropped and the lookup SHALL continue. A failed server lookup SHALL fall back to a
new chat.

#### Scenario: Saved link wins
- **WHEN** the person taps "Work in chat" on a bead whose chat this phone saved
- **THEN** that chat opens and the server is not searched

#### Scenario: Server fallback keeps only chats that claimed the bead
- **WHEN** there is no saved link and the search returns a chat that only mentions the bead id and an older chat that claimed it
- **THEN** the chat that claimed it opens, and its link is saved

#### Scenario: Most recently active claiming chat wins
- **WHEN** several chats claimed the bead
- **THEN** the most recently active one opens

#### Scenario: Nothing found
- **WHEN** no saved link exists and no chat claimed the bead
- **THEN** a new chat opens with "Work on bead <id>: <title>" in the composer, and once that chat has a session id the phone saves the bead's link to it

### Requirement: Work in chat shows progress while it looks

While the lookup runs, the "Work in chat" button SHALL keep its label, show a small spinner in
place of its icon, and ignore further taps.

#### Scenario: Spinner during lookup
- **WHEN** the person taps "Work in chat" and the lookup has not finished
- **THEN** the button shows a spinner with the label "Work in chat"
