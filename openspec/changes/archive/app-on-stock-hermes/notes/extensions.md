# Hermes extensions on stock v1.0.3: what each gives a third-party client

Date: 2026-12-13. Install: Hermes Agent v1.0.3 (2026.9.24, local 0d1146454c1f), unmodified.
Gateway/dashboard: `http://127.0.0.1:9120` (tailnet: `https://mac-studio.tail1ed0e3.ts.net:9120`, an existing `tailscale serve` route).
Scratch repo for every bead/spec/kanban experiment: `/private/tmp/claude-501/s/966309388495/scratchpad/ext-trial` (git + `bd init` + `openspec init --tools none`).
Kanban board used: `ext-trial` (created with `hermes kanban boards create ext-trial --default-workdir <scratch>`), so the default board was not touched.

In every curl below, `T` is the dashboard session token (`HERMES_DASHBOARD_SESSION_TOKEN` from `~/.hermes/.env`) and `H=http://127.0.0.1:9120` (or the tailnet URL). All `/api/plugins/*` routes return 401 without `Authorization: Bearer $T`.

No gateway restart was needed for anything below. `hermes plugins enable <name>` hot-reloaded hooks in the running gateway, and plugin REST routes were hot-mounted on first request (`agent.log`: "Hot-mounted plugin API routes on first request").

## Summary table

| Plugin | Version / commit | State | Agent output marker | Fetch route | WebView-loadable HTML | Interaction back to agent |
|---|---|---|---|---|---|---|
| hermes-rich-ui | 0.1.15 / 2d55ceb (+1-line local patch) | works | `::richui{id="ru-…"}` | `GET /api/plugins/hermes-rich-ui/cards/{id}` | no (JSON A2UI record; render natively) | none: read-only by design |
| atlas-intelligent-ui | 1.3.0 / 8082d6d | works | `::atlas{id="canvas-…" rev="N"}` (or `MEDIA:<path>` / plain text, by surface) | `GET /api/plugins/atlas-intelligent-ui/canvases/{id}` | yes: `GET …/canvases/{id}/export?format=html` returns a self-contained page | `PUT …/canvases/{id}/draft` + iframe postMessage protocol; next turn in the same session is told |
| mock-review | 2.5.0 / e66a199 | works (board server run by hand) | board URL in text, e.g. `http://127.0.0.1:8790/r/<review_id>` | `GET /api/plugins/mock-review/reviews`, `…/reviews/{id}/view` | yes: `view` returns a read-only `data:` URL; live board is a normal web page on port 8790 | board `POST /r/<id>/api/submit`; agent reads with `mock_review_feedback`; automatic wake needs owner decisions |
| hermes-beads | 0.1.2 / 9752631 | works, tools only | none | none | none | n/a |
| kanban-stream | 1.0.3 / 874d513 | loaded, inert (no `KANBAN_STREAM_*` env) | none | none | none | Telegram only |
| openspec | 0.1.0 / 493b42c | works | none | `/api/plugins/openspec/sources…` | none | tools only |
| beads-bridge (ours) | 0.1.0 / 5e60f24 | works end to end | none | `/api/plugins/beads-bridge/cards/{task_id}` etc. | none | hooks |

---

## hermes-rich-ui 0.1.15 (commit 2d55cebbf6de8122c0d47371772258cc50aeffee)

Local patch (pre-existing, kept): `~/.hermes/plugins/hermes-rich-ui/engine/store.py` line 120,
`_LOCK_WAIT_ERRNOS = frozenset((getattr(errno, "EDEADLOCK", errno.EDEADLK),))`. macOS has no `errno.EDEADLOCK`; without it the plugin fails to load (the `errors.log` lines "module 'errno' has no attribute 'EDEADLOCK'" are from 13:47-13:48, before the patch).

What it gives: one tool, `rich_present` (toolset `rich-ui`), a skill, a Desktop renderer, and a read-only REST projection of the card store. Catalog `hermes-rich-ui/1`: 27 read-only component types (Card, Stack, Grid, Tabs, Metric, DataTable, charts, Timeline, SourceList, Image…). No actions, no inputs, no writeback ("READ-ONLY presentation catalog" in `catalog/hermes-rich-ui.catalog.json`).

Real output (agent turn `hermes chat -q …`, session `local-132c4d7f…`): the assistant text was exactly

```
::richui{id="ru-333804e9c4c6"}
```

Marker: `::richui{id="<card_id>"}` on its own line (`engine/tool.py: directive()`). The tool result JSON also carries `card_id` and `directive`.

Routes (dashboard auth):

