# Android app vs installed Hermes gateway: contract check

Gateway source: `/Users/ryder/.hermes/hermes-agent` (287 socket methods served). App call sites: 62 (58 methods). Failing (not gated): 43 call sites, methods: approval.respond, assist.branch, assist.capture, assist.capture.save, assist.merge_back, assist.mindmap.expand, assist.mindmap.from_chat, assist.notes.delete, assist.notes.get, assist.notes.list, assist.notes.put, assist.settings.get, assist.settings.set, assist.triage, assist.wiki.search, clarify.respond, client.capabilities, config.set, epic_runs.card, epic_runs.live, kanban.thread.transcript, kanban.threads, keys.list, keys.test, projects.beads, projects.beads.issue, prompt.submit, scope.decision.respond, secret.respond, session.branch, session.branch_whole, session.interrupt, session.mode.set, session.workspace.move, subagent.continue, subagent.reply, subagent.transcript, ui.canvas.apply, ui.mcp.message, ui.mcp.resource, ui.surface.action, ui.surface.get. Analysis gaps: 0.

Key notation: `k?` = sent only under a condition (e.g. `profile?` when a profile is selected).

## Socket calls

| verdict | method | sent keys | problem keys | call site | route |
|---|---|---|---|---|---|
| unknown method | `assist.branch` | idempotency_key, profile?, session_id, text, title? |  | `data/assist/AssistClient.kt:113` | ChatAssist rpc = ChatController lambda -> SocketChatTransport.rpc -> GatewaySocket.call (adds session_id) |
| unknown method | `assist.capture` | profile?, session_id |  | `data/assist/AssistClient.kt:127` | ChatAssist rpc = ChatController lambda -> SocketChatTransport.rpc -> GatewaySocket.call (adds session_id) |
| unknown method | `assist.capture.save` | items, profile?, session_id |  | `data/assist/AssistClient.kt:138` | ChatAssist rpc = ChatController lambda -> SocketChatTransport.rpc -> GatewaySocket.call (adds session_id) |
| unknown method | `assist.merge_back` | parent_session_id, profile?, session_id |  | `data/assist/AssistClient.kt:125` | ChatAssist rpc = ChatController lambda -> SocketChatTransport.rpc -> GatewaySocket.call (adds session_id) |
| unknown method | `assist.mindmap.expand` | children, path, profile?, root, siblings |  | `data/mindmap/GatewayMindMaps.kt:111` | AppContainer.mindMapRpc -> AssistService.call -> GatewaySocket.call |
| unknown method | `assist.mindmap.from_chat` | profile?, session_id |  | `data/assist/AssistClient.kt:146` | ChatAssist rpc = ChatController lambda -> SocketChatTransport.rpc -> GatewaySocket.call (adds session_id) |
| unknown method | `assist.mindmap.from_chat` | profile?, session_id |  | `data/mindmap/GatewayMindMaps.kt:121` | AppContainer.mindMapRpc -> AssistService.call -> GatewaySocket.call |
| unknown method | `assist.notes.delete` | kind, name, profile? |  | `data/mindmap/GatewayMindMaps.kt:62` | GatewayMindMapStore.call -> AppContainer.mindMapRpc -> AssistService.call -> GatewaySocket.call |
| unknown method | `assist.notes.get` | kind, name, profile? | live: -32601 unknown_method | `data/mindmap/GatewayMindMaps.kt:40` | GatewayMindMapStore.call -> AppContainer.mindMapRpc -> AssistService.call -> GatewaySocket.call |
| unknown method | `assist.notes.list` | kind, profile? | live: -32601 unknown_method | `data/mindmap/GatewayMindMaps.kt:30` | GatewayMindMapStore.call -> AppContainer.mindMapRpc -> AssistService.call -> GatewaySocket.call |
| unknown method | `assist.notes.put` | base_hash?, content, kind, name, profile? |  | `data/mindmap/GatewayMindMaps.kt:47` | GatewayMindMapStore.call -> AppContainer.mindMapRpc -> AssistService.call -> GatewaySocket.call |
| unknown method | `assist.settings.get` | profile? | live: -32601 unknown_method | `data/assist/AssistClient.kt:43` | AssistService rpc = Workspace lambda -> GatewaySocket.call |
| unknown method | `assist.settings.set` | capture?, enrich?, profile?, route? |  | `data/assist/AssistClient.kt:59` | AssistService rpc = Workspace lambda -> GatewaySocket.call |
| unknown method | `assist.triage` | attachments, code_session, profile?, session_id, text, want |  | `data/assist/AssistClient.kt:103` | ChatAssist rpc = ChatController lambda -> SocketChatTransport.rpc -> GatewaySocket.call (adds session_id) |
| unknown method | `assist.wiki.search` | limit, profile?, query | live: -32601 unknown_method | `data/assist/AssistClient.kt:77` | AssistService rpc = Workspace lambda -> GatewaySocket.call |
| unknown method | `epic_runs.card` | id, issue_id, profile?, run_id | live: -32601 unknown_method | `data/boards/ProjectBoardClient.kt:41` | ProjectBoardClient.request -> GatewaySocket.call |
| unknown method | `epic_runs.live` | id, profile? | live: -32601 unknown_method | `data/boards/ProjectBoardClient.kt:35` | ProjectBoardClient.request -> GatewaySocket.call |
| unknown method | `kanban.thread.transcript` | board, profile?, run_id?, session_id, task_id | live: -32601 unknown_method | `data/threads/ThreadsGateway.kt:113` | SocketThreadsGateway.call -> GatewaySocket.call |
| unknown method | `kanban.threads` | cursor?, profile?, session_id | live: -32601 unknown_method | `data/threads/ThreadsGateway.kt:98` | SocketThreadsGateway.call -> GatewaySocket.call |
| unknown method | `keys.list` | profile? | live: -32601 unknown_method | `data/workspace/Workspace.kt:275` | GatewaySocket.call |
| unknown method | `keys.test` | id, profile? |  | `data/workspace/Workspace.kt:340` | GatewaySocket.call |
| unknown method | `projects.beads` | id, profile? | live: -32601 unknown_method | `data/boards/ProjectBoardClient.kt:29` | ProjectBoardClient.request -> GatewaySocket.call |
| unknown method | `projects.beads.issue` | id, issue_id, profile? | live: -32601 unknown_method | `data/boards/ProjectBoardClient.kt:32` | ProjectBoardClient.request -> GatewaySocket.call |
| unknown method | `scope.decision.respond` | chosen_project_id?, decision, profile?, request_id, revision?, session_id |  | `data/chat/SocketChatTransport.kt:216` | GatewaySocket.call |
| unknown method | `secret.respond` | profile?, request_id, value |  | `data/chat/SocketChatTransport.kt:203` | GatewaySocket.call |
| unknown method | `session.branch` | idempotency_key, profile?, session_id, through_message_id? |  | `data/chat/ChatController.kt:520` | SocketChatTransport.rpc -> GatewaySocket.call (adds session_id) |
| unknown method | `session.branch_whole` | idempotency_key, profile?, session_id, through_message_id? |  | `data/chat/ChatController.kt:517` | SocketChatTransport.rpc -> GatewaySocket.call (adds session_id) |
| unknown method | `session.mode.set` | coordinator, profile?, session_id |  | `data/threads/ThreadsGateway.kt:90` | SocketThreadsGateway.call -> GatewaySocket.call |
| unknown method | `session.workspace.move` | cwd, profile?, session_key |  | `ui/spaces/SpacesScreen.kt:278` | GatewaySocket.call |
| unknown method | `subagent.continue` | profile?, session_id, subagent_id, text |  | `data/threads/ThreadsGateway.kt:87` | SocketThreadsGateway.call -> GatewaySocket.call |
| unknown method | `subagent.reply` | answered_by, profile?, question_id, session_id, subagent_id, text |  | `data/threads/ThreadsGateway.kt:77` | SocketThreadsGateway.call -> GatewaySocket.call |
| unknown method | `subagent.transcript` | profile?, session_id, subagent_id | live: -32601 unknown_method | `data/threads/ThreadsGateway.kt:68` | SocketThreadsGateway.call -> GatewaySocket.call |
| unknown method | `ui.canvas.apply` | base_revision, ops, profile?, request_id, session_id, surface_id |  | `ui/artifacts/CanvasViews.kt:264` | SurfaceEnv.rpc = ChatController::surfaceRpc -> SocketChatTransport.rpc (adds session_id) |
| unknown method | `ui.mcp.message` | gesture_age_ms, host_context, message, profile?, session_id, surface_id |  | `ui/mcp/McpAppViews.kt:123` | SurfaceEnv.rpc = ChatController::surfaceRpc -> SocketChatTransport.rpc (adds session_id) |
| unknown method | `ui.mcp.resource` | profile?, session_id, surface_id |  | `ui/mcp/McpAppViews.kt:152` | SurfaceEnv.rpc = ChatController::surfaceRpc -> SocketChatTransport.rpc (adds session_id) |
| unknown method | `ui.surface.action` | action, context, profile?, request_id, revision, session_id, surface_id |  | `data/surfaces/SurfaceActions.kt:33` | SurfaceActions.rpc = ChatController::surfaceRpc -> SocketChatTransport.rpc (adds session_id) |
| unknown method | `ui.surface.get` | profile?, session_id, surface_id | live: -32601 unknown_method | `data/chat/ChatController.kt:171` | ChatController.surfaceRpc -> SocketChatTransport.rpc -> GatewaySocket.call (adds session_id) |
| rejected keys | `clarify.respond` | answer, profile?, question_id?, request_id | rejects: question_id, request_id<br>missing: execution_generation, prompt_id, session_id | `data/chat/SocketChatTransport.kt:232` | GatewaySocket.call |
| rejected keys | `client.capabilities` | server_requests, surfaces? | rejects: surfaces | `core/network/GatewaySocket.kt:264` | GatewaySocket.call (connect) (scoped = false) |
| rejected keys | `prompt.submit` | profile?, route?, session_id, submission_id, text | rejects: route | `data/chat/SocketChatTransport.kt:178` | GatewaySocket.call |
| missing required keys | `approval.respond` | choice, profile?, session_id | missing: execution_generation, prompt_id | `data/chat/SocketChatTransport.kt:198` | GatewaySocket.call |
| missing required keys | `session.interrupt` | profile?, session_id | missing: execution_generation | `data/chat/SocketChatTransport.kt:189` | GatewaySocket.call |
| refused value | `config.set` | key, profile?, session_id, value | refused: key="model" -> 4001 use_session_mutation_model (a model pick is session.mutate operation=model) (gateway/session_busy_controls.py) | `data/chat/SocketChatTransport.kt:247` | GatewaySocket.call |
| ok | `delegation.pause` | paused, profile? |  | `data/threads/ThreadsGateway.kt:60` | SocketThreadsGateway.call -> GatewaySocket.call |
| ok | `delegation.status` | profile? |  | `data/threads/ThreadsGateway.kt:57` | SocketThreadsGateway.call -> GatewaySocket.call |
| ok | `file.attach` | data_url, name, path, profile?, session_id |  | `data/chat/SocketChatTransport.kt:168` | GatewaySocket.call |
| ok | `gateway.ping` | (none) |  | `core/network/GatewaySocket.kt:165` | raw ws.send (no profile; any answering frame counts as alive) |
| ok | `gateway.ping` | (none) |  | `core/network/GatewaySocket.kt:281` | raw ws.send (no profile; any answering frame counts as alive) |
| ok | `projects.add_folder` | id, is_primary, label, path, profile? |  | `data/files/ProjectFolders.kt:162` | GatewaySocket.call |
| ok | `projects.archive` | id, profile?, restore? |  | `data/workspace/Workspace.kt:224` | GatewaySocket.call |
| ok | `projects.create` | description?, folders?, name, primary_path?, profile? |  | `data/files/ProjectFolders.kt:147` | GatewaySocket.call |
| ok | `projects.create` | description?, name, profile? |  | `data/workspace/Workspace.kt:213` | GatewaySocket.call |
| ok | `projects.delete` | id, profile? |  | `data/workspace/Workspace.kt:220` | GatewaySocket.call |
| ok | `projects.list` | profile? |  | `data/workspace/Workspace.kt:193` | GatewaySocket.call |
| ok | `projects.project_sessions` | profile?, project_id, session_limit |  | `data/workspace/Workspace.kt:247` | GatewaySocket.call |
| ok | `projects.project_sessions` | profile?, project_id, session_limit |  | `data/workspace/Workspace.kt:264` | GatewaySocket.call |
| ok | `session.create` | model?, profile?, project_id? |  | `data/chat/SocketChatTransport.kt:94` | GatewaySocket.call |
| ok | `session.resume` | defer_history, omit_messages, profile?, session_id |  | `data/chat/SocketChatTransport.kt:111` | GatewaySocket.call |
| ok | `subagent.interrupt` | profile?, session_id, subagent_id |  | `data/threads/ThreadsGateway.kt:74` | SocketThreadsGateway.call -> GatewaySocket.call |
| ok | `subagent.list` | profile?, session_id |  | `data/threads/ThreadsGateway.kt:55` | SocketThreadsGateway.call -> GatewaySocket.call |
| ok | `subagent.steer` | profile?, session_id, subagent_id, text |  | `data/threads/ThreadsGateway.kt:71` | SocketThreadsGateway.call -> GatewaySocket.call |
| ok | `subagent.tail` | profile?, session_id, subagent_id |  | `data/threads/ThreadsGateway.kt:65` | SocketThreadsGateway.call -> GatewaySocket.call |

