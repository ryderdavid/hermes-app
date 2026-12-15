## ADDED Requirements

### Requirement: Autopilot send from a project chat
The app SHALL offer an Autopilot switch in a new project chat whose project has a Kanban board, and when it is on, Send SHALL create a goal-mode Kanban card from the message instead of starting a chat turn.

#### Scenario: Owner sends with Autopilot on
- **WHEN** the owner turns Autopilot on in a new project chat and sends a request
- **THEN** the app creates a card on the project's board with `goal_mode` true, the process skills pinned and the owner's words in the body, and the chat shows a live card with its id, steps, worker-thread link and Stop

#### Scenario: Autopilot not offered
- **WHEN** the chat is not in a project, the project has no board, or the chat already has messages
- **THEN** no Autopilot switch is shown

#### Scenario: Owner sends from the project page's message box
- **WHEN** the owner is on a project's page whose project has its own board, turns Autopilot on in the message box at the bottom and sends
- **THEN** the app opens a new chat in that project and creates the autopilot card from the message instead of sending it as a chat turn; with Autopilot off, or when the project has no board, the message is sent as the new chat's first turn

### Requirement: Chat follows its autopilot card
An autopilot chat SHALL route later owner messages to its card as steer comments, and SHALL show the card's progress until it finishes.

#### Scenario: Owner steers
- **WHEN** the owner types in an autopilot chat while its card runs
- **THEN** the text is posted as a comment on the card and shown in the chat

### Requirement: Needs you when the worker comes back
An autopilot chat SHALL show Needs you, in the chat and in the chat list, when its card offers a test build or blocks with `needs_input`.

#### Scenario: Build ready to test
- **WHEN** the card offers a test build
- **THEN** the chat shows Ready to test with the calls the worker made, Install, and Send back

#### Scenario: Worker asks
- **WHEN** the card blocks with `needs_input`
- **THEN** the chat shows the question and an answer field, and answering posts the comment and unblocks the card
