# Mock Hermes servers for UI checks

Two local fakes for exercising the Compose client on an emulator without a
real gateway. They serve test data only; nothing here is a real credential.

| Script | What it fakes | Auth |
|---|---|---|
| `mock_gateway.py PORT` | API server: REST sessions and messages, SSE chat on `/v1/chat/completions` | Bearer `mock-test-key` |
| `mock_dashboard.py PORT` | Dashboard (proxied mode) plus the WebSocket gateway: sessions, cron, skills, memory, keys, projects; JSON-RPC turns with tool rows and an approval request | none |

```bash
python3 -I compose/tools/mock/mock_gateway.py 18777
python3 -I compose/tools/mock/mock_dashboard.py 18778
```

From the Android emulator the host is `10.0.2.2`, so add a server at
`http://10.0.2.2:18778` (dashboard, proxied) or `http://10.0.2.2:18777`
(API server, key `mock-test-key`). Avoid port 18642: a real Hermes gateway
may already listen there.

Every turn on the dashboard mock waits 3 s, starts a tool, then asks for
approval with a fresh request id, which is enough to background the app and
check the approval notification.

Prompt words on the dashboard mock: a prompt containing `clarify` asks a
multiple-choice question; one containing `secret` asks for a token (answer
with any test value; the mock logs only its length). Anything else runs the
approval turn.
The dashboard mock also serves:

- **Files**: a small tree under `/home/mock/project` (`README.md`,
  `src/main.py`, `docs/logo.png`) through `fs/default-cwd`, `fs/list`,
  `fs/read-text` and `fs/download`, plus the folder picker's `files`,
  `files/mkdir` and `fs/write-text`, so New project can pick or create a
  folder.
- **Gemini routes**: `gemini/routes` (GET and PUT) and `gemini/key/test`.
  A key reference must start with `op://`; anything else is refused with 400.
- **Stored history**: every prompt and finished reply is kept with integer
  row ids at `/api/sessions/<id>/messages`, which turn recovery reads.
- **A dropped socket**: a prompt containing the word `drop` starts a reply,
  then closes the WebSocket mid-turn. The turn finishes on the mock 6 s
  later and its reply appears in stored history; `session.resume` reports
  `running` until then.
`POST /api/model/set` on the dashboard mock updates what `/api/model/info`
reports, for Settings → Profile default model.

`sample-config-backup.json` is an encrypted config backup made by the
Flutter client's own `ConfigBackupCodec` (passphrase `mock-backup-pass`).
It holds two test connections: "Mock dashboard" (`10.0.2.2:18778`,
proxied) and "Mock API" (`10.0.2.2:18777`, key `mock-test-key`), plus dark
theme, compact chat density, message metadata on and notification content
hidden. Push it to the emulator and restore it from Settings → Backup &
restore, or from "Restore from backup" on the welcome page:

```bash
adb push compose/tools/mock/sample-config-backup.json /sdcard/Download/
```
## Agent threads (dashboard mock)

A prompt containing "thread" or "delegate" runs a coordinator turn instead:
it starts two threads and a Kanban card, then replies while they keep going.

- "Survey the repository layout" takes three tool steps, posts one update
  and finishes after about 12 s.
- "Draft release notes" takes one step, then asks "Which version should the
  notes cover?" (options v2.4, v2.5) and waits up to 5 minutes for
  `subagent.reply`. A second reply gets error 4090 (no longer waiting).
- `subagent.list`, `tail`, `transcript`, `steer`, `interrupt`, `reply` and
  `continue`, `delegation.status` / `pause`, `session.mode.set`,
  `kanban.threads` and `kanban.thread.transcript` answer from that state.
- Sessions advertise every thread capability in `session.create` / `resume`
  `info`, so steer, follow-up, transcript and coordinator mode all show.
- When a thread finishes, its update and completion report are added to the
  chat's stored history; the chat's Refresh shows them as cards.

## Project board (dashboard mock)

Project `p1` ("Hermes app") has a Beads board: nine issues across In
progress, Ready, Blocked, Other open and Done, and one epic run (`run-1`,
epic `hm-100`) with cards Working (`hm-101`), Verifying (`hm-102`), Needs you
(`hm-103`) and Landed (`hm-107`). `projects.beads.issue` gives full detail for
`hm-101`, `hm-102` and `hm-103`; `epic_runs.card` gives a journey for each
card. Any other project id gets error 5062.