Call-site paths are relative to `apps/android/app/src/main/java/com/ryderdavid/hermes/`.

### Details

- `approval.respond` at `data/chat/SocketChatTransport.kt:198`: `profile` is stripped by dispatch for this method; canonical override of a shared name: the canonical contract marks execution_generation, prompt_id required; dispatch leaves that refusal to the handler (e.g. session.interrupt without execution_generation answers 4001 stale_generation); canonical contract: unknown/missing keys answer 4001 invalid_params before the handler; handler requires exactly {choice, execution_generation, prompt_id, session_id} (gateway/session_controls.py); else 4001 invalid_params
- `assist.branch` at `data/assist/AssistClient.kt:113`: neither the session authority nor the legacy sidecar registers it: -32601
- `assist.capture` at `data/assist/AssistClient.kt:127`: neither the session authority nor the legacy sidecar registers it: -32601
- `assist.capture.save` at `data/assist/AssistClient.kt:138`: neither the session authority nor the legacy sidecar registers it: -32601; `body` is the local value at line 130
- `assist.merge_back` at `data/assist/AssistClient.kt:125`: neither the session authority nor the legacy sidecar registers it: -32601
- `assist.mindmap.expand` at `data/mindmap/GatewayMindMaps.kt:111`: neither the session authority nor the legacy sidecar registers it: -32601
- `assist.mindmap.from_chat` at `data/assist/AssistClient.kt:146`: neither the session authority nor the legacy sidecar registers it: -32601
- `assist.mindmap.from_chat` at `data/mindmap/GatewayMindMaps.kt:121`: neither the session authority nor the legacy sidecar registers it: -32601
- `assist.notes.delete` at `data/mindmap/GatewayMindMaps.kt:62`: neither the session authority nor the legacy sidecar registers it: -32601
- `assist.notes.get` at `data/mindmap/GatewayMindMaps.kt:40`: neither the session authority nor the legacy sidecar registers it: -32601
- `assist.notes.list` at `data/mindmap/GatewayMindMaps.kt:30`: neither the session authority nor the legacy sidecar registers it: -32601
- `assist.notes.put` at `data/mindmap/GatewayMindMaps.kt:47`: neither the session authority nor the legacy sidecar registers it: -32601
- `assist.settings.get` at `data/assist/AssistClient.kt:43`: neither the session authority nor the legacy sidecar registers it: -32601
- `assist.settings.set` at `data/assist/AssistClient.kt:59`: neither the session authority nor the legacy sidecar registers it: -32601; `changes` is a parameter of update(); keys from its 3 caller(s): data/assist/AssistClient.kt:63, data/assist/AssistClient.kt:65, data/assist/AssistClient.kt:67
- `assist.triage` at `data/assist/AssistClient.kt:103`: neither the session authority nor the legacy sidecar registers it: -32601; `params` is the local value at line 96
- `assist.wiki.search` at `data/assist/AssistClient.kt:77`: neither the session authority nor the legacy sidecar registers it: -32601
- `clarify.respond` at `data/chat/SocketChatTransport.kt:232`: `profile` is stripped by dispatch for this method; canonical contract: unknown/missing keys answer 4001 invalid_params before the handler; handler requires exactly {answer, execution_generation, prompt_id, session_id} (gateway/session_controls.py); else 4001 invalid_params; refused only when the app includes these conditional keys: question_id
- `client.capabilities` at `core/network/GatewaySocket.kt:264`: served by the legacy sidecar fallback (authority answers -32601 first); legacy dispatcher: unknown keys answer 4000; missing keys are the handler's to refuse; refused only when the app includes these conditional keys: surfaces; `surfaces` from ClientCapabilities.register at data/surfaces/SurfaceSettings.kt:60
- `config.set` at `data/chat/SocketChatTransport.kt:247`: canonical contract: unknown/missing keys answer 4001 invalid_params before the handler; handler refuses keys outside {key, profile, session_id, value} (gateway/session_tui_config.py); key="model" -> 4001 use_session_mutation_model (a model pick is session.mutate operation=model) (gateway/session_busy_controls.py)
- `delegation.pause` at `data/threads/ThreadsGateway.kt:60`: authority handler with a shared (TUI) contract: dispatch does not refuse keys; the handler owns its checks; handler refuses keys outside {paused, profile, session_id} (gateway/session_tui_ops.py)
- `delegation.status` at `data/threads/ThreadsGateway.kt:57`: served by the legacy sidecar fallback (authority answers -32601 first); legacy dispatcher: unknown keys answer 4000; missing keys are the handler's to refuse
- `epic_runs.card` at `data/boards/ProjectBoardClient.kt:41`: neither the session authority nor the legacy sidecar registers it: -32601
- `epic_runs.live` at `data/boards/ProjectBoardClient.kt:35`: neither the session authority nor the legacy sidecar registers it: -32601
- `file.attach` at `data/chat/SocketChatTransport.kt:168`: authority handler with a shared (TUI) contract: dispatch does not refuse keys; the handler owns its checks; handler refuses keys outside {data_url, name, path, profile, session_id, staged_upload} (gateway/session_ancillary.py)
- `gateway.ping` at `core/network/GatewaySocket.kt:165`: answered by the /api/ws read loop itself (tui_gateway/ws.py), params ignored
- `gateway.ping` at `core/network/GatewaySocket.kt:281`: answered by the /api/ws read loop itself (tui_gateway/ws.py), params ignored
- `kanban.thread.transcript` at `data/threads/ThreadsGateway.kt:113`: neither the session authority nor the legacy sidecar registers it: -32601; params built by scoped() at data/threads/ThreadsGateway.kt:50
- `kanban.threads` at `data/threads/ThreadsGateway.kt:98`: neither the session authority nor the legacy sidecar registers it: -32601; params built by scoped() at data/threads/ThreadsGateway.kt:50
- `keys.list` at `data/workspace/Workspace.kt:275`: neither the session authority nor the legacy sidecar registers it: -32601
- `keys.test` at `data/workspace/Workspace.kt:340`: neither the session authority nor the legacy sidecar registers it: -32601
- `projects.add_folder` at `data/files/ProjectFolders.kt:162`: served by the legacy sidecar fallback (authority answers -32601 first); legacy dispatcher: unknown keys answer 4000; missing keys are the handler's to refuse
- `projects.archive` at `data/workspace/Workspace.kt:224`: served by the legacy sidecar fallback (authority answers -32601 first); legacy dispatcher: unknown keys answer 4000; missing keys are the handler's to refuse
- `projects.beads` at `data/boards/ProjectBoardClient.kt:29`: neither the session authority nor the legacy sidecar registers it: -32601
- `projects.beads.issue` at `data/boards/ProjectBoardClient.kt:32`: neither the session authority nor the legacy sidecar registers it: -32601
- `projects.create` at `data/files/ProjectFolders.kt:147`: served by the legacy sidecar fallback (authority answers -32601 first); legacy dispatcher: unknown keys answer 4000; missing keys are the handler's to refuse
- `projects.create` at `data/workspace/Workspace.kt:213`: served by the legacy sidecar fallback (authority answers -32601 first); legacy dispatcher: unknown keys answer 4000; missing keys are the handler's to refuse
- `projects.delete` at `data/workspace/Workspace.kt:220`: served by the legacy sidecar fallback (authority answers -32601 first); legacy dispatcher: unknown keys answer 4000; missing keys are the handler's to refuse
- `projects.list` at `data/workspace/Workspace.kt:193`: served by the legacy sidecar fallback (authority answers -32601 first); legacy dispatcher: unknown keys answer 4000; missing keys are the handler's to refuse
- `projects.project_sessions` at `data/workspace/Workspace.kt:247`: served by the legacy sidecar fallback (authority answers -32601 first); legacy dispatcher: unknown keys answer 4000; missing keys are the handler's to refuse
- `projects.project_sessions` at `data/workspace/Workspace.kt:264`: served by the legacy sidecar fallback (authority answers -32601 first); legacy dispatcher: unknown keys answer 4000; missing keys are the handler's to refuse
- `prompt.submit` at `data/chat/SocketChatTransport.kt:178`: `profile` is stripped by dispatch for this method; canonical contract: unknown/missing keys answer 4001 invalid_params before the handler; refused only when the app includes these conditional keys: route
- `scope.decision.respond` at `data/chat/SocketChatTransport.kt:216`: neither the session authority nor the legacy sidecar registers it: -32601; `payload` is the local value at line 206
- `secret.respond` at `data/chat/SocketChatTransport.kt:203`: neither the session authority nor the legacy sidecar registers it: -32601
- `session.branch` at `data/chat/ChatController.kt:520`: the legacy sidecar has it, but ws_legacy_fallback refuses the fallback (session-owned namespace or process-global verb): -32601; `params` is the local value at line 512
- `session.branch_whole` at `data/chat/ChatController.kt:517`: the legacy sidecar has it, but ws_legacy_fallback refuses the fallback (session-owned namespace or process-global verb): -32601; `params` is the local value at line 512
- `session.create` at `data/chat/SocketChatTransport.kt:94`: `profile` is stripped by dispatch for this method; canonical contract: unknown/missing keys answer 4001 invalid_params before the handler
- `session.interrupt` at `data/chat/SocketChatTransport.kt:189`: `profile` is stripped by dispatch for this method; canonical override of a shared name: the canonical contract marks execution_generation required; dispatch leaves that refusal to the handler (e.g. session.interrupt without execution_generation answers 4001 stale_generation); canonical contract: unknown/missing keys answer 4001 invalid_params before the handler
- `session.mode.set` at `data/threads/ThreadsGateway.kt:90`: neither the session authority nor the legacy sidecar registers it: -32601; params built by scoped() at data/threads/ThreadsGateway.kt:50
- `session.resume` at `data/chat/SocketChatTransport.kt:111`: `profile` is stripped by dispatch for this method; canonical contract: unknown/missing keys answer 4001 invalid_params before the handler
- `session.workspace.move` at `ui/spaces/SpacesScreen.kt:278`: the legacy sidecar has it, but ws_legacy_fallback refuses the fallback (session-owned namespace or process-global verb): -32601
- `subagent.continue` at `data/threads/ThreadsGateway.kt:87`: neither the session authority nor the legacy sidecar registers it: -32601; params built by scoped() at data/threads/ThreadsGateway.kt:50
- `subagent.interrupt` at `data/threads/ThreadsGateway.kt:74`: authority handler with a shared (TUI) contract: dispatch does not refuse keys; the handler owns its checks; params built by scoped() at data/threads/ThreadsGateway.kt:50
- `subagent.list` at `data/threads/ThreadsGateway.kt:55`: authority handler with a shared (TUI) contract: dispatch does not refuse keys; the handler owns its checks; params built by scoped() at data/threads/ThreadsGateway.kt:50
- `subagent.reply` at `data/threads/ThreadsGateway.kt:77`: neither the session authority nor the legacy sidecar registers it: -32601; params built by scoped() at data/threads/ThreadsGateway.kt:50
- `subagent.steer` at `data/threads/ThreadsGateway.kt:71`: authority handler with a shared (TUI) contract: dispatch does not refuse keys; the handler owns its checks; params built by scoped() at data/threads/ThreadsGateway.kt:50
- `subagent.tail` at `data/threads/ThreadsGateway.kt:65`: authority handler with a shared (TUI) contract: dispatch does not refuse keys; the handler owns its checks; params built by scoped() at data/threads/ThreadsGateway.kt:50
- `subagent.transcript` at `data/threads/ThreadsGateway.kt:68`: neither the session authority nor the legacy sidecar registers it: -32601; params built by scoped() at data/threads/ThreadsGateway.kt:50
- `ui.canvas.apply` at `ui/artifacts/CanvasViews.kt:264`: neither the session authority nor the legacy sidecar registers it: -32601; params built by CanvasOps.applyParams() at data/surfaces/RendererWire.kt:137
- `ui.mcp.message` at `ui/mcp/McpAppViews.kt:123`: neither the session authority nor the legacy sidecar registers it: -32601; gesture_age_ms: put on both branches of an if/else; params built by McpViewDecision.messageParams() at data/surfaces/RendererWire.kt:313
- `ui.mcp.resource` at `ui/mcp/McpAppViews.kt:152`: neither the session authority nor the legacy sidecar registers it: -32601
- `ui.surface.action` at `data/surfaces/SurfaceActions.kt:33`: neither the session authority nor the legacy sidecar registers it: -32601; params built by SurfaceActionWire.params() at data/surfaces/SurfaceWire.kt:451; `params` is the local value at line 31
- `ui.surface.get` at `data/chat/ChatController.kt:171`: neither the session authority nor the legacy sidecar registers it: -32601

