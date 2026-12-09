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