```sh
curl -s -H "Authorization: Bearer $T" $H/api/plugins/hermes-rich-ui/cards/ru-333804e9c4c6
# {"ok":true,"card":{"envelope":{card_id,session_id,profile,created_at,policy:"embedded",revision},
#   "surface":{"version":"v1.0","createSurface":{"surfaceId","catalogId":"hermes-rich-ui/1",
#   "components":[{"id":"root","component":"Card","title":…,"children":[…]},…],
#   "dataModel":{"data":{…},"meta":{title,summary,authored_at,dataset}}}}}}
curl -s -H "Authorization: Bearer $T" $H/api/plugins/hermes-rich-ui/health   # {"ok":true,"cards":1,"version":"0.1.15"}
curl -s -H "Authorization: Bearer $T" $H/api/plugins/hermes-rich-ui/views    # saved component lists
```

HTML: none. The record is an A2UI v1.0 `createSurface` message plus a data model; the client must render it natively (components bind values with `{"path": "/data/…"}`). `dataModel.meta.summary` is the plain-text fallback. Image/ImageGallery components carry agent-chosen `https://` URLs from any host (catalog disclosure).

Interaction: none by design.

Observation: `envelope.session_id` comes from `os.environ["HERMES_SESSION_ID"]` (`engine/tool.py:119`). In my run it named a different, concurrently running CLI session, so do not use it to attach a card to a chat; use the message that contains the marker.

---

## atlas-intelligent-ui 1.3.0 (commit 8082d6dd6b24735493eb759f430eb49a7dbeca21)

Installed with `hermes plugins install atlas-intelligent-ui </dev/null`, enabled with `hermes plugins enable atlas-intelligent-ui </dev/null`. No local patches. Settings left at defaults (`reply_style: auto`, `context_hints: true`, `resources_tool: true`, `locale: auto`).

### Security skim
- No `.env` / `auth.json` reads. Secrets only through `agent.secret_scope.get_secret` (`hermes_atlas/runtime.py`): it reads `ATLAS_HERMES_API_KEY` or `API_SERVER_KEY` to proxy its own chat (`POST /api/plugins/atlas-intelligent-ui/runs`) to the local API server `http://127.0.0.1:8642`. That is its stated purpose.
- Outbound HTTP in Python: only `httpx` to that loopback API server (`server/gateway.py`) and an in-process ASGI transport (`server/rpc.py`). `subprocess` appears only in `scripts/` (build/benchmark), never at runtime.
- `atlas_ui_resources` reads host disk/memory/load when called (disclosed; switch off with `resources_tool: false`).
- **Cover art claim:** at this commit there is no code or text that fetches cover art. `grep -rniE "wikimedia|itunes|openlibrary|cover art"` over the whole plugin (Python, TS sources, built JS, docs, README) finds nothing. The only third-party hosts in shipped code are `openstreetmap.org` used as a plain outbound **link** (`href`, `src/blocks/spatial.tsx:172`, `experienceView.tsx:156`), never fetched, and example URLs in the block catalogue. So there is nothing to switch off. The one real network behaviour is in the renderers: image/media blocks load `https:` URLs the agent cites (export CSP `img-src data: blob: https:; media-src data: blob: https:`). No setting disables that.

### Output
Agent turn (session `local-8ccaa976…`): the agent called `atlas_ui_components`, then `atlas_ui_render`, and printed

```
Canvas ID: canvas-97376a3ff514405d8cb856710e1ce732
Directive: ::atlas{id="canvas-97376a3ff514405d8cb856710e1ce732" rev="1"}
```

Canvas: "Sprint check-in", a `checklist` block (3 items) and a `form` block (select + text field).

### Marker, and which one the app will get
`::atlas{id="<canvas id>" rev="<revision>"}` on its own paragraph. The tool result tells the model how to present (`hermes_atlas/agent/surfaces.py: presentation()`):
- `reply_style: auto` (default) on a `desktop`/gui-surface session: if the turn's client (`ctx.turn_client()`) is known and is **not** `hermes-desktop`/`hermes-webapp`, the model is told to write the `::atlas` directive. An Android app that opens a gui session and announces its own client name therefore gets the directive with no config change.
- Hermes Desktop/Webapp get `MEDIA:<path to exported .html>` instead; CLI and messaging platforms get plain text (canvas still saved; my CLI run printed the directive only because I asked for it).
- `reply_style: directive` forces the marker everywhere (including Telegram/CLI). Owner decision; not changed.

### Routes (dashboard auth; all JSON)

