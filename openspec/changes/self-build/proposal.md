# Self-build: ask Hermes to fix itself, try the build, promote it (hc-9d4)

## Why

Bugs and ideas show up while using the app, in the middle of some other chat. Today they
have to be written down somewhere else, built by hand and installed over adb. The gateway is
gaining "self-build": a message that starts with `@Hermes` files an issue, an agent makes the
change, and a build lands on a dev channel. The app has to make that effortless to start,
easy to follow, and safe to finish: try the dev build, then promote it to main or roll it
back, with very little tapping.

The contract is `docs/self-build-protocol.md` (the same file lives in `hermes-agent`). In the
app the feature is called **Improvements**.

## What changes

- **Tagging.** Typing `@` at the start of an empty message, in a chat or on Home, offers
  "Hermes". A tap, or `@her` and a space, writes `@Hermes `. The mention is tinted. While a
  draft is tagged the composer says what sending will do, offers "App" and "Gateway" to route
  it (neither chosen leaves it to Hermes), and the send button changes icon and colour. A
  tagged message starts no turn and interrupts none. A long press on any message offers
  "Report to Hermes…", which starts a tagged draft that quotes the message.
- **One status chip per run.** Under the tagged message a chip shows the run: state, title,
  issue id and target, and the live phase. It updates in place. A question is answered on the
  chip. A ready build installs from the chip, with progress in place, then offers to open the
  dev app. A failure shows why, with Retry. The gateway's plain acknowledgement rows for a
  run whose chip is on screen are left out.
- **Review sheet.** A tap on a chip opens everything about the run: what changed, the build's
  facts, a timeline, the log, and the actions the gateway accepts now: Install or Open,
  Promote to main, Roll back, Retry, Stop.
- **Improvements page** (More, Automation): the App and Gateway channels with what Main and
  Dev run and what this phone has installed, one-tap roll back, and the runs grouped as
  Needs you, In progress and History (failed and stopped runs stay). Home shows runs that
  wait on the person, and the last day's failures.
- **Notifications.** "Update ready on dev" with Install and Review; failures with Retry; a
  question with up to three answer buttons; "Now on main" with Roll back. Each state
  notifies once, also for runs that finished while the app was closed (a 15-minute
  background check).
- **Installing.** The app downloads a build from the gateway, checks its SHA-256 and package
  name, and installs it with Android's package installer: without a prompt when Android
  allows (an update of the app itself), with Android's own dialog otherwise.
- **Channels.** Debug builds can be published as numbered dev-channel builds that all share
  one version code, so any dev build installs over any other and rolling back is a plain
  reinstall. About shows the channel; the dev app wears a small "Dev" mark.
- A gateway that does not know self-build leaves all of this hidden.

M3 Expressive: `ModalBottomSheet` (review, new improvement), `AlertDialog` (the two
confirmations), `Button`/`FilledTonalButton`/`OutlinedButton`/`TextButton` with
`ButtonDefaults.shapes()`, `FilterChip`, `AssistChip`, `Badge`, `LoadingIndicator`,
`LinearWavyProgressIndicator`, `PullToRefreshBox`, the app's `ListGroup` rows and extended FAB.
Colour roles: `surfaceContainerHigh` (chip), `secondaryContainer`/`primaryContainer`/
`errorContainer` state badges, `tertiary`/`tertiaryContainer` for the mention and the tagged
send button, and the theme's success and warning roles (`LocalHermesColors`). Type:
`labelLargeEmphasized`, `titleMedium`, `bodyMedium`/`bodyLarge`, `headlineSmallEmphasized`,
`titleLargeEmphasized`. Shapes: `extraLarge` cards, `large` fields, circle badges and pills.
Motion: `MotionScheme.expressive()` springs through `MaterialTheme.motionScheme`.

## Impact

- New: `data/selfbuild/*`, `data/update/ApkInstaller.kt`, `data/update/ApkInstallFlow.kt`,
  `service/ImprovementNotifier.kt`, `service/ImprovementSync.kt`,
  `service/SelfUpdateReceiver.kt`, `ui/improvements/*`, `ui/chat/Mention.kt`,
  `ui/chat/ChatImprovements.kt`, `data/selfbuild/SelfBuildWorkspace.kt`. The chat screen,
  the workspace and the dashboard mock only call into these, to keep merges small.
- Changed: `data/workspace/Workspace.kt`, `data/chat/ChatController.kt`,
  `core/network/DashboardApi.kt`, `data/prefs/ClientPreferences.kt`, `AppContainer.kt`,
  `MainActivity.kt`, `service/NotificationActionReceiver.kt`, `ui/chat/Composer.kt`,
  `ui/chat/ChatScreen.kt`, `ui/home/HomeScreen.kt`, `ui/more/MoreScreen.kt`, the About and
  notification settings screens, routes and the shell.
- Manifest: `REQUEST_INSTALL_PACKAGES`, `UPDATE_PACKAGES_WITHOUT_USER_ACTION`, package
  visibility for the main and dev packages, two non-exported receivers.
- Build: `-PhermesDevBuild`, `-PhermesDevBead`; `BuildConfig.CHANNEL`, `DEV_BUILD`,
  `DEV_BEAD`; new dependency `androidx.work:work-runtime-ktx`.
- Protocol: `docs/self-build-protocol.md` (new, shared with the gateway).
- Mock: `tools/mock/mock_selfbuild.py` (new, hooked into `mock_dashboard.py`) scripts runs,
  channels and an APK download.
