## ADDED Requirements

### Requirement: Queue a branch requested while the chat is busy
The app SHALL let the owner branch from the last finished reply while the chat is working, SHALL pin that reply, and SHALL send the branch cut through the pinned reply once the chat is idle.

#### Scenario: Idle chat branches at once
- **WHEN** the owner taps Branch on a reply while the chat is idle
- **THEN** the app sends the branch immediately, as before

#### Scenario: Busy chat queues the branch
- **WHEN** the owner taps Branch on the last finished reply while a turn is running
- **THEN** the reply shows "Branches when this turn finishes" with a Cancel action, and no branch request is sent yet

#### Scenario: The turn finishes
- **WHEN** a branch is pending and the chat becomes idle
- **THEN** the app sends the branch through the pinned reply's stored row, and opens the new chat, which holds history only through that reply

#### Scenario: The owner cancels
- **WHEN** the owner taps Cancel on a pending branch
- **THEN** nothing is sent when the turn finishes

### Requirement: Retry a refused queued branch once
The app SHALL retry a queued branch the gateway refused once, on the next idle, and SHALL show the error if the retry is refused too.

#### Scenario: Refused then accepted
- **WHEN** the gateway refuses the queued branch and accepts the retry
- **THEN** the new chat opens

#### Scenario: Refused twice
- **WHEN** the gateway refuses the queued branch and its retry
- **THEN** the pending state clears and the app shows the gateway's error
