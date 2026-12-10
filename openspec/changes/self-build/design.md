# Design: self-build in the app

## Context

The gateway does the work (files the issue, runs the agent, builds, publishes to dev). The
app is the owner's remote control. Its three jobs: start a run with no ceremony, show one
honest status, and put the next action one tap away. Everything shown comes from the
gateway's run and channel objects; the app invents no state of its own.

## Patterns adopted, and where they come from

1. **An explicit leading mention, picked from autocomplete.** The tag is `@Hermes` at the
   very start of a message and nowhere else, so ordinary talk about Hermes never files an
   issue by accident. Chat tools that host agents (Slack, Linear, GitHub) all start agent work
   from an explicit mention chosen from a suggestion list. The app parses the tag exactly as
   the gateway does (`SelfBuildTag`, protocol section 1), and tests pin the edge cases.
2. **One status object per run, with a small fixed set of states.** A run has one chip that
   changes in place; it is never a stream of messages. The states are the protocol's eleven,
   shown as six looks: at work, asking, ready, on main, failed, quiet (stopped, rolled back).
   "Needs input" looks different from everything else, so a run that waits on the person is
   never mistaken for one still at work. This follows Linear's agent interaction guidelines
   (an agent session has a small set of states, and "awaiting input" is its own state).
3. **Acknowledge within seconds.** The same guidelines ask an agent to show it has seen the
   request at once. A tagged message gets a "Sending to Hermes" chip the moment it is sent,
   replaced by the run's chip when the first `selfbuild.run` event arrives.
4. **Completion carries its actions.** The "ready" chip and notification hold Install and
   Review; "failed" holds Retry and Details; a question holds its answers. Nobody has to go
   and find the place to act.
5. **Side-by-side channels, like browser channels.** Dev installs as its own package beside
   main (Chrome, Chrome Beta, Chrome Dev do the same), so trying a build never risks the app
   the owner depends on. All dev builds carry one constant version code (30,000,000), so any
   dev build installs over any other: rolling dev back is a plain reinstall of the previous
   build. Main only rolls forward on the phone (a release always has a higher version code);
   "roll back main" is the gateway publishing the previous release as current.
6. **Verify before install.** The downloaded file's SHA-256 and the package name inside it
   must match what the gateway published before Android's installer sees the file; a mismatch
   deletes the file. Android then checks the signature against the installed app, as always.
7. **A human gate for promotion.** The agent can only publish to dev. Promote and "roll back
   main" run only from an owner's tap, each behind exactly one confirmation that says what
   will happen ("builds a signed release", "deploys to the live gateway and restarts it").
   Notification buttons never promote or roll back main; they open the app on the confirmation.

## Decisions