## Agent-made cards (dashboard mock)

A prompt containing one of these words makes the turn emit a surface
instead of the approval turn. The first match wins, in this order:

| Word | What the mock sends |
|---|---|
| `honest` | A native card of honest figures: two Metrics (measured and estimated, each with an interval), a measured line Chart, an estimated Chart whose forecast series has an interval band beside a measured series, a bar Chart with no provenance ("Source not stated") and a Sparkline (illustrative, with a band). Streamed in two parts first, with a size hint. |
| `bigdiagram` | A Diagram of 55 nodes and 62 links: too many to draw, so the app lists them. |
| `grow` | A new revision (a `ui.surface.patch`) of the last `diagram` card in the chat: two more nodes, three more edges and a fifth frame. The eight nodes already drawn should stay where they are, and "Tidy up" appears. Without a diagram to grow, the mock says so. |
| `diagram` | A Diagram of 8 nodes with 4 frames to step through. |
| `sequence` | A Sequence of 4 actors and 7 messages with 5 frames (the last shows everything), inside a root `Card`. |
| `table` | A sortable Table (text, numbers as numbers and as text, an empty cell, `run 9` / `run 10`), and a Chart of kind `radar`, which the app shows as a table. |
| `surface` | The A2UI deploy form: tabs, inputs, status rows and charts. Streamed first. |
| `chart` | A Vega-Lite chart. |
| `canvas` | A canvas with three nodes and a note. |
| `mock` or `studio` | A MockStudio screen. |
| `mcp` | An MCP App (the weather view). |
| `html` | A `MEDIA:` HTML artifact. |

`honest chart` therefore gives the honest card, not the Vega-Lite chart.
Card actions, `ui.surface.get`, `ui.canvas.apply` and `ui.mcp.*` answer
from what the mock sent.

## Self-build, "Improvements" (dashboard mock)

The dashboard mock speaks `docs/self-build-protocol.md`. A message that starts
with `@Hermes` files a run instead of starting a turn: the message and a short
acknowledgement row are stored, and `selfbuild.run` events walk the run through
filing, working, checking, building and ready in about 12 seconds. The events go
to every open socket.

Words in the request steer the run:

- `fail`: the checks fail on the first attempt (`failed`, with an error and a log
  tail). Retry succeeds.
- `nopromote`: the first promote fails (`failed`, error phase `promoting`, build
  kept, actions `promote` and `retry`). Promoting again succeeds.
- `interrupt`: the run fails as interrupted by a restart (error phase
  `interrupted`), with `retry`.
- `lost`: the message is stored and no run is filed, as when the gateway does not
  pick the request up.
- `ask`: the run stops at a question (`needs_input`) until it is answered. Only
  when the request carries no routing word such as `app:`.

`selfbuild.promote` goes through `promoting` to `promoted` and moves the build to
the main channel. `selfbuild.rollback` on dev swaps the channel's current and
previous builds at once. On main it returns at once with the run still
`promoted` and finishes about 6 seconds later: the app rolls forward to a new
release, the gateway swaps back, and the run becomes `rolled_back`. Requests the
gateway would refuse answer error 5081 with a sentence for the owner. `selfbuild.start`,
`answer`, `abandon`, `retry`, `get`, `list` and `log` work as the protocol says,
and `GET /api/selfbuild/runs` serves the list for polling.

