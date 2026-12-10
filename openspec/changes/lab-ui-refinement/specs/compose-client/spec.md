## ADDED Requirements

### Requirement: Extension packs add starters, reply actions and link rules without code
The app SHALL read extension packs as JSON manifests that declare starters, reply actions, link rules and variables, and SHALL NOT execute any code from a pack. A pack SHALL be rejected when it exceeds 64 KB, breaks the declared limits, or names a link scheme other than `https`, `http` or `obsidian`. Packs SHALL be switched on and off, read in full, imported from a file and shared from More > Extensions. Only the Thinking tools pack SHALL be on by default.

#### Scenario: Turning on a pack
- **WHEN** the person turns on the Beads pack in More > Extensions
- **THEN** its starters appear in the starters sheet, its reply action appears under More on a reply, and issue ids in replies become links

#### Scenario: Importing a pack with a forbidden link
- **WHEN** the person imports a pack whose link rule targets `intent:` or `javascript:`
- **THEN** the import is refused with a plain reason and nothing is stored

#### Scenario: Setting a pack up once
- **WHEN** the person sets the Obsidian pack's vault name
- **THEN** every `[[wikilink]]` in a reply opens that note in that vault, and the starters use the folder they set

### Requirement: Starters open from the composer, the empty chat and Home
A starter SHALL show a short form when it has fields, and SHALL offer Send and Edit first. Starters that only make sense mid-chat SHALL NOT be offered on an empty chat or on Home.

#### Scenario: Sending a starter from Home
- **WHEN** the person taps Brainstorm on Home, fills the topic and taps Send
- **THEN** a new chat opens and the prompt is sent once, also after the app is restored from the background

### Requirement: A reply can be branched, and a follow-up can be asked in a branch
Each finished reply SHALL offer Branch. A branch SHALL record its parent, the parent SHALL list its branches, and a reply action marked for a branch SHALL open the branch and send its prompt there after the chat has connected.

#### Scenario: Exploring an idea without derailing the chat
- **WHEN** the person picks "Explore in a branch" on a reply
- **THEN** a branch opens from that reply, the follow-up is sent in it, and the original chat is unchanged

### Requirement: Home shows what needs the person, what is running and how to start
Home SHALL list, in this order: requests waiting for the person, with the chat's own request cards answerable in place, and chats where a worker has a question; chats with a turn or workers running, with status, elapsed time and a workers summary; starter tiles; recent chats.

#### Scenario: Approving from Home
- **WHEN** a running chat asks to run a command
- **THEN** the approval card shows on Home under Needs you, and answering it there continues the run without opening the chat

#### Scenario: A worker outlives its turn
- **WHEN** a chat's reply has finished but one of its workers still runs or asks a question
- **THEN** Home lists that chat under Running, and under Needs you when it asks

### Requirement: The Home composer starts a chat on a chosen model
The chat composer SHALL sit at the bottom of Home as the launcher: text sent from it opens a new chat and sends it. Its model picker SHALL choose the model for the next chat started from Home, whether a starter sends at once or opens with Edit first; the model SHALL be set before the first message, and Home SHALL return to the gateway default afterwards.

#### Scenario: Picking a model before starting
- **WHEN** the person picks a model in the Home composer and sends a message
- **THEN** the new chat opens on that model, its first reply comes from it, and the Home composer shows the default model again

### Requirement: Wide windows separate, mark and can hide the list
On an expanded window the chat pane SHALL be separated from the list by a hairline, the row of the chat open beside the list SHALL use the selection tone, and the chat header SHALL offer Focus on this chat and Show the list.

#### Scenario: Focusing a chat on the unfolded Fold
- **WHEN** the person taps Focus on this chat
- **THEN** the chat takes the whole window, and Show the list brings the list back with that chat's row marked

### Requirement: "Needs you" has one tone
Requests waiting for the person SHALL use the theme's amber warning tone on Home, in the chat, in the workers bar and in lists, and SHALL NOT use the error or selection roles.

#### Scenario: Seeing an approval
- **WHEN** an approval is pending
- **THEN** its card and its count read in the same amber tone wherever they appear

### Requirement: Reply actions are Copy, Branch, Read aloud, Share and More
A finished reply SHALL offer exactly these actions in this order; More SHALL list the reply actions of the packs in force and say which ones open a branch.

#### Scenario: A pack's follow-up
- **WHEN** the OpenSpec pack is on and the person opens More on a reply
- **THEN** "Make it a spec change" is listed and sends its prompt about that reply

### Requirement: Cards keep their state while streaming, scrolling and revising
Values a person enters in a card SHALL survive scrolling and card revisions. A card that is still streaming SHALL hold its height and take no input.

#### Scenario: Scrolling away from a half-filled card
- **WHEN** the person types into a card's field, scrolls it out of view and back
- **THEN** the typed value is still there

### Requirement: Charts draw data honestly
Charts SHALL draw ranges, forecast bands and a source line when given, label illustrative data, and fall back to a table for kinds the app does not draw.

#### Scenario: A chart with a forecast
- **WHEN** a card's chart carries a forecast with a range
- **THEN** the forecast is dashed with a band, and the caption says where the data comes from or that the source is not stated

### Requirement: Diagrams stay put, step through frames and degrade to a list
A diagram SHALL keep node positions across revisions and offer Tidy up; a diagram or sequence with frames SHALL offer a stepper; a diagram over 40 nodes SHALL be listed with its links.

#### Scenario: A diagram grows
- **WHEN** a revision adds nodes to a diagram
- **THEN** the existing nodes do not move, and Tidy up lays the whole diagram out again

### Requirement: Tables sort by column
A table SHALL sort by a tapped column heading: up, down, then the original order.

#### Scenario: Sorting a table
- **WHEN** the person taps the p95 heading
- **THEN** rows sort ascending by value with blanks last, an arrow shows beside the heading, and a screen reader hears the new order

### Requirement: The inline HTML preview is shown, not operated
An HTML artifact in a reply SHALL preview inline without taking touches; tapping it SHALL open the full view. A preview that scrolls back into view SHALL show without downloading again.

#### Scenario: Scrolling past a preview
- **WHEN** the person drags the transcript with a finger on the preview
- **THEN** the transcript scrolls, and a tap opens the page full screen

### Requirement: Long user messages fold
A user message longer than six lines SHALL fold with Show all, so a starter's long prompt does not fill the screen.

#### Scenario: A sent starter
- **WHEN** a starter sends a twelve-line prompt
- **THEN** the bubble shows six lines and Show all

### Requirement: Pages pan sideways between screens
Opening a page SHALL slide it in from the trailing edge over the page beneath, which moves a third of the way. Going back, by the Back button or the back swipe, SHALL slide the page out to the trailing edge, still on top, uncovering the page beneath; the back swipe SHALL follow the finger. Pages SHALL NOT shrink into a card on back.

#### Scenario: Swiping back from a settings page
- **WHEN** the person starts a back swipe on Extensions and holds it halfway
- **THEN** Extensions has moved halfway to the right and More shows beneath it at full size, and releasing completes the pan
