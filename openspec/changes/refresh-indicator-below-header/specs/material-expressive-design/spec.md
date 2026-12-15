## ADDED Requirements

### Requirement: Pull-to-refresh indicator clears the floating header
A pull-to-refresh indicator on a screen whose content scrolls under the floating header SHALL emerge from below the header and rest, while pulled fully and while refreshing, entirely below the header's top-edge fade.

#### Scenario: Refreshing a top-level tab
- **GIVEN** a top-level tab (Chats, Projects, Artifacts) under the floating header
- **WHEN** the list is pulled to refresh and is refreshing
- **THEN** the loading indicator's top edge is at or below the bottom of the top-edge fade

#### Scenario: Refreshing a pushed screen
- **GIVEN** a pushed screen with a floating header whose list uses the shared loading content
- **WHEN** it is refreshing
- **THEN** the loading indicator's top edge is at or below the bottom of the top-edge fade

#### Scenario: No floating header
- **GIVEN** a refreshable list not under a floating header (header inset 0), or one whose box already starts below the header
- **WHEN** it is refreshing
- **THEN** the indicator is placed at the top of its box with no extra offset
