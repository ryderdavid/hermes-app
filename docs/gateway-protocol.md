# Hermes gateway protocol (as the Flutter client speaks it)

Extracted 2026-12-09 from `lib/core/services/{connection_manager,ws_client,desktop_gateway_client,gateway_turn_coordinator}.dart`,
`lib/core/models/{connection,session,gateway_turn_contract,gateway_activity}.dart` and the event switch in
`lib/core/screens/chat_screen.dart`. The Compose client in `compose/` implements this.

## Surfaces
- **Gateway API** (default port 8642): `Authorization: Bearer <api_key>`. `/health`, `/api/sessions…`, `/v1/chat/completions` (SSE).
- **Dashboard** (default 9119, or the gateway port when https): `{dash}/api/<endpoint>`. Auth modes:
  1. proxied: no auth headers; 2. password: `POST {dash}/auth/password-login {"provider":"basic",username,password}`,
  take cookie `(__Host-|__Secure-)?hermes_session_at=…` and send `Cookie:`; 3. open: `GET {dash}/`, regex
  `window.__HERMES_SESSION_TOKEN__="…"`, send `X-Hermes-Session-Token`. On 401 reset auth, retry once.
- **Desktop gateway WS**: `POST {base}/api/auth/ws-ticket` (dashboard auth) → `{ticket}`; connect
  `ws(s)://{base}/api/ws?ticket=…`. Base = `desktop_gateway_url` if its host differs from `host`, else the dashboard base.
- Transport choice: WS when `desktop_gateway_url` is set or the dashboard has auth (proxied or user+password); else SSE.

## Saved connection
`id, label, host, port(8642), use_https, dashboard_port?, gateway_prefix?, dashboard_prefix?, dashboard_proxied, desktop_gateway_url?, dashboard_username?, gateway_profile?`
+ secrets `api_key`, `dashboard_password`. Verify: `GET {gw}/health` 200 then `GET {gw}/api/sessions` 200 (401/403 bad key, 404 bad prefix);
if dashboard fields set, `GET {dash}/api/model/info`.

## WS JSON-RPC 2.0
- Request `{"jsonrpc":"2.0","method","params","id":int}`; add `params.profile` (except `client.capabilities`) when a profile is set.
- Events: `{"method":"event","params":{type, session_id|sid, payload, turn_id?, seq?, message_id?}}`.
- Server requests: `{"id":"srq-…","method","params"}` → answer `{"jsonrpc":"2.0","id","result"}`. Never answer -32601 (halts the turn); hold it.
- Handshake: wait for event `gateway.ready`; send `client.capabilities {"server_requests":true}`; then session calls.
- Heartbeat: `gateway.ping` every 15 s (id `heartbeat-N`); 45 s silence → close 4000, reconnect (backoff 1–30 s, jitter, reset after 10 s up).
- `session.create {model?}` → `{session_id(runtime), stored_session_id, info}`.
- `session.resume {session_id:<stored>, omit_messages:true, defer_history:true, inline_images:false}` → `{session_id, running?, inflight?{assistant,error,status}, open_requests?[{id,method,params}], info?}`. Error 4007/"not found" → create.
- `prompt.submit {session_id, text}` → ack only; turn ends on `message.complete`, `turn.end`, `turn.error`, `error`. Never auto-resubmit.
- `session.interrupt {session_id}` = Stop. `session.branch {session_id}`.
- Model: `config.set {session_id, key:"model", value:"<model> --provider <prov> --session"}` (no provider/custom → `"<model> --session"`).
  Reasoning: `config.get|set {session_id,key:"reasoning",value}` values none|minimal|low|medium|high|xhigh|max|ultra.
- Attach: `file.attach {session_id,name,path:"",data_url}` → `{attached, ref_text}`; prompt text += `"\n\n" + ref_texts.join("\n")`.
- Server request answers: approval `{"choice":"once|session|always|deny"}` (card_only → once/deny only); sudo/secret `{"value"}`;
  clarify via `clarify.respond {request_id, answer, question_id?}`. `request.cancel {id}` event withdraws a request.
- approval params: `command, description, choices[], allow_permanent, card_only, expires_at, request_id, tool_name, session_id`.
  clarify params: `questions:[{qid, question, choices[], recommended, multi_select}]`. secret: `env_var, prompt, request_id`. sudo: `request_id`.

### Events (payload fields)
- `message.start {}`; `message.delta {text}`; `message.interim {text, already_streamed}` (seals bubble);
  `message.complete {text, rendered?, status?, usage?, timings?}` (terminal; show `rendered ?? text`).
- `turn.end {usage?}`; `turn.error`/`error {message}`; `status.update {kind, text}` (compacting/compacted/step/status); `thinking.delta {text}`.
- `reasoning.delta {text}` (append); `reasoning.available {text}` (replace).
- Tools, keyed `tool_id` (or toolCallId/tool_call_id/id): `tool.start {name|tool|label, args, context, emoji, purpose, purpose_done, action_category}`,
  `tool.generating|tool.progress {preview|detail}`, `tool.complete {summary, error, duration_s}`, `tool.purpose`.
- `session.info {session_id, cwd, project, capabilities, usage}`; `session.usage {usage:{context_used, context_max, model}}`;
  `session.title {session_id:<stored>, title}`; `sessions.changed`; `notification.show {text, level}`;
  `model.progress {phase, progress}`; `background.complete|review.summary {text, headline}`; `subagent.*`.

