## MODIFIED Requirements

### Requirement: Home counts question replies
Home's Needs you section header and the Home navigation badge SHALL show one shared count: the number of items Home lists under Needs you. That is each chat that needs the owner (pending prompt, the gateway's `waiting`, or a reply that ended with a question) counted once, each other chat with a worker question counted once, each dev-loop build offer, and the pending build while it waits on the owner (waiting for Build and install, failed, or installed and waiting for Keep working or Wrap up). The pending build SHALL NOT count while it is building or while a finished build is downloading or handed to the installer; its card still shows. The badge SHALL show on the Home tab from any tab, on the bottom bar and on the navigation rail.

#### Scenario: Home badge
- **WHEN** one chat has a pending approval and another ended with a question
- **THEN** the Home badge shows 2 and both chats appear under Needs you on Home

#### Scenario: Pending build waits for the owner
- **WHEN** the only item is a pending build waiting for Build and install
- **THEN** the Home tab shows a badge of 1, also while the Chats tab is selected, and the Needs you header shows 1

#### Scenario: Pending build is building
- **WHEN** the only item is a pending build that is building
- **THEN** the Home tab shows no badge and the pending build card is still listed under Needs you

#### Scenario: Several sources
- **WHEN** a pending build waits for the owner, a chat ended with a question, and another chat has a worker question
- **THEN** the Home badge and the Needs you header both show 3

#### Scenario: One chat in two sources
- **WHEN** a chat has a pending request and also a worker question
- **THEN** it is listed once and counted once

#### Scenario: Gateway waiting chat
- **WHEN** the gateway reports a chat waiting and this phone holds no request for it
- **THEN** Home lists it under Needs you and it counts toward the badge
