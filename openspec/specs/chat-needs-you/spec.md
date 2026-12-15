# chat-needs-you Specification

## Purpose
The app shows every chat that is waiting on the owner as Needs you: unanswered clarify/approval prompts, the gateway's `waiting` state, and finished agent replies that end with a question (tracked server-side by the owner's needs-you plugin). The owner can filter the Chats list to those chats, see the question asked, and clear one by replying or with Mark as handled.

## Requirements

### Requirement: A finished reply that ends with a question needs the owner
The app SHALL show a chat in the Needs you state when the needs-you plugin reports that the chat's last completed agent reply ends with a question, in addition to pending clarify/approval requests and the gateway `waiting` status.

#### Scenario: Reply ends with a question
- **WHEN** a turn completes and its final reply's last sentence, ignoring trailing whitespace, markdown emphasis and a trailing fenced code block, ends with `?`
- **THEN** the chat's row shows the solid amber mark and the tonal Needs you pill instead of an idle mark

#### Scenario: Question mid-reply only
- **WHEN** a completed reply asks a question in an earlier paragraph but ends with a statement
- **THEN** the chat is not flagged

#### Scenario: Turn from another surface
- **WHEN** a turn run from the CLI, Telegram, cron or a Kanban worker ends with a question while the app is closed
- **THEN** the next time the Chats list loads, that chat shows Needs you

#### Scenario: Interrupted or failed turn
- **WHEN** a turn is interrupted or fails
- **THEN** its partial reply does not flag the chat

#### Scenario: Plugin not installed
- **WHEN** the server has no needs-you plugin
- **THEN** the app shows Needs you only for pending requests and gateway `waiting`, with no error

### Requirement: Needs you clears on reply or when marked handled
A question-reply flag SHALL clear when a new turn starts in that chat or when the owner marks the chat handled; opening the chat SHALL NOT clear it.

#### Scenario: Owner answers
- **WHEN** the owner sends a message in a flagged chat
- **THEN** the flag clears and the row leaves the Needs you filter

#### Scenario: Mark as handled
- **WHEN** the owner long-presses a flagged row and picks Mark as handled
- **THEN** the flag clears at once in the list and on the server

#### Scenario: Opening is not answering
- **WHEN** the owner opens a flagged chat and goes back without sending
- **THEN** the row still shows Needs you

### Requirement: The Chats list filters on Needs you
The Chats filter row SHALL offer a Needs you filter chip after All, showing the number of chats waiting on the owner, and selecting it SHALL list only those chats.

#### Scenario: Filter selected
- **WHEN** the owner taps the Needs you chip
- **THEN** only chats in the Needs you state are listed, grouped by day, and each row's second line shows the question asked (or the pending prompt) instead of the first message

#### Scenario: Waiting chat not yet paged in
- **WHEN** a flagged chat is older than the loaded pages of the All list
- **THEN** it still appears under the Needs you filter

#### Scenario: Nothing waiting
- **WHEN** the Needs you chip is selected and no chat needs the owner
- **THEN** the list shows the "Nothing needs you" empty state

#### Scenario: Count
- **WHEN** three chats need the owner
- **THEN** the chip shows an amber count of 3 with content description "Needs you, 3"

### Requirement: Home counts question replies
Home's Needs you section and the Home navigation badge SHALL include chats flagged by a question reply.

#### Scenario: Home badge
- **WHEN** one chat has a pending approval and another ended with a question
- **THEN** the Home badge shows 2 and both chats appear under Needs you on Home

### Requirement: Question replies notify on the Needs you channel
A reply push whose text ends with a question SHALL post on the Needs you notification channel instead of Replies.

#### Scenario: Question reply push
- **WHEN** a `reply` push arrives whose body ends with a question
- **THEN** it posts on the Needs you channel and opens the chat when tapped

#### Scenario: Hidden content
- **WHEN** the push carries no readable body
- **THEN** it stays on the Replies channel