```sh
B=$H/api/plugins/atlas-intelligent-ui
C=canvas-97376a3ff514405d8cb856710e1ce732
curl -s -H "Authorization: Bearer $T" $B/status
curl -s -H "Authorization: Bearer $T" "$B/canvases?limit=50&q="                 # library
curl -s -H "Authorization: Bearer $T" $B/canvases/$C                             # {"id","revision","updated","canvas":{schema_version,id,title,blocks,state,sources}}
curl -s -H "Authorization: Bearer $T" "$B/canvases/$C?revision=1"
curl -s -H "Authorization: Bearer $T" $B/canvases/$C/versions
curl -s -H "Authorization: Bearer $T" "$B/canvases/$C/text?locale=en"            # markdown-ish text, includes the live draft (ticked boxes show [x])
curl -s -H "Authorization: Bearer $T" "$B/canvases/$C/export?format=html&locale=en"   # {"filename","media_type":"text/html","content":"<!doctype html>…"} (~584 KB)
curl -s -H "Authorization: Bearer $T" "$B/canvases/$C/export?format=json"
curl -s -H "Authorization: Bearer $T" "$B/components?q=chart"                    # block catalogue
```

Note the default `locale` for `text`/`export` is `pt`; pass `locale=en`.

### WebView
`export?format=html` returns JSON whose `content` is one self-contained page (the real React renderer plus the canvas as inert JSON). Load it with `WebView.loadDataWithBaseURL(null, content, "text/html", "utf-8", null)`; no network or auth needed after fetching. Its meta CSP: `default-src 'none'; script-src 'sha256-…'; style-src 'unsafe-inline'; img-src data: blob: https:; media-src data: blob: https:; font-src data:; base-uri 'none'; form-action 'none'`. No frame-ancestors limit (a meta CSP cannot set one), so it may be iframed.

The dashboard tab page (`/atlas-ui`) is part of the dashboard SPA and needs browser dashboard auth; do not use it from the app.

### Interaction back to the agent
The exported page speaks a postMessage protocol (`src/host/embed.ts`), but **only when framed** (`window.parent !== window`). So the app should load a tiny host page that puts the export in an `<iframe srcdoc=…>` and relays messages to Kotlin through a `@JavascriptInterface`:
- canvas → host `{source:"atlas-canvas", version:1, type, …}`: `ready {id,revision,title,atlas}`, `height {height}`, `state {canvas, changes}` (what the person changed, with a readable summary), `action {text}` (text for the composer; never sent by itself), `fullscreen {}`.
- host → canvas `{source:"atlas-host", version:1, type, …}`: `hello {theme?, state?, locale?, hideTitle?}`, `theme {theme}`, `export {format}`, `reset {}`.

On `state`, save the draft so the agent sees it; on `action`, put `text` in the composer for the user to send.

```sh
# Save the person's edits (tested: ticked item 0 of the checklist)
curl -s -X PUT -H "Authorization: Bearer $T" -H 'Content-Type: application/json' \
  --data '{"canvas":{…full canvas with "state":{"sprint-tasks":{"checked":[0]}}…},"base_revision":1}' \
  $B/canvases/$C/draft
curl -s -H "Authorization: Bearer $T" $B/canvases/$C/draft      # read back; DELETE discards
```

Proof of round trip: after that PUT, `hermes chat --resume local-8ccaa976… -q "Which sprint tasks have I ticked on the canvas?"` answered "You have ticked "Review open PRs and unblock teammates"" with no extra tool calls: the plugin's `pre_llm_call` hook (`context_hints`) injected the change summary into the next turn of the session that created the canvas.

---

## mock-review 2.5.0 (commit e66a19990d2799e90c8a3e80c77d3dc25b300bc2)

Installed and enabled the same way. The installer prompted for `MOCKREVIEW_WEBHOOK_SECRET`; skipped (empty). No local patches. I did **not** run `hermes mockreview setup` (see owner decisions).

### Security skim
- No `.env`/`auth.json` reads at runtime (only `scripts/check_docs.py`, a dev script). Secret through `agent.secret_scope.get_secret` (`mockreview/secrets.py`).
- `subprocess`: only the `tailscale` CLI (`config.run_tailscale`), argv lists with timeouts; read-only `status`/`serve status` probes, and `tailscale funnel` only on an explicit `hermes mockreview public on|off`.
- Outbound HTTP: `http.client` to the local Hermes webhook (`localhost:8644`) for wakes; Cloudflare Access certs only if `cloudflare_team` is set. `owner.py` probes the local board server.
- Board server binds `127.0.0.1:8790` by default (settings `host`, `port`).

### How the board server runs
`autostart` starts the board **inside the gateway only when the gateway's webhook platform connects**; the webhook platform is disabled here (`platforms.webhook.enabled` not set). So I ran it as a separate process instead:

```sh
nohup hermes mockreview serve </dev/null > …/scratchpad/turns/mockserve.log 2>&1 &   # pid 22312, still running, 127.0.0.1:8790 (LISTEN)
```

Stop it with `kill 22312`. It is not a managed service and will not survive a reboot.

