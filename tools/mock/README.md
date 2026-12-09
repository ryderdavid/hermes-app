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