## SSE (no desktop gateway)
`POST {gw}/v1/chat/completions`, Bearer, `X-Hermes-Session-Id: <local id>`, body
`{model: override ?? "hermes-agent", messages:[{role, content}], stream:true}` (full history + new message; image as
`[{type:"text"},{type:"image_url",image_url:{url}}]`). Frames: `data: {choices:[{delta:{content}}]}`,
`event: hermes.tool.progress` + data (tool map), `data: [DONE]`. Cancel = abort request. Afterwards reread messages.

## Sessions REST (gateway, Bearer)
- `GET /api/sessions?limit=50&offset=N` → `{data:[{id,title,model,source,message_count,is_active?,preview,started_at,ended_at,last_active,pinned,archived}], has_more}`.
  Active if missing `is_active`: `ended_at==null && now-last_active<300s`.
- `GET /api/sessions/{id}` → `{session}`; `PATCH {title}`; `DELETE` (404 = ok).
- `GET /api/sessions/{id}/messages?limit=50&offset=N&order=latest` → `{data:[{id, role(user|assistant|tool), content(string|parts), timestamp,
  tool_calls:[{id, function:{name, arguments}}], tool_call_id, tool_name, reasoning|reasoning_content, display_kind}]}`.
- Search (dashboard): `GET /api/sessions/search?q=&limit=` → `{results:[{session_id, snippet, …}]}`.

## Dashboard REST
- Cron (`?profile=`): `GET cron/jobs` (list or `{data}`; `id,name,prompt,schedule(string|{display}),schedule_display,state,enabled,last_run_at,next_run_at,no_agent`),
  `POST cron/jobs {prompt,schedule,name,deliver:"local"}`, `PUT cron/jobs/{id} {"updates":{…}}`, `POST …/{id}/pause|resume|trigger`, `DELETE`,
  `GET cron/jobs/{id}/runs?limit=20` → `{runs:[Session]}`.
- Models: `GET model/info {provider,model}`, `GET model/options {providers:[{slug|id,name,models:[string|{id,display_name}],available}]}`, `POST model/set {scope:"main",provider,model}`.
- `GET skills` → `[{name,enabled,description}]`; `GET memory` → `{entries|memory}` (fallback `GET config`.memory).
- Files: `GET fs/list?path` → `{entries:[{name,path,isDirectory}]}`, `GET fs/read-text?path`, `GET fs/download?path`.

## WS-only families
Projects: `projects.list` → `{projects:[{id,name,description,archived,primary_path}], active_id}` (-32601 = unsupported), `projects.create|update|archive|delete`,
`projects.project_sessions {project_id}`. Keys: `keys.list` → `{slots:[{id,display_name,owner,kind,status,source,last4}]}`, `keys.test {id}`.

## Self-build ("Improvements")

The `@Hermes` tag, the `selfbuild.*` methods, the `selfbuild.run` event and the
`/api/selfbuild/*` routes are specified in
[docs/self-build-protocol.md](../../../docs/self-build-protocol.md) at the repository root.

Since 2026-12-12 a run can arrive finished (section 16 of
`docs/self-build-protocol.md`). A chat's submitted branch has entry `submit`; an epic run has
entry `epic`, with `epic` (`id`, `title`, `done`, `total`) and `beads` (`id`, `title`, `state`).
An epic run started in this repository is delivered through self-build as one run: no branch is
pushed and no pull request is opened. The whole epic is checked and built for dev once and shown
as one card in Improvements, and it reaches main on Promote, which also closes its beads.

## Assist (WS, optional)
Full contract: [docs/assist-protocol.md](../../../docs/assist-protocol.md) at the repository root. `-32601` on `assist.settings.get` means the gateway has no assist service; the app then hides every assist control.
- `assist.settings.get|set` → `{route{quick_model,judge_model,candidates[]}, enrich{eagerness 0-4}, capture{mode,wiki_path,available}, drift{available}, mindmap{folder,available}}`.
- `assist.triage {session_id,text,want[route|drift],attachments,code_session}` → `{route?{decision main|quick|delegate,...}, drift?{verdict,confidence,title}}`; keys not asked for are omitted. `prompt.submit` then takes `route: quick|delegate`; the turn's reply and stored row carry `answered_by {model,provider,route}` (absent when the turn fell back to the main model).
- `assist.branch {session_id,text,title?,idempotency_key?}` → `{stored_session_id,title,summary}`. `assist.merge_back {session_id}` → `{text}`.
- `assist.capture {session_id,since_row_id?}` → `{items[{id,title,kind,body_md,tags,confidence}],summary}`; `assist.capture.save {session_id,items}` → `{saved[{path,title}], refused[{title,reason}]}` (paths relative to the wiki root). `assist.wiki.search {query,limit}` → `{hits[{path,title,snippet}]}`.
- `assist.notes.list|get|put|delete {kind:"mindmap",name,content?,base_hash?}`: list → `{notes[{name,title,modified_at(s),hash,nodes}]}`; get → `{name,content,hash}`; put → `{name,hash}`. Put without `base_hash` only creates. 4090 = changed since read, 4004 = no wiki or no such note.
- `assist.mindmap.expand {root,path[],siblings[],children[],session_id?}` → `{children[{text,note?}]}` (may be empty); `assist.mindmap.from_chat {session_id}` → `{title,markdown}`.
- Google AI Ultra: `gemini.routes.get` gains `google_ai_ultra {installed,signed_in,email,expires_at,models[],paused_until,pause_reason,pilot_ends,unavailable_reason off|not_installed|null}`; `gemini.ultra.signin.start` → `{auth_url,port,state}`, `gemini.ultra.signin.complete {callback_url}`, `gemini.ultra.signout {revoke}`. REST mirror under `POST /api/gemini/ultra/...`. Errors: 4002 bad callback or state, 5410 otherwise, `data.reason` names the cause.