### Output
Agent turn (session `local-ccbb6965…`, `hermes chat -q` from the scratch repo): the agent wrote `…/scratchpad/turns/decisions.json` (one `mock` block `m1`: a login screen; one `decision` block `d1`: Sign in button blue or green) and called `mock_review_create` with `wake=false`, mode `local`. Reply:

```
Review ID: login-screen-review-653e509558bf0bad
Board URL: http://127.0.0.1:8790/r/login-screen-review-653e509558bf0bad
```

Marker: none; the board URL appears in the assistant text (`/r/<review_id>`), and the tool result carries `review_id`/`url`.

I then submitted a decision as the owner (loopback) and the agent read it back:

```sh
R=login-screen-review-653e509558bf0bad; J=jar.txt
TOK=$(curl -s -c $J http://127.0.0.1:8790/r/$R/state.json | python3 -c 'import json,sys;print(json.load(sys.stdin)["token"])')
CS=$(awk '$6=="mr_csrf"{print $7}' $J)
curl -s -b $J -X POST -H 'Content-Type: application/json' -H 'Origin: http://127.0.0.1:8790' -H "X-CSRF-Token: $CS" \
  http://127.0.0.1:8790/r/$R/api/submit \
  -d "{\"round\":1,\"token\":\"$TOK\",\"feedback\":{\"marks\":{\"d1\":{\"status\":\"approve\",\"option\":\"green\",\"note\":\"Green reads better\"}},\"general\":\"Looks good\"}}"
# {"ok": true, …, "status": "stored", "notified": false, "detail": "this board has wake off: feedback is stored, nobody is notified"}
```

`hermes chat --resume local-ccbb6965… -q "Read the feedback … what did I decide on d1"` → "On d1, you approved the Green option with the note: "Green reads better"." (tool `mock_review_feedback`).

Feedback payload shape (`mockreview/feedback.py: sanitize_decisions`): `{"marks": {"<block id>": {"status": "approve|change|skip", "option": "<option id>", "note": "…"}}, "pins": [{"block","on":"mock|board","x","y","text","option"?}], "general": "…", "action"?: "build"}`; questions use `{"choice": "recommended|custom", "custom": "…"}`.

### Routes
Dashboard (dashboard auth; read-only plus delete, built for the Desktop "Mocks" tab):

```sh
curl -s -H "Authorization: Bearer $T" $H/api/plugins/mock-review/reviews
# {"reviews":[{"review_id","title","mode":"local","status":"open","rounds":1,"current_round_feedback":"stored","board_url","updated_at",…}]}
curl -s -H "Authorization: Bearer $T" "$H/api/plugins/mock-review/reviews/$R/view?round=1"
# {"review_id","title","status","round","rounds","board_url","bytes","too_large","data_url":"data:text/html;charset=utf-8;base64,…"}
curl -s -X POST -H "Authorization: Bearer $T" $H/api/plugins/mock-review/reviews/$R/delete
```

`data_url` is a sanitised, read-only, self-contained page of one round (own CSP `default-src 'none'`). A WebView can load it directly (decode, then `loadDataWithBaseURL`); no interaction.

Board server (its own auth, not the dashboard token): `GET /r/<id>/` (board), `GET /r/<id>/state.json`, `POST /r/<id>/api/submit`, threads/pins routes, SSE `/r/<id>/events`. Headers: CSP `… frame-ancestors 'none'` (cannot be iframed; a top-level WebView load is fine), cookies `mr_csrf` (double-submit, header `X-CSRF-Token`) and `mr_session`.

### Auth
- A request from this Mac that did not come through a proxy is the owner (admin), no sign-in (`loopback_owner: true`).
- Everyone else signs in: single-use invite links (`hermes mockreview invite`), a per-review share link (`hermes mockreview share <id>`, roles viewer/commenter/reviewer), or a one-time owner login link (`hermes mockreview login`). Personal access tokens (`hermes mockreview tokens create`) work only on the thread reply/status routes.
- Over `tailscale serve`, requests arrive from loopback through a proxy, so they are **not** automatically the owner; with `tailscale_identity` on, a tailnet login linked to an account signs in after one invite/login link.