- **Repository per workspace.** `SelfBuildRepository` listens to `selfbuild.run` on the
  shared socket for every session (chat transports drop other sessions' events), merges by id
  with the newer `updated_at` winning, lists again on every socket Ready, and falls back to
  `GET /api/selfbuild/runs` without a socket (read-only then). `supported` is false until a
  list or an event succeeds, and after "method not found" or a REST 404; while false, the
  mention suggestion, the chips, the page, the More row and the Home card are all absent.
- **Supported and enabled are separate.** `selfbuild.list` and the REST list carry
  `enabled` (protocol §8); a missing field means on. A 5081 "turned off" on any call also
  turns it off. `canTag` (supported, enabled, socket) gates the mention, the report offer and
  "New improvement"; reading stays on `supported`.
- **Refusals.** Error 5081 becomes `SelfBuildRefused` and its message is shown verbatim.
- **Promote across a restart.** `promote` marks the run promoting at once. A lost socket
  (this app's code -1, or any non-RPC failure) is not an error: the run stays promoting and
  the list after the next Ready settles it. A refusal puts the run back as it was.
- **Main rollback is pending.** A rollback that returns with the channel unchanged is kept in
  `pendingRollbacks` (target and channel, with the build id current when asked) until that
  channel's current build changes.
- **Dev gateway.** `DevGateway.server` reuses a saved server on the build's host and
  dashboard port; otherwise it copies the server in use with the build's host, scheme and
  ports, labels it "<name> dev", saves it with the same secrets and opens it for editing.
- **Read-only means no gateway actions.** Without the socket the runs are listed with their
  `actions` emptied, so only Install, Open and Review remain.
- **A rewritten request.** The gateway replaces a run's `request` when a question about it
  is answered. A tagged message with no run by its words takes the run of the same chat
  filed within a minute of it. A tagged reply while a run of the chat is asking (or that the
  run moved on from within 15 seconds) is an answer: no "Filing", no "not picked up".
- **Earlier attempts.** The protocol carries only the attempt number. The sheet says "This is
  attempt N. The N-1 before it did not finish; the log has what went wrong."
- **Filing chip.** A tagged message this screen sent shows the pending chip for 10 seconds,
  then the "not picked up" chip for up to 30 minutes, unless a run matches it.
- **A tagged send is not a turn.** `ChatController` adds the user's message and sends it,
  without marking the chat as running and without the turn journal. A turn already running
  is left alone.
- **Matching a chip to its message.** A run belongs to the tagged message with the same
  origin session and request text; when the same text was sent twice, the run created
  closest to the message's time. Each run attaches to one message at most.
- **Hiding acknowledgement rows.** A stored assistant row is left out only when it starts
  with one of four fixed prefixes (`SelfBuildAck.PREFIXES`) and names the issue id of a run
  whose chip is shown in that chat. Anything else stays.
- **Notify once.** A key per run, attempt and state (and question) is kept per connection in
  DataStore. The first sync on a connection tells only what waits on the person (ready, needs input) and records the rest. The
  socket path and the 15-minute WorkManager poll share one pure function
  (`SelfBuildNotices.diff`). A notification is not posted while the Improvements page or the
  run's own chat is in front; a snackbar says it there instead.
- **Install.** `ApkInstallFlow` is the pure state machine (download, verify, commit);
  `ApkInstaller` supplies Android: the authenticated download, `PackageInstaller` sessions,
  `USER_ACTION_NOT_REQUIRED` for updates of the app itself on Android 12 and later, and the
  "Install unknown apps" setting. When that setting is off, the chip explains in one line and
  offers "Allow"; the install goes on by itself when the person comes back. A silent update
  of the running app ends its process, so a marker written before the commit lets the new
  build's `MY_PACKAGE_REPLACED` receiver post "Updated to <version>" with a tap to reopen.
- **Timeline.** The protocol carries no phase history, so the review sheet draws the fixed
  road (filed, changed, checked, built, ready, on main) and marks how far the run got from
  its state and, for a failure, the error's phase.
- **"Report to Hermes…".** Messages already use long press to select text. The offer is
  therefore an assist chip that appears under the long-pressed message, from a gesture
  observer that does not consume the press: selection still starts as before.
- **Dev marker.** The dev app shows a small "Dev <n>" pill in Home's header (tap opens
  About), and About names the channel ("Dev build 7 · hc-a1b").

## Material Expressive conformance

- **Components**: `ModalBottomSheet`, `AlertDialog`, `Button`, `FilledTonalButton`,
  `OutlinedButton`, `TextButton` (shape morph through `ButtonDefaults.shapes()` on the
  filled ones), `FilledIconButton` (send), `FilterChip`, `AssistChip`, `Badge`,
  `LoadingIndicator`, `LinearWavyProgressIndicator`, `PullToRefreshBox`,
  `OutlinedTextField`, the app's `ListGroup`/`GroupRow`, `HermesScaffold` and
  `HermesExtendedFab`.
- **Tokens**: colours from `MaterialTheme.colorScheme` and `LocalHermesColors` only;
  `extraLarge` and `large` shapes and `CircleShape`; the emphasized type styles for
  headlines and state labels; `MaterialTheme.motionScheme` (`fastSpatialSpec` for the state
  glyph, `defaultEffectsSpec` for cross-fades and size changes).
- **Accessibility**: every button and tappable pill is at least 48 dp high (40 dp pills sit
  inside a 48 dp row); the chip has one content description (state, title, issue); the state
  label is a polite live region so TalkBack announces changes; headings are marked in the
  sheet and on the page; with animations off (`rememberReducedMotion`) transitions snap.
- **Deviations**, each on purpose:
  1. **The run chip is a card, not an M3 chip.** It holds a title, a live line, progress and
     two buttons, which no chip variant can. It is a `Surface` with the `extraLarge` shape on
     `surfaceContainerHigh`, like the app's request cards.
  2. **Success and warning colours** come from `LocalHermesColors`, outside the M3 role set
     (carried over from compose-rewrite): "on main" is green, a question is amber, so neither
     reads as an error or a selection.
  3. **The wide-window review is a centred `Dialog`**, not a side sheet: Compose Material 3
     has no modal side sheet component yet. It uses the `extraLarge` shape and
     `surfaceContainerLow`, and caps at 640 dp.
  4. **The mention suggestion is one inline row in the composer**, not a `DropdownMenu`
     anchored to the text: there is exactly one thing to mention, and a popup over the
     keyboard would cover the field on a folded phone.
  5. **The mention token is tinted text** (tertiary on a soft tertiary container), not an
     `InputChip` inside the field: the field keeps plain text so the keyboard's composing
     range is never disturbed (hc-qsv).
  6. **The timeline is a custom stepper.** M3 has no stepper; it uses the check icon,
     `LoadingIndicator` and outline dots with M3 colour roles and type.
