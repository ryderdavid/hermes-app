# request-cards Specification

## Purpose
How a pending agent request (clarify question, command approval, secret, project scope) is shown and answered on Home and in chat: a neutral card with an amber header mark, the chat's name on Home, and clarify choices as a selectable list that sends only on an explicit tap.

## Requirements

### Requirement: Request cards sit on the neutral card surface
A pending agent request card (question, command approval, secret, project scope) SHALL use the same neutral `surfaceContainer` card as other Home and chat cards. The needs-you state SHALL be shown by a solid amber mark in the card header, not by tinting the whole card.

#### Scenario: Pending question on Home
- **WHEN** a chat waits on a clarify question
- **THEN** its card on Home is a neutral card whose header shows an amber question mark, the title "Hermes has a question" and the chat's name

#### Scenario: Answered
- **WHEN** the request has been answered
- **THEN** the mark turns neutral with a check or block icon and the answer chip is shown

### Requirement: The card names and opens its chat on Home
On Home, each request card SHALL show its chat's name in the header, and tapping the header SHALL open that chat. In the chat itself the header SHALL show only the title.

#### Scenario: Open from Home
- **WHEN** the owner taps a request card's header on Home
- **THEN** the chat that holds the request opens

### Requirement: Clarify choices are a selectable list with an explicit send
A clarify question's choices SHALL be shown as a connected list of full-width rows with a radio button (checkbox for multi-select), the recommended choice tagged "Suggested", and a final "Something else…" row for typed answers. Nothing SHALL be sent until the owner taps Send answer, which SHALL stay disabled until every question has an answer.

#### Scenario: Pick and send
- **WHEN** the owner taps a choice and then Send answer
- **THEN** the gateway receives that choice and the card reads "Answered · <choice>"

#### Scenario: Typed answer
- **WHEN** the owner types in "Something else…" and taps Send answer
- **THEN** the typed text is sent instead of any choice