### Phone on the tailnet (not done; changes Tailscale + settings, owner decision)
1. `tailscale serve --bg --https=8790 http://127.0.0.1:8790` (port 8790 is free in the current serve config; 443 is not used by others but `setup --hosting tailnet` picks the board's own port when in doubt).
2. `hermes config set plugins.entries.mock-review.settings.public_base https://mac-studio.tail1ed0e3.ts.net:8790` and `…settings.default_host tailnet`, then restart the board process (it reads the Host allowlist at start).
3. On the phone, open a `hermes mockreview login` (owner) or `invite` link once in the app's WebView (cookies must persist), then `https://mac-studio.tail1ed0e3.ts.net:8790/r/<review_id>/`.

### Getting interaction back to the agent automatically
- With wake off (what I tested) Send stores feedback; the agent sees it only when it calls `mock_review_feedback` (or on a stall ping).
- Wake on needs `hermes mockreview setup`: it enables the gateway **webhook platform** (`platforms.webhook.enabled true`, listener on 8644), generates `MOCKREVIEW_WEBHOOK_SECRET`, creates per-platform wake routes, turns on autostart, and, for chats that are not a messaging platform (Desktop chats, and likely the Android app's gui sessions), asks for `plugins.entries.mock-review.allow_gateway_injection: true` so the board can queue the wake prompt into the originating session via `ctx.inject_message`. That injected turn runs with all of the chat's tools. Not done.

---

## hermes-beads 0.1.2 (commit 975263183c65b1ef94160344024187b64379dc32)

Six tools, toolset `beads`, all with an explicit absolute `workspace` (store) argument, all bd calls via a fixed-argv runner (`beads/native.py`):
`beads_smoke`, `beads_frontier` (ready frontier, epics/blocked/claimed excluded, optional label), `beads_show`, `beads_claim` (claim with read-back, refuses and names the holder on conflict), `beads_update` (guarded update of priority/notes/due/estimate/external_ref/defer only, needs `if_assignee`/`if_status`), `beads_comment` (append-only).
No hooks, no REST routes, no config, no Kanban code at all; no close tool ("Closing work stays with plain `bd close`"). A `desktop/` Workbench UI ships in the repo but the plugin registers no dashboard manifest, so nothing is reachable over REST. bd path comes from `HERMES_BEADS_BD_BIN` or PATH.

## kanban-stream 1.0.3 (commit 874d513ccde3191029b0692888635d739d93da70)

Hooks only: `pre_tool_call`, `post_tool_call`, `pre_llm_call`, `post_api_request`, `kanban_task_completed`, `kanban_task_blocked`. Each acts only inside a Kanban worker (`HERMES_SESSION_SOURCE == "kanban"`) and only posts/edits one Telegram message per task through `api.telegram.org`, using `KANBAN_STREAM_BOT_TOKEN`/`KANBAN_STREAM_ALLOWED_USERS`. Neither variable is set, so it is inert here. It reads `kanban.db` read-only. No beads awareness, no REST.

## openspec 0.1.0 (commit 493b42cd95d2a30f967ede5a53eb22d1bd248fb9)

21 tools in toolset `openspec` (`openspec_context`, `_list`, `_show`, `_status`, `_validate`, `_instructions`, `_change_create/_archive/_unarchive/_promote/_sequence_set`, `_idea_create/_enrich/_promote`, `_spec_create/_list/_show/_diff`, `_task_list`, `_task_set_status`, `_cli` passthrough), a skill, a dashboard tab `/openspec`, and REST:

```sh
B=$H/api/plugins/openspec
curl -s -H "Authorization: Bearer $T" $B/sources
curl -s -X POST -H "Authorization: Bearer $T" -H 'Content-Type: application/json' -d '{"path":"/abs/repo","name":"ext-trial"}' $B/sources   # -> {"source":{"id":"os_0c0356",…}}
curl -s -H "Authorization: Bearer $T" $B/sources/os_0c0356/changes/add-greeting-files   # {name,title,status,archived,taskStats,proposal,design,tasks,specs}
curl -s -H "Authorization: Bearer $T" $B/sources/os_0c0356/specs
curl -s -H "Authorization: Bearer $T" $B/sources/os_0c0356/spec-browser
# also PUT/DELETE /sources/{id}, POST /sources/{id}/init, GET /sources/{id}/ideas/{name}
```

Tried: registered the scratch repo (`os_0c0356`), then an agent turn created change `add-greeting-files` (`openspec_change_create`) and set task 1.1 done (`openspec_task_set_status`); the REST view shows `taskStats {"total":2,"done":1}`. (The model passed "1.1 Add hello.txt" as text, so tasks.md reads `- [x] 1.1 1.1 Add hello.txt`: a prompt issue, not a plugin bug.) No link to Beads or Kanban.

---

## Beads + Kanban: what stock gives, and the gap

Answers with only hermes-beads, kanban-stream and openspec installed:

- Ready beads become Kanban cards automatically? **No.** Nothing reads `bd ready` and writes Kanban. hermes-beads has tools only; kanban-stream only reports to Telegram.
- Does a card carry its bead id? **No.** Kanban tasks have no free metadata field. The usable carriers are `idempotency_key` (string, dedupes, returned on `GET /tasks/{id}`), `title`, `body`, `tenant`.
- Bead claimed when a worker starts / closed or commented on complete or block? **No.** Baseline proof: card `t_57965d31` on board `ext-trial`, body naming bead `ext-trial-pjg`, ran to `done` (worker committed `36fe107 Add base.txt containing base`), and afterwards `bd show ext-trial-pjg` → `status open, assignee None, 0 comments`.
- REST "bead for this card"? **No.** hermes-beads has no REST; the stock Kanban API knows nothing about beads.

Stock hooks that make a bridge possible (declared in `hermes_cli/plugins.py`, fired in `hermes_cli/kanban_db.py`): `kanban_task_claimed` (dispatcher, right before spawn), `kanban_task_completed` (worker; adds `summary`), `kanban_task_blocked` (worker; adds `reason`), all with `task_id, board, assignee, run_id, profile_name`; and `on_kanban_dispatch_tick` (gateway dispatcher, once per board per tick, after the dispatch lock is released). Also seen: `kanban_task_claimed` fires from whichever process dispatches, including the dashboard's `POST /api/plugins/kanban/dispatch`.

So a plugin was needed. hermes-beads does not cover it.

## beads-bridge 0.1.0 (ours)

Repo: `~/Code/HomeAgentic/hermes-beads-bridge` (new git repo, no remote), commit `5e60f24`. Installed by symlink: `~/.hermes/plugins/beads-bridge -> ~/Code/HomeAgentic/hermes-beads-bridge`. `hermes plugins doctor beads-bridge`: "OK … registrations: 0 tool(s), 4 hook(s)". Tests: `python3 -m unittest discover -s tests` → 17 tests, all offline (fake bd runner, fake Kanban port), pass.

Public plugin API only: `register(ctx)`, `ctx.get_config`, `ctx.register_hook`, a dashboard manifest (`dashboard/manifest.json`, hidden tab) whose `plugin_api.py` router Hermes mounts at `/api/plugins/beads-bridge/`. The only Hermes import is `hermes_cli.kanban_db.create_task` + `kanban_db_connect.connect_closing` (the function the Kanban CLI, dashboard and tools use), isolated in `bridge/kanban_port.py`.

Behaviour:
- `on_kanban_dispatch_tick` (board = `settings.board`, at most every `sync_interval_seconds`): for each store in `settings.stores`, `bd ready --json --limit 50 --label <label>`; skip epics, assigned beads and beads that already have a non-completed link; create a card: title `<bead id>: <title>`, body = description/design/acceptance/notes + a footer naming the bead and telling the worker not to close it itself, `assignee`, `workspace dir:<store>`, `idempotency_key beads-bridge:<bead id>`, `max_runtime_seconds`. Records the link and comments on the bead.
- `kanban_task_claimed`: `bd update <id> --claim --actor hermes-kanban/<assignee>` (falls back to `--status in_progress` if the bead is already ours), comment.
- `kanban_task_completed`: comment with the summary, then `bd close <id> --reason "Completed by Kanban card <task>: <summary>"`.
- `kanban_task_blocked`: comment with the reason, then `bd update <id> --status blocked` (`mark_blocked`).
- Every bd call goes through `bridge/bd.py: Bd.run` with a fixed argv list, `shell=False`, `cwd=<store>`, a timeout, bead ids checked against `^[A-Za-z0-9][A-Za-z0-9._-]{0,63}$`, free text after `--` or as a flag value. The bd path is operator config (`bd_bin`) or PATH or `/opt/homebrew/bin/bd`, never a request value.
- Links, an audit trail and a settings snapshot live in `~/.hermes/plugin-data/beads-bridge/bridge.db` (shared by gateway, workers and dashboard).
- Hooks swallow their own errors; a failed bd call is logged in the bridge's events table and in the link's `last_error`.

Settings (`plugins.entries.beads-bridge.settings.*`): `stores` (list, default empty = do nothing), `label` (`kanban`), `board` (`default`), `assignee` (`default`), `max_runtime_seconds` (1800), `sync_interval_seconds` (60), `mark_blocked` (true), `close_on_complete` (true), `bd_bin` (""). Currently set: `stores: [<scratch repo>]`, `board: ext-trial`, `sync_interval_seconds: 20`, `max_runtime_seconds: 600`.

REST (dashboard auth):

```sh
BB=$H/api/plugins/beads-bridge
curl -s -H "Authorization: Bearer $T" $BB/health                       # settings, bd path, link counts by state
curl -s -H "Authorization: Bearer $T" "$BB/links?board=ext-trial&state=completed"
curl -s -H "Authorization: Bearer $T" $BB/cards/t_af5870a6              # {link, bead (live bd show), comments, bead_error, events}; 404 if not linked
curl -s -H "Authorization: Bearer $T" "$BB/beads/ext-trial-1lq"          # {link, links[], bead, comments}; ?store= must be a configured store
curl -s -X POST -H "Authorization: Bearer $T" $BB/sync                  # one sync pass now: {created[], skipped[], errors[]}
```

### End-to-end transcript (real run, 2026-12-13, gemini-4-hydrogen worker)

```sh
cd /private/tmp/claude-501/s/966309388495/scratchpad/ext-trial
bd create "Add hello.txt containing hello" \
  -d "Create a file hello.txt at the repository root whose content is the single line: hello. Commit it." \
  -l kanban -p 2 --json                                   # -> ext-trial-1lq (status open)
ln -s ~/Code/HomeAgentic/hermes-beads-bridge ~/.hermes/plugins/beads-bridge
hermes config set plugins.entries.beads-bridge.settings.stores '["/private/tmp/claude-501/s/966309388495/scratchpad/ext-trial"]'
hermes config set plugins.entries.beads-bridge.settings.board ext-trial
hermes config set plugins.entries.beads-bridge.settings.sync_interval_seconds 20
hermes config set plugins.entries.beads-bridge.settings.max_runtime_seconds 600
hermes plugins enable beads-bridge </dev/null           # "Gateway reloaded plugins — active in the running gateway now: hooks."
```

Then nothing manual. Polling `GET /api/plugins/beads-bridge/cards/…` and `GET /api/plugins/kanban/tasks/…?board=ext-trial`:

```
14:23:53  gateway dispatcher tick -> beads-bridge sync: created ext-trial-1lq -> t_af5870a6 (agent.log)
14:24:06  link carded   bead open                               card ready
14:25:01  link claimed  bead in_progress (hermes-kanban/default) card running   (run 2, worker pid 40020)
14:25:12  link completed bead closed                            card done
```

Result: worker committed `dd7c072 Add hello.txt` (`hello.txt` = `hello`). Bead `ext-trial-1lq`: `status closed`, `assignee hermes-kanban/default`, `close_reason "Completed by Kanban card t_af5870a6: Created hello.txt containing 'hello' at the repository root and committed it to git (commit dd7c072)."`. Bead comments:
1. `beads-bridge`: Kanban card t_af5870a6 created on board 'ext-trial' (assignee default).
2. `hermes-kanban/default`: Kanban worker started on card t_af5870a6 (run 2, hermes-kanban/default).
3. `hermes-kanban/default`: Kanban card t_af5870a6 completed (run 2): Created hello.txt …

Card `t_af5870a6`: `idempotency_key: beads-bridge:ext-trial-1lq`, `workspace_path: <scratch>`, run 2 `outcome completed`, `metadata {"changed_files":["hello.txt"],"commit":"dd7c072",…}`.

Blocked path (also real): `bd create "Deploy to the staging server" -d "…immediately block this Kanban card with the reason 'need staging hostname'." -l kanban` → `ext-trial-wui`; `POST /api/plugins/beads-bridge/sync` → card `t_418eb331`; `POST /api/plugins/kanban/dispatch?board=ext-trial` → worker blocked the card in ~10 s. Bead: `status blocked`, assignee `hermes-kanban/default`, comments "created …", "worker started … (run 3 …)", "Kanban card t_418eb331 blocked (run 3): need staging hostname". Link state `blocked`.

### Kanban REST a client uses to watch (stock kanban plugin)

```sh
K=$H/api/plugins/kanban
curl -s -H "Authorization: Bearer $T" "$K/boards"                                  # boards + counts, current
curl -s -H "Authorization: Bearer $T" "$K/board?board=ext-trial"                   # {columns:[{name,tasks:[…]}],tenants,assignees,latest_event_id,now}
curl -s -H "Authorization: Bearer $T" "$K/tasks/t_af5870a6?board=ext-trial"       # {task (idempotency_key carries the bead id),comments,events,attachments,links,link_tasks,child_results,runs}
curl -s -H "Authorization: Bearer $T" "$K/tasks/t_af5870a6/log?board=ext-trial&tail=4000"   # worker stdout/stderr
curl -s -H "Authorization: Bearer $T" "$K/runs/2?board=ext-trial"                  # one run: status, outcome, summary, metadata
curl -s -H "Authorization: Bearer $T" "$K/runs/2/inspect?board=ext-trial"
curl -s -X POST -H "Authorization: Bearer $T" "$K/dispatch?board=ext-trial"        # nudge the dispatcher instead of waiting for the tick
curl -s -X POST -H "Authorization: Bearer $T" -H 'Content-Type: application/json' -d '{"body":"…"}' "$K/tasks/t_…/comments?board=ext-trial"
# Live events (WebSocket; token in the query; send NO Origin header — with Origin http://127.0.0.1:9120 the upgrade got 403):
#   ws://127.0.0.1:9120/api/plugins/kanban/events?board=ext-trial&token=$T[&since=<event id>]
#   frames: {"events":[{id,task_id,run_id,kind,payload,created_at},…],"cursor":N}; omit since to start at the tail, since=0 replays history.
```

Tested: the WebSocket with `?token=` and no Origin returned the history (`claimed`, `spawned`, `owner_admitted`, …) for `since=0`.

### Known limits of beads-bridge 0.1.0
- Idempotency key `beads-bridge:<bead id>`: if a closed bead is reopened while its old card is still un-archived, `create_task` returns the old card id and no new card is made (archive the old card first).
- A card blocked and later unblocked re-runs; the claim hook moves the bead back to `in_progress` only if the bead's assignee is still the bridge actor.
- Beads must carry the label (`kanban` by default) to be picked up; an empty label would put every ready bead on the board.
- The sync runs in the gateway dispatcher hook; with `kanban.dispatch_in_gateway: false` it runs wherever `hermes kanban daemon` runs (the hook fires there), or via `POST /sync`.

---

## Client-facing routes for the Android app (all under the dashboard origin, `Authorization: Bearer <token>`)

- Rich cards: detect `::richui{id="…"}` in assistant text → `GET /api/plugins/hermes-rich-ui/cards/{id}` → render the A2UI components natively (fallback `dataModel.meta.summary`).
- Atlas canvases: detect `::atlas{id="…" rev="…"}` → `GET /api/plugins/atlas-intelligent-ui/canvases/{id}/export?format=html&locale=en` → `content` into a WebView (inside an iframe host page to get postMessage events) → on `state`: `PUT …/canvases/{id}/draft`; on `action`: stage `text` in the composer. Library: `GET …/canvases`.
- Mock boards: list `GET /api/plugins/mock-review/reviews`; read-only round `GET …/reviews/{id}/view` (`data_url`). Interactive board: WebView on the board server (tailnet URL once served), its own sign-in.
- Kanban: `GET /api/plugins/kanban/board?board=…`, `GET …/tasks/{id}`, `GET …/tasks/{id}/log`, `GET …/runs/{run_id}`, WS `…/events?board=…&token=…`.
- Bead links: `GET /api/plugins/beads-bridge/cards/{task_id}` (bead for a card), `GET …/beads/{bead_id}` (card for a bead), `GET …/links`; the bead id is also in the card's `idempotency_key` (`beads-bridge:<id>`) and title prefix.

## Needs the owner's decision
1. mock-review wake: run `hermes mockreview setup` (enables the gateway webhook platform on 8644, generates the secret, turns on in-gateway autostart) and decide whether to grant `plugins.entries.mock-review.allow_gateway_injection: true` (lets a reviewer's Send queue a turn, with all the chat's tools, into the chat that made the board). Without it the board must run as `hermes mockreview serve` and feedback is pulled, not pushed.
2. mock-review on the phone: `tailscale serve --bg --https=8790 http://127.0.0.1:8790` + `public_base`/`default_host tailnet`, and a one-time `hermes mockreview login` link for the owner on the phone.
3. Atlas `reply_style`: leave `auto` (the app gets `::atlas` if it reports a non-Hermes client name on a gui session) or force `directive` everywhere. Atlas image/media blocks load any `https:` URL the agent cites; there is no switch.
4. beads-bridge for real use: which stores, which label, which board and assignee. Right now it points at the scratch repo and board `ext-trial`; remove the scratch store (and `hermes kanban boards rm ext-trial`) when done.
5. kanban-stream is enabled but needs a Telegram ops bot to do anything; disable it if not wanted.

## Things I changed on this machine
- Installed + enabled `atlas-intelligent-ui`, `mock-review` (catalog); created + enabled `beads-bridge` (symlink).
- `~/.hermes/config.yaml`: `plugins.entries.beads-bridge.settings.{stores,board,sync_interval_seconds,max_runtime_seconds}` (plus the enable entries written by `hermes plugins enable`).
- New Kanban board `ext-trial` with cards `t_57965d31` (baseline), `t_af5870a6` (bridge, done), `t_418eb331` (bridge, blocked).
- openspec source `os_0c0356` (scratch repo) registered in the openspec plugin's registry.
- Background `hermes mockreview serve` (pid 22312, 127.0.0.1:8790); review `login-screen-review-653e509558bf0bad` in `~/.hermes/workspace/mock-reviews`.
- Atlas canvas `canvas-97376a3ff514405d8cb856710e1ce732`, rich card `ru-333804e9c4c6`.
- No gateway restart. Nothing under `~/.hermes/hermes-agent` edited.
