## ADDED Requirements

### Requirement: Project page shows its chats above an always-visible board
The project page SHALL show the project's chats first and the project's Beads board below them, without a tap to open the board. The chat list SHALL show the newest chats and let the user expand it to all of them. The board section SHALL show its own loading, unavailable, no-Beads and error states inline, and a board failure SHALL NOT hide the chats.

#### Scenario: Opening a project with chats and a board
- **WHEN** the user opens a project that has chats and a Beads folder
- **THEN** the newest chats appear at the top and the board's columns and issue cards appear below them on the same page

#### Scenario: Many chats
- **WHEN** the project has more chats than the page shows at first
- **THEN** a "Show all" control expands the chat list in place, and the board stays below it

#### Scenario: Project without Beads
- **WHEN** the project's folder has no Beads
- **THEN** the board section says so in place, and the chats above still work

#### Scenario: Board cannot be read
- **WHEN** reading the board fails
- **THEN** the board section shows the error with Retry, and the chats above still work

### Requirement: Server menu is a single menu
The server menu SHALL show the servers and the server actions in one menu container, with a divider between them.

#### Scenario: Opening the server menu
- **WHEN** the user opens the server menu
- **THEN** the servers and the Manage servers and Settings actions appear in one menu surface, separated by a divider, not as separate floating panels
