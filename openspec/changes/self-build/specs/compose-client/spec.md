## ADDED Requirements

### Requirement: A leading @Hermes mention files an improvement
The client SHALL treat a message as a self-build request exactly as the gateway does (docs/self-build-protocol.md section 1): after trimming, it starts with `@Hermes` (any case) followed by end of text, whitespace, `,` or `:`; a mention elsewhere and text that opens with a code fence do not count. Sending such a message SHALL NOT start a turn in the chat, SHALL NOT interrupt a running turn, and SHALL work while a turn is running.

#### Scenario: A tagged message while idle
- **WHEN** the person sends "@Hermes the send button is misaligned" in any chat
- **THEN** the message appears in the chat, no reply starts, and a status chip appears under it

#### Scenario: A tagged message while a turn runs
- **WHEN** a turn is running and the person sends a tagged message
- **THEN** the message is sent, the running turn carries on, and the composer's button is Send, not Stop

#### Scenario: A mention that is not a tag
- **WHEN** the person sends "ask @Hermes about it" or "@HermesBot hello"
- **THEN** it is an ordinary message and a turn starts as usual

### Requirement: Tagging takes no ceremony
In the chat composer and the Home composer, typing `@` at the very start of an empty message SHALL offer the mention "Hermes" with a short explanation. Tapping it, or typing at least `@h` and then a space or Enter, SHALL write `@Hermes ` with the cursor after it. The mention SHALL be tinted without changing the field's text or the keyboard's composing state. While the draft is tagged the composer SHALL show one line saying what sending does, SHALL offer "App" and "Gateway" (neither selected means Hermes decides) which write or remove the routing word, and SHALL show a send button with a different icon and colour.

#### Scenario: Picking the mention
- **WHEN** the person types "@" in an empty composer and taps the suggestion
- **THEN** the field holds "@Hermes " and the hint line and the App and Gateway choices appear

#### Scenario: Completing by typing
- **WHEN** the person types "@her" and a space
- **THEN** the field holds "@Hermes "

#### Scenario: Routing
- **WHEN** the draft is "@Hermes it flickers" and the person selects "App", then selects it again
- **THEN** the draft becomes "@Hermes app: it flickers", then "@Hermes it flickers"

#### Scenario: A gateway without self-build
- **WHEN** the connected gateway does not support self-build
- **THEN** no suggestion, tint, hint or chip appears and "@Hermes" is sent as ordinary text

### Requirement: Any message can be reported
A long press on a message in a chat SHALL offer "Report to Hermes…" under that message without preventing text selection. Choosing it SHALL put `@Hermes `, a new line and a quote of the message's first 200 characters in the composer, with the cursor after the mention.

#### Scenario: Reporting a reply
- **WHEN** the person long-presses a reply and taps "Report to Hermes…"
- **THEN** the composer opens with "@Hermes " followed by the quoted reply, ready for what is wrong

### Requirement: One status chip per run, updated in place
Under each tagged message the client SHALL show one chip for the run that message started, drawn from the gateway's run object: a state mark (animated while Hermes is at work), the state in words, the title, the issue id and target, and the live phase text. The chip SHALL change in place as `selfbuild.run` events arrive, whether or not that chat is the event's session. A just-sent tagged message SHALL show a "Sending to Hermes" chip until its run is reported. The gateway's acknowledgement rows for a run whose chip is shown SHALL be left out of that chat, and only those rows.

#### Scenario: Following a run
- **WHEN** a run moves from filing through working, checking and building to ready
- **THEN** the same chip shows each state and phase in turn and ends as "Dev build ready"

#### Scenario: A question
- **WHEN** a run needs input
- **THEN** its chip stands apart in the warning colour, shows the question, and offers the options as buttons; a tap answers it

#### Scenario: A failure
- **WHEN** a run fails
- **THEN** its chip shows the error summary with Retry and Details, and the run stays listed

#### Scenario: A ready app build
- **WHEN** a run is ready with an app build this phone does not have
- **THEN** the chip's main button is Install; progress shows in the chip; afterwards it offers to open Hermes Dev

#### Scenario: Unknown state
- **WHEN** the gateway reports a state this client does not know
- **THEN** the run still shows, as in progress, with its phase text

### Requirement: A run can be reviewed and acted on in one sheet
Tapping a chip SHALL open a review of the run: title, issue id (tap to copy), the chat it came from (tap to open), what changed, the build's version, tag, commit, size and time, a timeline, the request, and the log on demand. It SHALL offer only the actions the gateway lists for the run, plus Install or Open for an app build. On a wide window the review SHALL be a centred dialog; otherwise a bottom sheet.

