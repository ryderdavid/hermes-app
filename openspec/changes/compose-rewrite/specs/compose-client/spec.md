## ADDED Requirements

### Requirement: Native Compose client
The app SHALL be available as a native Jetpack Compose client that installs beside the
Flutter app, speaks the same gateway protocol, and is built from Material 3 Expressive
components with dynamic colour, the expressive motion scheme and the emphasized type scale.

#### Scenario: Side-by-side install
- **WHEN** the Compose APK is installed on a phone that has the Flutter app
- **THEN** both apps are present and neither replaces the other

#### Scenario: Wallpaper colour
- **WHEN** the colour source is System on Android 12 or later
- **THEN** the Compose client takes its scheme from the wallpaper; otherwise from the chosen seed

### Requirement: Server setup
The client SHALL let a person add, edit and delete gateways (label, address, port, API key and
optional dashboard and desktop-gateway details), verify a gateway before saving it, keep
secrets in Keystore-sealed storage, and reopen the last server at launch.

#### Scenario: Bad key
- **WHEN** the person saves a gateway whose key is refused
- **THEN** the form shows that the key was refused and nothing is saved

#### Scenario: Leave with unsaved edits
- **WHEN** the person changes a gateway's details and goes back without saving
- **THEN** the client asks whether to discard the changes, and keeps editing unless they choose Discard

#### Scenario: Password-protected dashboard
- **WHEN** the dashboard requires a username and password and the sign-in expires
- **THEN** the client signs in again with the saved details and the chat reconnects without the person acting

### Requirement: Chat
The client SHALL stream replies (socket or SSE), show tool activity, reasoning and markdown
with code blocks, show approval, question and secret requests as cards answered only by an
explicit tap, let the person stop a turn, pick a model, attach images and files, and keep a
turn running when the person leaves the chat.

#### Scenario: Leave during a turn
- **WHEN** the person leaves a chat while a reply streams and comes back
- **THEN** the reply has kept streaming and the transcript shows it

#### Scenario: Approval
- **WHEN** the agent asks for approval
- **THEN** a card offers Deny, Approve once, This session and Always (or only Deny and Approve once when the gateway limits it), and nothing is approved without a tap


#### Scenario: Folder outside the chat's project
- **WHEN** the agent asks for a path outside the chat's project (the gateway's `scope_decision`)
- **THEN** the chat shows a project access card with only the choices the gateway allows (Deny, Allow once, bind or switch the chat to that project), and the request is answered when the person taps one instead of expiring

#### Scenario: New chat in a project
- **WHEN** the person starts a chat from a project
- **THEN** the chat is created inside that project, so the agent may work in its folders without asking

#### Scenario: Table in a reply
- **WHEN** a reply contains a markdown table
- **THEN** the table fits the reply's width without sideways scrolling, in a smaller type size, and a long cell shows a few lines with a "…" chip that expands it to its full text and collapses it again

### Requirement: Adaptive layout
The client SHALL use a navigation bar on compact windows and a navigation rail on medium and
expanded windows, and SHALL show the chat list beside the open chat on expanded windows.

#### Scenario: Unfold
- **WHEN** the person unfolds the phone with Chats open
- **THEN** the list and the chat show side by side

### Requirement: Feature parity with the Flutter client
The Compose client SHALL offer every feature of the Flutter client it replaces: agent threads,
project boards, canvas artifacts, A2UI surfaces, Vega-Lite charts, MCP Apps, remote files,
spaces, Gemini routes, turn recovery, encrypted config backup, dictation, read-aloud and the
Flutter settings.

#### Scenario: Backup moves between clients
- **WHEN** a person exports an encrypted config backup from the Flutter client
- **THEN** the Compose client restores its servers and settings from that file with the same passphrase

#### Scenario: Agent UI renders safely
- **WHEN** the agent sends an HTML artifact, A2UI surface or MCP App
- **THEN** it renders inside a sandboxed WebView that cannot read the app's secrets or reach hosts its trust tier forbids