## Method-name forwarders (method passed through a variable)

| file:line | callee | known wrapper |
|---|---|---|
| `AppContainer.kt:49` | `assist.call(method, …)` | yes |
| `core/network/DashboardApi.kt:115` | `call(method, …)` | yes |
| `core/network/DashboardApi.kt:210` | `call(method, …)` | yes |
| `core/network/GatewayApi.kt:36` | `request(path, …)` | yes |
| `core/network/GatewaySocket.kt:267` | `call(method, …)` | yes |
| `data/assist/AssistClient.kt:37` | `rpc(method, …)` | yes |
| `data/boards/ProjectBoardClient.kt:47` | `socket.call(method, …)` | yes |
| `data/chat/ChatController.kt:97` | `transport.rpc(method, …)` | yes |
| `data/chat/ChatController.kt:178` | `transport.rpc(method, …)` | yes |
| `data/chat/ChatEvent.kt:75` | `rpc(method, …)` | yes |
| `data/chat/SocketChatTransport.kt:258` | `rpc(method, …)` | yes |
| `data/chat/SocketChatTransport.kt:261` | `socket.call(method, …)` | yes |
| `data/mindmap/GatewayMindMaps.kt:27` | `rpc(method, …)` | yes |
| `data/threads/ThreadsGateway.kt:48` | `socket.call(method, …)` | yes |
| `data/workspace/Workspace.kt:107` | `socket.call(method, …)` | yes |

