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
