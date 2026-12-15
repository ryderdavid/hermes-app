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