## REST calls (live GET probe)

| host | app method | path | exists? | status | call site |
|---|---|---|---|---|---|
| API server :8642 | GET | `/api/model/options` | yes | 200 | `core/network/GatewayApi.kt:75` |
| API server :8642 | GET | `/api/sessions` | yes | 200 | `core/network/GatewayApi.kt:49` |
| API server :8642 | GET | `/api/sessions` | yes | 200 | `core/network/GatewayApi.kt:45` |
| API server :8642 | DELETE | `/api/sessions/$id` | yes (404 from the handler: placeholder id unknown) | 404 | `core/network/GatewayApi.kt:63` |
| API server :8642 | GET | `/api/sessions/$id` | yes (404 from the handler: placeholder id unknown) | 404 | `core/network/GatewayApi.kt:55` |
| API server :8642 | PATCH | `/api/sessions/$id` | yes (404 from the handler: placeholder id unknown) | 404 | `core/network/GatewayApi.kt:58` |
| API server :8642 | GET | `/api/sessions/$id/messages` | yes (404 from the handler: placeholder id unknown) | 404 | `core/network/GatewayApi.kt:71` |
| API server :8642 | GET | `/health` | yes | 200 | `core/network/GatewayApi.kt:42` |
| API server :8642 | POST | `/v1/chat/completions` | yes (405: path exists, GET not allowed) | 405 | `data/chat/SseChatTransport.kt:72` |
| API server :8642 | GET | `/v1/models` | yes | 200 | `core/network/GatewayApi.kt:78` |
| dashboard :9120 | GET | `/` | no (not in the gateway's OpenAPI route table) | 404 | `core/network/DashboardApi.kt:86` |
| dashboard :9120 | POST | `/api/auth/ws-ticket` | yes (POST) |  | `core/network/GatewaySocket.kt:219` |
| dashboard :9120 | GET | `/api/config` | yes (GET) | 200 | `core/network/DashboardApi.kt:171` |
| dashboard :9120 | GET | `/api/cron/jobs` | yes (GET) | 200 | `core/network/DashboardApi.kt:137` |
| dashboard :9120 | POST | `/api/cron/jobs` | yes (POST) |  | `core/network/DashboardApi.kt:140` |
| dashboard :9120 | DELETE | `/api/cron/jobs/$id` | yes (DELETE) |  | `core/network/DashboardApi.kt:156` |
| dashboard :9120 | PUT | `/api/cron/jobs/$id` | yes (PUT) |  | `core/network/DashboardApi.kt:146` |
| dashboard :9120 | POST | `/api/cron/jobs/$id/pause` | yes (POST) |  | `core/network/DashboardApi.kt:153` |
| dashboard :9120 | POST | `/api/cron/jobs/$id/resume` | yes (POST) |  | `core/network/DashboardApi.kt:154` |
| dashboard :9120 | GET | `/api/cron/jobs/$id/runs` | yes (GET) | 200 | `core/network/DashboardApi.kt:159` |
| dashboard :9120 | POST | `/api/cron/jobs/$id/trigger` | yes (POST) |  | `core/network/DashboardApi.kt:155` |
| dashboard :9120 | GET | `/api/files` | yes (GET) | 200 | `data/files/ProjectFolders.kt:71` |
| dashboard :9120 | GET | `/api/files` | yes (GET) | 200 | `data/files/ProjectFolders.kt:82` |
| dashboard :9120 | GET | `/api/files` | yes (GET) | 200 | `data/files/ProjectFolders.kt:91` |
| dashboard :9120 | GET | `/api/files` | yes (GET) | 200 | `data/files/RemoteFiles.kt:148` |
| dashboard :9120 | POST | `/api/files/mkdir` | yes (POST) |  | `data/files/ProjectFolders.kt:49` |
| dashboard :9120 | GET | `/api/fs/default-cwd` | yes (GET) | 200 | `data/files/RemoteFiles.kt:47` |
| dashboard :9120 | GET | `/api/fs/download` | yes (GET) | 422 | `data/files/RemoteFiles.kt:56` |
| dashboard :9120 | GET | `/api/fs/download` | yes (GET) | 422 | `data/surfaces/SurfaceDashboard.kt:47` |
| dashboard :9120 | GET | `/api/fs/list` | yes (GET) | 422 | `data/files/RemoteFiles.kt:50` |
| dashboard :9120 | GET | `/api/fs/read-text` | yes (GET) | 422 | `data/files/ProjectFolders.kt:73` |
| dashboard :9120 | GET | `/api/fs/read-text` | yes (GET) | 422 | `data/files/RemoteFiles.kt:53` |
| dashboard :9120 | POST | `/api/fs/write-text` | yes (POST) |  | `data/files/ProjectFolders.kt:70` |
| dashboard :9120 | POST | `/api/gemini/key/test` | no (not in the gateway's OpenAPI route table) |  | `data/gemini/GeminiRoutes.kt:163` |
| dashboard :9120 | GET | `/api/gemini/routes` | no (404 No such API endpoint) | 404 | `data/gemini/GeminiRoutes.kt:155` |
| dashboard :9120 | PUT | `/api/gemini/routes` | no (not in the gateway's OpenAPI route table) |  | `data/gemini/GeminiRoutes.kt:158` |
| dashboard :9120 | POST | `/api/gemini/ultra/signin/complete` | no (not in the gateway's OpenAPI route table) |  | `data/gemini/GeminiRoutes.kt:175` |
| dashboard :9120 | POST | `/api/gemini/ultra/signin/start` | no (not in the gateway's OpenAPI route table) |  | `data/gemini/GeminiRoutes.kt:171` |
| dashboard :9120 | POST | `/api/gemini/ultra/signout` | no (not in the gateway's OpenAPI route table) |  | `data/gemini/GeminiRoutes.kt:180` |
| dashboard :9120 | GET | `/api/mcp/servers` | yes (GET) | 200 | `data/surfaces/SurfaceDashboard.kt:37` |
| dashboard :9120 | GET | `/api/memory` | yes (GET) | 200 | `core/network/DashboardApi.kt:168` |
| dashboard :9120 | GET | `/api/model/info` | yes (GET) | 200 | `core/network/DashboardApi.kt:124` |
| dashboard :9120 | GET | `/api/model/options` | yes (GET) | 200 | `core/network/DashboardApi.kt:128` |
| dashboard :9120 | POST | `/api/model/set` | yes (POST) |  | `core/network/DashboardApi.kt:131` |
| dashboard :9120 | GET | `/api/push` | no (404 No such API endpoint) | 404 | `data/push/PushApi.kt:55` |
| dashboard :9120 | DELETE | `/api/push/devices/$deviceId` | no (not in the gateway's OpenAPI route table) |  | `data/push/PushApi.kt:68` |
| dashboard :9120 | PUT | `/api/push/devices/$deviceId` | no (not in the gateway's OpenAPI route table) |  | `data/push/PushApi.kt:63` |
| dashboard :9120 | GET | `/api/sessions` | yes (GET) | 200 | `core/network/DashboardApi.kt:200` |
| dashboard :9120 | GET | `/api/sessions/search` | yes (GET) | 200 | `core/network/DashboardApi.kt:193` |
| dashboard :9120 | GET | `/api/skills` | yes (GET) | 200 | `core/network/DashboardApi.kt:162` |
| dashboard :9120 | POST | `/auth/password-login` | yes (POST) |  | `core/network/DashboardApi.kt:67` |
