## ADDED Requirements

### Requirement: A paused lost turn is shown as paused, not working
When the gateway holds a chat's lost turn as `unknown` (a turn that did not finish across a restart, paused with `unknown_execution`), the app SHALL show the chat as paused: no working line or timer, and a card saying the last turn's outcome is unknown and how many messages are held, with Discard and New chat actions.

#### Scenario: Opening a paused chat
- **WHEN** the chat binds or reconnects and the `session.resume` snapshot's `pending` holds a row with `status` `unknown`
- **THEN** the chat stops its turn, shows the paused card with the number of `queued` rows held behind it, and shows no working line
- **AND** when the owner was at the end of the chat, the list scrolls so the card is in view

#### Scenario: Sending into a paused chat
- **WHEN** the owner sends a message, no turn starts within a few seconds, and the snapshot then read shows an `unknown` row
- **THEN** the working line is replaced by the paused card, which counts the new message as held

#### Scenario: Discard
- **WHEN** the owner taps Discard on the paused card
- **THEN** the app calls `prompt.resolve_unknown` with the lost row's `admission_id` and `execution_generation`, the card goes away, and when messages were held the chat shows working until their turn ends

#### Scenario: New chat
- **WHEN** the owner taps New chat on the paused card
- **THEN** a fresh chat opens in the same project, and the paused chat keeps its held messages

### Requirement: Paused chats are not working
The app SHALL NOT count a chat it knows is paused as working, even when the gateway's `session.active_list` reports it `starting` or `working`.

#### Scenario: Paused chat with held input
- **WHEN** a chat open in the app is paused and `session.active_list` reports it `starting`
- **THEN** its Chats row shows no Live pill or animated mark, and Home's Running list does not list it