| Setting | Effect |
|---|---|
| `MOCK_SELFBUILD=0` | Answer as a gateway without self-build: method not found, REST 404. The app then hides the feature. |
| `MOCK_SELFBUILD_ENABLED=0` | The feature switch is off: a tagged message is an ordinary one, `start` and `retry` answer 5081 "turned off", reading still works. `GET /api/selfbuild/mock?enabled=0\|1` changes it while the mock runs. |
| `MOCK_SELFBUILD_APK=<path>` | The APK every app dev build serves at `/api/selfbuild/builds/<id>/apk`. Without it the download is a 404. |
| `MOCK_SELFBUILD_SCREENSHOT=<png>` | The test device's screenshot served at `/api/selfbuild/builds/<id>/device.png` for a build that was opened on the device (default: a small generated picture). Every new dev build carries `device_check` "opened: connected"; a request with the word `locked` gives "not tried: the device is locked". The seeded main builds carry none, as from an older gateway. |
| `MOCK_SELFBUILD_EPIC=1` | With `MOCK_SELFBUILD_SEED`: work that goes through the gate (protocol §16). An epic run being worked with a bead in every state (the bead that waits for an answer opens chat `s1`), an epic run that is ready, a submitted branch that is ready, a fix that is stuck and asks "Keep trying / Stop", and a submitted branch held because it removes tests ("Allow / Send back"). The answers are taken. Without it the mock answers as a gateway from before those fields. |
| `MOCK_SELFBUILD_PROMOTE_ALL=0` | Answer as a gateway that cannot release fixes together: the list has no `actions` and `selfbuild.promote_all` is "method not found". By default the list carries `actions: ["promote_all"]` and `selfbuild.promote_all` releases the ready runs it is given (all of them without `ids`) as one build: they go through `promoting` together and end `promoted` with the same build, `progress.main.with` set. |
| `MOCK_SELFBUILD_VERSION=<name>` | That APK's `versionName` (default `3.0.0-compose.16-dev.2`). |
| `MOCK_SELFBUILD_SEED=<n>` | Start with runs at every stage, for a phone whose release app is `3.0.0-compose.<n>`: one app fix released as `<n-1>` (done on that phone), one as `<n+1>` (on main, not on the phone, so the Update line shows), a gateway fix that is live, and three fixes ready on dev: one of them "not tried: the test device is away", and one (`sb_s06`) that does not merge with the others, so a combined release leaves it out. Every run carries `progress` and every app build `apk.version_code` (protocol §2). |
| `MOCK_SELFBUILD_SPEED=<n>`, `--fast` | Run n times faster (`--fast` is 4). `GET /api/selfbuild/mock?speed=<n>` changes it while the mock runs. |
| `MOCK_SELFBUILD_ROLE=dev` | Answer as a dev gateway (protocol §10): the list says `gateway.role` is `dev`; promote, release together, roll back and the release actions are refused ("This is done on the main gateway.") and named in each run's `main_actions`; a request with the word `down` is refused as if the main gateway did not answer, and nothing is filed or stored. Its dashboard sign-in is user `dev`, password `mock-dev-password`, and no other. |
| `MOCK_SELFBUILD_DEV_GATEWAY=<url>` | What `selfbuild.dev_gateway` answers (§15): the address of a second mock started with `MOCK_SELFBUILD_ROLE=dev` (from the emulator, `http://10.0.2.2:<port>`), with the made-up key `mock-dev-key` and that sign-in. `<url> down` says it does not answer; `old` answers "method not found"; unset is the refusal of a gateway whose dev gateway is not on the tailnet. With an address the list's `actions` also hold `dev_gateway`, which is what makes the app show "Open" on the Gateway card's Dev row. |

To try a real self-update on the emulator, build a dev-channel APK and point the
mock at it:

```bash
./gradlew :app:assembleDebug -PhermesDevBuild=2 -PhermesDevBead=hc-m01
cp app/build/outputs/apk/debug/app-debug.apk /tmp/hermes-dev-2.apk
MOCK_SELFBUILD_APK=/tmp/hermes-dev-2.apk python3 -I tools/mock/mock_dashboard.py 18778
```

- **Push** (`docs/push-protocol.md`): `GET /api/push`, `PUT` and `DELETE /api/push/devices/{id}`.
  `MOCK_PUSH_FCM=1` (or `GET /api/push?fcm=1`) makes it say Firebase is available;
  `MOCK_PUSH_PROJECT=<id>` sets the project it claims; `MOCK_PUSH=0` answers 404.
  It registers devices and logs each registration without the token; it sends nothing to Google.
  `GET /api/selfbuild/mock?start=<text>` files a run from outside, as another device would.

Fixes built on fixes (§11 to §13): the seed has a seventh run, sent from the dev app that carried
fix 4 on the dev gateway. It is built on fix 4, so it has no Promote and goes with fix 4 in
"Release together". A request with the word `onto` is built on the newest fix that is ready on
dev; so is a request about the app after a dev app said which fix it was built for. Stop the fix
under such a run and it asks "Rebuild it without that, or stop it too?".

Two mocks side by side show the two gateways:

```bash
MOCK_SELFBUILD_SEED=42 MOCK_SELFBUILD_DEV_GATEWAY=http://10.0.2.2:18779 python3 -I tools/mock/mock_dashboard.py 18778
MOCK_SELFBUILD_SEED=42 MOCK_SELFBUILD_ROLE=dev python3 -I tools/mock/mock_dashboard.py 18779
```
