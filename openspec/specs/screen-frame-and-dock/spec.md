# screen-frame-and-dock Specification

## Purpose
Every screen shares one frame and one bottom edge: a single bottom fade with one curve, a shell-owned dock (fade, chat box or action button, tab bar) on every route that shows it, pushed pages that run edge to edge, and list end gaps measured from the dock instead of guessed per screen.

## Requirements

### Requirement: One bottom fade on every screen
Every screen whose content scrolls SHALL show exactly one bottom fade, drawn by the shared bottom fade component, so content dissolves into the surface colour before it reaches the bottom chrome or the system navigation area. No route SHALL be exempt.

#### Scenario: Home under the tab bar
- **GIVEN** a phone showing Home with the tab bar
- **WHEN** the list is scrolled so a card crosses the top of the dock
- **THEN** the card fades into the surface colour rather than ending in a straight line at the tab bar

#### Scenario: Pushed page without a tab bar
- **GIVEN** a pushed page such as Settings on a phone
- **WHEN** its list is scrolled
- **THEN** rows continue to the bottom of the window and fade behind the system navigation area

#### Scenario: Tab on a rail layout
- **GIVEN** a window at medium width or wider, where the tabs are on a rail
- **WHEN** a tab's list is scrolled
- **THEN** it fades behind the system navigation area

#### Scenario: Screen with its own chat box
- **GIVEN** a chat or a live worker thread
- **WHEN** the transcript is scrolled
- **THEN** it fades behind the chat box using the same component and curve as the tabs

### Requirement: The shell owns the dock and its launcher
The shell SHALL decide, from the current route alone, what the bottom dock holds (chat box, action button, tab bar) and SHALL draw it. Screens SHALL NOT hide or re-create dock content based on whether the shell shows a dock.

#### Scenario: Home has the chat box
- **GIVEN** a phone on the Home tab with the keyboard closed
- **THEN** a folded chat box sits above the tab bar, the same component and position as on Chats

#### Scenario: Starting a chat from Home
- **GIVEN** the folded chat box on Home
- **WHEN** it is tapped, text is typed and Send is tapped
- **THEN** a new chat opens and sends that text, with visual mode applied when it is on

#### Scenario: Drafts do not cross routes
- **GIVEN** text typed into the chat box on Chats and not sent
- **WHEN** the owner opens Home or a project page
- **THEN** that page's chat box does not contain the Chats text

#### Scenario: Home composer setting is gone
- **WHEN** Settings > Appearance is opened
- **THEN** there is no "Home composer" choice

### Requirement: Content clears the bottom chrome by measured size
List and scroll content SHALL end clear of whatever is drawn over the bottom of its screen, using the measured height of the dock and any action button plus one shared end gap. Screens SHALL NOT pass guessed bottom paddings for this purpose.

#### Scenario: Last item on a tab
- **GIVEN** any tab scrolled to the end
- **THEN** the last item's bottom edge is above the top of the dock

#### Scenario: Pushed page that keeps the tab bar
- **GIVEN** a project page or project board on a phone, scrolled to the end
- **THEN** the last item is above the top of the dock, including when the chat box is unfolded or tab labels are on

#### Scenario: Screen with an action button
- **GIVEN** a list screen with a floating action button, scrolled to the end
- **THEN** the last item is not covered by the button

#### Scenario: Same end gap everywhere
- **GIVEN** two list screens with no action button, each scrolled to the end
- **THEN** the gap between the last item and the bottom chrome is the same on both

### Requirement: Insets are applied once
The screen frame SHALL apply the keyboard and system navigation insets, and each SHALL be applied exactly once to any piece of content.

#### Scenario: Field above the keyboard
- **GIVEN** a form screen with a focused text field
- **WHEN** the keyboard is open
- **THEN** the field is visible and no empty strip the height of the system navigation area separates the content from the keyboard

#### Scenario: Bottom input bar
- **GIVEN** the Thread screen's reply bar or the file preview's action row with the keyboard closed
- **THEN** it sits directly above the system navigation area, not one navigation-area height higher
