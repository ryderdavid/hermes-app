# kanban-card-screen Specification

## Purpose
Defines the behavior of the Kanban card detail screen, including how its steer/comment composer stays usable while the on-screen keyboard is open.

## Requirements

### Requirement: Kanban card composer stays above the keyboard
On a Kanban card, the comment / steer field SHALL stay visible above the on-screen keyboard while the owner types in it. The card's content SHALL end at the keyboard's top while the keyboard is open, without an extra gap for the navigation bar, and SHALL return to its normal bottom padding when the keyboard closes.

#### Scenario: Focus the composer
- **WHEN** the owner taps "Steer the worker" (or "Comment") on a card and the keyboard opens
- **THEN** the field and its send button are shown above the keyboard

#### Scenario: Keyboard closes
- **WHEN** the keyboard closes
- **THEN** the card's list has its usual bottom padding again
