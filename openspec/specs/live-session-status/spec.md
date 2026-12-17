# live-session-status Specification

## Purpose
The app shows a chat as working (animated mark, solid Live pill) or waiting on the owner wherever its turn runs, from its own chats merged with the gateway's live session status, and never marks an idle chat as Live.

## Requirements

### Requirement: Working chats animate wherever the turn runs
The app SHALL show a chat as working (animated mark, solid Live pill) whenever the gateway reports its session working or starting, or this app is running a turn in it.

#### Scenario: Turn started from another client
- **WHEN** a turn runs in a chat from the CLI and `session.active_list` reports it `working`
- **THEN** its Chats row shows the animated mark and the solid Live pill

#### Scenario: Chat started in the app
- **WHEN** a chat started from a draft in this app is running a turn
- **THEN** its Chats row shows the animated mark, though its controller key is not its session id

### Requirement: Idle chats are not Live
When the gateway reports live session status, the app SHALL NOT show Live for a chat the gateway reports idle or does not list.

#### Scenario: Recently active but idle
- **WHEN** a chat had activity three minutes ago and the gateway reports it idle
- **THEN** its row shows only its time, with no Live pill

#### Scenario: Waiting on the owner
- **WHEN** the gateway reports a chat `waiting`
- **THEN** its row shows the Needs you state

#### Scenario: Gateway without live status
- **WHEN** `session.active_list` fails
- **THEN** the row falls back to the five-minute activity rule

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