#### Scenario: Promote
- **WHEN** the person taps "Promote to main…" on a ready run
- **THEN** one confirmation asks "Promote <title> to main?", says it builds a signed release (app) or deploys to the live gateway and restarts it (gateway) and that it can be rolled back, with Promote and Cancel

#### Scenario: Roll back main
- **WHEN** the person asks to roll back the main channel
- **THEN** one confirmation names the version main returns to before anything happens

#### Scenario: Roll back dev
- **WHEN** the person taps "Roll back" for the dev channel
- **THEN** it happens at once, and when the previous dev app build differs from the installed one it is installed

### Requirement: An Improvements page shows channels and every run
When self-build is supported, More SHALL list "Improvements" under Automation with a badge counting runs that wait on the person. The page SHALL show the App and Gateway channels, each with what Main and Dev currently run, what this phone has installed of an app build (Installed, Update or not installed), and a roll back button that names the version it returns to. It SHALL list runs as "Needs you" (needs input, ready), "In progress", and "History" (promoted, failed, stopped, rolled back, with failures marked and retryable). It SHALL refresh on pull, offer "New improvement", and when there are no runs explain the `@Hermes` gesture with "Try it". Home SHALL show runs that need input or are ready, and failures of the last 24 hours.

#### Scenario: Nothing filed yet
- **WHEN** the page opens with no runs
- **THEN** it explains typing "@Hermes" at the start of any message, and "Try it" opens a new chat with the mention in place

#### Scenario: New improvement without a chat
- **WHEN** the person taps "New improvement", writes what is wrong and files it
- **THEN** a run starts through `selfbuild.start` and its review opens

#### Scenario: Offline or read-only
- **WHEN** only the REST list answers (no gateway socket)
- **THEN** the page shows runs and channels, and offers no action that needs the socket

### Requirement: Builds are verified, then installed with as little tapping as Android allows
The client SHALL download a build from `/api/selfbuild/builds/{id}/apk` with the dashboard's authentication, and SHALL install it only if the file's SHA-256 equals the build's and the package inside it is the package the build names; otherwise the file is deleted and the reason shown. It SHALL install through Android's package installer, asking for no confirmation when Android permits (an update of this same app on Android 12 or later), and SHALL show Android's confirmation otherwise. When Android has not been told the app may install apps, the client SHALL say so in one line, send the person to that setting once, and continue the install when they return.

#### Scenario: Checksum mismatch
- **WHEN** the downloaded file's checksum differs from the build's
- **THEN** nothing is installed, the file is deleted, and the chip says the download does not match

#### Scenario: The dev app updates itself
- **WHEN** the dev app installs a newer dev build of itself
- **THEN** the install needs no confirmation where Android allows, and a notification says it updated, with a tap to reopen

#### Scenario: Permission not yet given
- **WHEN** the person taps Install and "Install unknown apps" is off for Hermes
- **THEN** the chip explains, "Allow" opens the setting, and the install goes on when the person comes back

### Requirement: Each state that matters notifies once
With the "Improvements" notification kind on (the default), the client SHALL notify once per run, attempt and state for: ready ("Update ready on dev", Install and Review), failed (the summary, Retry and Details), needs input (the question, up to three answer buttons) and promoted ("Now on main", Roll back, and Install when the main app on the phone is behind). This SHALL hold across restarts and for runs that changed while the app was not running, through a background check about every 15 minutes while the feature is supported. A first sync on a connection SHALL NOT notify for what already exists. While the Improvements page or the run's own chat is in front, the client SHALL show a snackbar instead. Promote and roll back of main SHALL never run from a notification button without the in-app confirmation.

#### Scenario: Ready while the app is closed
- **WHEN** a run becomes ready while the app is not running
- **THEN** within about 15 minutes one "Update ready on dev" notification appears, and never a second one for that state

#### Scenario: Answering from the notification
- **WHEN** a question notification shows two options and the person taps one
- **THEN** the answer is sent and the run carries on, without opening the app

#### Scenario: Looking at it already
- **WHEN** a run becomes ready while its chat is on screen
- **THEN** a snackbar says so and no notification is posted

### Requirement: Dev-channel builds are told apart from main
A debug build made with a dev build number SHALL carry version name `<base>-dev.<n>` and the constant dev version code, and SHALL report its channel, build number and issue id. About SHALL show the channel ("Main", or "Dev build 7 · hc-a1b") and SHALL offer the update when the gateway's current build of this same app differs from the one installed. The dev app SHALL show a small "Dev" mark on Home.

#### Scenario: About on a dev build
- **WHEN** About opens in dev build 7 made for hc-a1b
- **THEN** it reads "Dev build 7 · hc-a1b"

#### Scenario: A newer dev build exists
- **WHEN** the gateway's current dev app build is not the one installed
- **THEN** About offers "Update to <version>" with one button
