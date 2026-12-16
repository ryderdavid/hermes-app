## ADDED Requirements

### Requirement: Chat menu header mark keeps its corner clearance
The chat mark in the chat menu's header SHALL keep the same clearance from the details card's rounded top-start corner that it has from the title pill's rounded end, throughout the open and close motion, without moving the header's title or chevron. At the start of the motion the mark SHALL be where it is in the pill.

#### Scenario: Menu open
- **WHEN** the owner opens the chat menu
- **THEN** the mark (spinning while the chat works) sits as far from the card's rounded corner as it sits from the pill's rounded end, not closer

#### Scenario: Morph start
- **WHEN** the menu begins to grow out of the pill
- **THEN** the mark has not moved from where it is in the pill

### Requirement: Chat menu cards match the floating chrome's border and shadow
The chat menu's details and actions cards SHALL use the floating chrome's border and SHALL cast a shadow that looks like the composer's and the header pills' (as tight and as light at the edges), using a lower elevation than the chrome's because the cards are much larger.

#### Scenario: Menu open
- **WHEN** the owner opens the chat menu
- **THEN** its cards' edges and shadows look like the composer's and the header pills', with no wider, greyer shadow and no dark band between the two cards
