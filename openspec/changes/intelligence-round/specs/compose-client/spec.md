## ADDED Requirements

### Requirement: Auto-route judges a message before it is sent
With auto-route on and a gateway that offers `assist.triage`, the client SHALL ask for a verdict before sending a message and SHALL send the turn with the route the verdict names. When the verdict is missing, late (over 3.2 s) or malformed, the turn SHALL go to the chat's own model. Steering a running turn, and a send the person asked to repeat on the main model, SHALL NOT be judged.

#### Scenario: An easy ask
- **WHEN** auto-route is on and the judge returns `quick` for a message
- **THEN** the message is sent with `route: "quick"` and the chat's model does not change

#### Scenario: The judge is slow
- **WHEN** the verdict does not arrive in time
- **THEN** the message is sent on the chat's own model with no error shown

#### Scenario: A gateway without assist
- **WHEN** the gateway answers -32601 to `assist.settings.get`
- **THEN** no message is judged and the auto-route control is not shown

### Requirement: A routed reply says who answered
A reply whose turn ran on another model SHALL show which model answered and offer one action that asks the same question again on the chat's own model without judging it. The line SHALL survive reopening the chat. The person MAY turn the line off.

#### Scenario: Asking the main model instead
- **WHEN** the person taps "Ask <main model>" under a routed reply
- **THEN** the question that reply answered is sent again on the chat's own model

### Requirement: A changed topic is offered a branch, or moved to one
The client SHALL apply the drift rules to each judged message: no offer in a chat's first four messages or for a one-line aside; none within six messages of a declined offer; none after two declines. In Suggest mode a qualifying message SHALL be answered in place with a branch offer under it. In Automatic mode a message the judge calls a new topic at 0.92 confidence or more (0.85 on the second off-topic message in a row) SHALL be moved to a new chat; anything less sure gets the offer. A tangent SHALL never be moved without asking.

#### Scenario: Suggest mode
- **WHEN** the mode is Suggest and a message is judged a new topic at 0.9
- **THEN** the message is answered in this chat and "New topic? Branch it" appears under it

#### Scenario: Automatic mode, sure
- **WHEN** the mode is Automatic and a message is judged a new topic at 0.95
- **THEN** a new chat opens holding that message, linked to the parent, and the message is removed from the parent

#### Scenario: Declined twice
- **WHEN** the person has dismissed two offers in a chat
- **THEN** that chat shows no more offers and makes no automatic branches

### Requirement: An automatic branch is announced and can be undone
A chat made by auto-branch SHALL show where it came from and that it was started for the person, and while it holds only the message that started it SHALL offer Undo. Undo SHALL forget the link, send the message in the parent on the parent's own model without judging it, and return to the parent.

#### Scenario: Undo
- **WHEN** the person taps Undo in a freshly auto-branched chat
- **THEN** the parent chat is shown with the message being answered there, and the parent makes no new offer for six messages

### Requirement: The branch map shows a chat's family
From a chat that has a parent or branches, the client SHALL offer a map of the family: one row per chat on a vertical rail, with its title, the words that started it, whether the app or the person made it, and whether it was merged back. Selecting a row SHALL open that chat. The current chat SHALL be marked.

#### Scenario: Opening a sibling
- **WHEN** the person taps another branch in the map
- **THEN** that chat opens

### Requirement: Rounds worth keeping offer notes for the wiki
When capture is not Off and a finished round has a reply of 600 characters or more, or used tools with a reply of 200 or more, the client SHALL ask the gateway for notes and, when there are any, show one folded card. In Suggest mode one action SHALL save every listed note; a note MAY be dropped first. In Automatic mode the notes SHALL be saved at once and the card SHALL show what was saved. A failed save SHALL say so on the card with Retry.

#### Scenario: Save all
- **WHEN** the card lists two notes and the person taps Save
- **THEN** both are written to the wiki and the card reads "Saved to your wiki"

#### Scenario: A short round
- **WHEN** a round's reply is two sentences and used no tools
- **THEN** no card is shown and the gateway is not asked

### Requirement: Eagerness to enrich is a five-step setting
Settings > Intelligence SHALL offer a five-step control (Plain, Reserved, Balanced, Eager, Showcase) that names each step and says what it does, and SHALL store the choice on the gateway as `enrich.eagerness` 0 to 4. A refused change SHALL be reported and the control SHALL return to the stored value.

#### Scenario: Turning it down
- **WHEN** the person moves the control to Plain
- **THEN** the gateway stores 0 and the description reads that cards appear only when asked for

### Requirement: Mind maps are an editable tree stored as Markdown
The client SHALL list, open, create, rename and delete mind maps kept as Markdown nested lists in the gateway's notes folder, draw one as a tidy tree that pans and zooms, and let the person add a child or sibling, edit, move, fold and delete a node, with undo and redo. An outline view of the same map SHALL be one action away. A save that finds the note changed elsewhere SHALL keep the person's edits and say so. "Expand" on a node SHALL show suggested children as ghost nodes that are added only when accepted.

#### Scenario: Adding a child
- **WHEN** a node is selected and the person taps its "+" handle
- **THEN** a child appears in edit mode with the keyboard open, and the map saves after typing stops

#### Scenario: Changed elsewhere
- **WHEN** a save is refused because the note changed on another device
- **THEN** the map keeps the local edits and offers to reload or overwrite

### Requirement: Google AI Ultra is a Gemini route
When the gateway reports `google_ai_ultra`, the Gemini screen SHALL show it as a subscription route: whether the plugin is installed, the signed-in account, the models with their thinking levels, when the sign-in lapses, a paused state with the time it lifts, and the pilot's end date. Sign-in SHALL open Google's page in the browser and complete through the gateway; no token is ever shown or stored on the phone.

#### Scenario: Allowance used up
- **WHEN** the gateway reports `paused_until`
- **THEN** the route reads paused until that time and no other model is switched in silently
