## ADDED Requirements

### Requirement: Archive a chat with Undo
The chat menu SHALL offer Archive above Delete. Archiving SHALL happen without a confirmation dialog and SHALL show a snackbar with Undo, which restores the chat.

#### Scenario: Owner archives a chat
- **WHEN** the owner chooses Archive on a chat
- **THEN** the chat leaves the list, is archived on the server, and a snackbar offers Undo

#### Scenario: Owner undoes
- **WHEN** the owner taps Undo on that snackbar
- **THEN** the chat is unarchived and shows in the list again

### Requirement: Clean up idle project chats
The project page SHALL offer a Clean up action. It SHALL preview how many of the listed chats have been idle for more than 14 days, and SHALL archive them in bulk on confirmation. Pinned chats, running chats and chats with no known activity time SHALL be skipped.

#### Scenario: Preview and archive
- **WHEN** the owner chooses Clean up on a project
- **THEN** a dialog asks "Archive N chats idle more than 14 days?", and confirming archives those N chats and offers Undo

#### Scenario: Nothing to clean
- **WHEN** no listed chat qualifies
- **THEN** the dialog says so and archives nothing

### Requirement: Archived chats of a project
The project's chat section SHALL offer an Archived filter chip that lists the project's archived chats, each with a Restore action. The normal project list SHALL never show archived chats.

#### Scenario: Restore
- **WHEN** the owner selects Archived and restores a chat
- **THEN** the chat is unarchived and leaves the archived list

### Requirement: Automated chats hidden by default
The project chat list SHALL hide chats whose session source is `kanban`, `oneshot` or `cron`, unless the owner turns on Show automated.

#### Scenario: Default list
- **WHEN** the owner opens a project
- **THEN** worker and one-shot chats are not listed

#### Scenario: Show automated
- **WHEN** the owner turns on Show automated
- **THEN** the project's automated chats are listed alongside the others
