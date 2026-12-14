# stock-gateway-client

## ADDED Requirements

### Requirement: The app works with an unmodified gateway
The Android app SHALL connect to, sign in to and chat through a Hermes gateway that has no source
changes. The app SHALL NOT require any gateway behaviour that stock Hermes or an installed plugin
does not provide.

#### Scenario: Password sign-in on the gateway's own Webapp
- **WHEN** the app signs in with a username and password and the gateway sets a session cookie and a sign-in binding cookie
- **THEN** every later request carries both cookies and is accepted

#### Scenario: Session-token sign-in
- **WHEN** a server is saved with a session token and no password
- **THEN** REST calls carry the token, the socket opens with a ticket minted for it, and no login request is made

#### Scenario: A chat turn completes
- **WHEN** the owner sends a message in a new chat on a stock gateway
- **THEN** the message is accepted, the reply streams into the transcript, and the session can be resumed later

### Requirement: Requests carry only what the gateway accepts
The app SHALL send only methods and parameters present in the gateway's published contract, unless
the gateway has announced the feature they belong to. A contract check SHALL exist that compares
the app's requests with the installed gateway's contract and fails on an ungated mismatch.

#### Scenario: Auto-route is on and the gateway has no assist service
- **WHEN** a message is sent and no triage result came from the gateway
- **THEN** the prompt carries no route field

#### Scenario: The contract check finds a fork-only field
- **WHEN** the check runs and an ungated request holds a parameter the gateway would reject
- **THEN** the check fails and names the method and the parameter

### Requirement: Features without a backend are hidden
The app SHALL show a feature only when the connected gateway offers its backend. A missing backend
SHALL NOT produce an error screen, a failed send or a retry loop.

#### Scenario: A stock gateway without self-build or assist
- **WHEN** the app connects to a gateway that offers neither
- **THEN** self-build, scope-decision and assist entry points are absent, and chat is unaffected

#### Scenario: A backend disappears mid-session
- **WHEN** a call for an optional feature answers "unknown method"
- **THEN** the app turns that feature off for this server and shows no error to the owner

### Requirement: Board and runs come from the stock Kanban plugin
The app SHALL read projects, boards, cards, runs and their live updates from the gateway's Kanban
plugin API, and SHALL create cards, comment on them and stop runs through it.

#### Scenario: A worker is running
- **WHEN** a Kanban worker is working on a card
- **THEN** the board shows the card as in progress and its log updates without a manual refresh

#### Scenario: Steering a run
- **WHEN** the owner comments on a running card from the app
- **THEN** the comment is posted through the Kanban API and reaches the worker

### Requirement: Cards show their bead
When the bridge plugin is installed, the app SHALL show, for each Kanban card created from a bead,
that bead's id and state. Beads SHALL remain the source of truth for tasks: a completed card closes
its bead, and a blocked card records the reason on it.

#### Scenario: A card completes
- **WHEN** a worker completes a card that came from a bead
- **THEN** the bead is closed with the worker's summary, and the app shows it closed

#### Scenario: The bridge is not installed
- **WHEN** the gateway has no bridge plugin
- **THEN** the board works and shows no bead information

### Requirement: Notifications arrive through the stock mobile connector
The app SHALL receive push notifications that originate from the stock mobile connector plugin,
delivered by a relay outside Hermes to the app's own Firebase project.

#### Scenario: A reply finishes while the app is in the background
- **WHEN** a turn completes on the gateway
- **THEN** the phone shows a notification that opens that chat

#### Scenario: The relay is down
- **WHEN** the relay cannot be reached
- **THEN** the gateway and the turn are unaffected

### Requirement: Hermes stays unmodified
Work under this change SHALL NOT edit files inside the Hermes install. Additions SHALL be
configuration, plugins, hooks, skills, or programs outside Hermes, and removing them SHALL leave
the Kanban board, the Beads store and the OpenSpec folders intact.

#### Scenario: The install is checked after the work
- **WHEN** `git status` is run in `~/.hermes/hermes-agent`
- **THEN** it reports no modified tracked files and the upstream remote only

#### Scenario: Our bridge plugin is removed
- **WHEN** the bridge plugin's folder is deleted and the gateway restarted
- **THEN** the gateway starts, and existing cards, beads and specs are unchanged

### Requirement: Self-build is replaced by a small development loop
The app SHALL NOT offer the fork's self-build system. In its place, the owner SHALL be able to
describe a wanted change from the app, and a development loop SHALL carry it out through stock
Kanban cards and workers. The loop SHALL NOT build, patch or deploy Hermes itself.

#### Scenario: The fork's self-build is gone
- **WHEN** the app is connected to any gateway
- **THEN** no self-build screen, setting or request exists in the app

#### Scenario: A request is started from the app
- **WHEN** the owner describes a change in the app's development entry point
- **THEN** a Kanban card is created for it and the owner sees the card's progress in the app

### Requirement: The loop picks the lightest target and says why
For each request the loop SHALL choose where the change belongs: a skill when instructions and
existing tools are enough; an extension (plugin) when new tools, hooks, routes or stored data are
needed; the Android app when the change needs the phone's screen or the device. It SHALL prefer
the lightest that does the job, and SHALL tell the owner its choice and reason before work starts.
A request that needs more than one target SHALL become linked cards.

#### Scenario: A request that instructions can satisfy
- **WHEN** the owner asks for behaviour that existing tools can already perform
- **THEN** the loop chooses a skill, states why, and creates one skill card

#### Scenario: A request that needs a new tool and a new screen
- **WHEN** the owner asks for something that needs a new gateway tool and a new app screen
- **THEN** the loop creates an extension card and an app card, linked, and states why

#### Scenario: The owner redirects the choice
- **WHEN** the owner answers the stated choice with a different target
- **THEN** the loop uses the owner's target

### Requirement: Each target has checks, an install step and a way back
A skill change SHALL be checked by loading the skill and by an agent run that uses it, then
installed. An extension change SHALL be made in the plugin's own repository, pass that
repository's checks, and then be installed into the running gateway. An app change SHALL pass the
app's checks, be signed with `apk-sign`, be tagged, and be offered as a build. Every change SHALL
keep the last working version, and a change that fails its checks or fails to load SHALL be rolled
back to it.

#### Scenario: A plugin change breaks loading
- **WHEN** a changed plugin fails to load in the gateway
- **THEN** the previous version is restored, the gateway runs with it, and the card is marked blocked with the reason

#### Scenario: A skill change passes
- **WHEN** a new skill loads and an agent run using it does the task
- **THEN** the skill is installed, the card completes and its bead closes

#### Scenario: An app change passes
- **WHEN** an app change passes the app's checks
- **THEN** a signed, tagged build is offered, and the previous build remains available

### Requirement: The owner approves builds for the owner's phone
A build SHALL NOT be installed on the owner's own phone without the owner's approval in the app.
The approval card SHALL name the version, the commit and what changed. Test devices SHALL NOT
require approval.

#### Scenario: A build is offered
- **WHEN** an app build is ready for the owner's phone
- **THEN** the app shows an approval card with version, commit and a summary of changes

#### Scenario: The owner refuses
- **WHEN** the owner refuses the card
- **THEN** the build is not installed and the card records the refusal

#### Scenario: A test device
- **WHEN** a build is installed on the test phone
- **THEN** no approval is asked
