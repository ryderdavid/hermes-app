# Android app vs installed Hermes gateway: contract check

Gateway source: `/Users/ryder/.hermes/hermes-agent` (287 socket methods served). App call sites: 59 (51 methods). Failing (not gated): 0 call sites, methods: none. Analysis gaps: 0.

Key notation: `k?` = sent only under a condition (e.g. `profile?` when a profile is selected).

## Socket calls

| verdict | method | sent keys | problem keys | call site | route |
|---|---|---|---|---|---|
| unknown method (gated) | `assist.branch` | idempotency_key, profile?, session_id, text, title? |  | `data/assist/AssistClient.kt:118` | ChatAssist rpc = ChatController lambda -> SocketChatTransport.rpc -> GatewaySocket.call (adds session_id) |
| unknown method (gated) | `assist.capture` | profile?, session_id |  | `data/assist/AssistClient.kt:132` | ChatAssist rpc = ChatController lambda -> SocketChatTransport.rpc -> GatewaySocket.call (adds session_id) |
| unknown method (gated) | `assist.capture.save` | items, profile?, session_id |  | `data/assist/AssistClient.kt:143` | ChatAssist rpc = ChatController lambda -> SocketChatTransport.rpc -> GatewaySocket.call (adds session_id) |
| unknown method (gated) | `assist.merge_back` | parent_session_id, profile?, session_id |  | `data/assist/AssistClient.kt:130` | ChatAssist rpc = ChatController lambda -> SocketChatTransport.rpc -> GatewaySocket.call (adds session_id) |
| unknown method (gated) | `assist.mindmap.expand` | children, path, profile?, root, siblings |  | `data/mindmap/GatewayMindMaps.kt:111` | AppContainer.mindMapRpc -> AssistService.call -> GatewaySocket.call |
| unknown method (gated) | `assist.mindmap.from_chat` | profile?, session_id |  | `data/assist/AssistClient.kt:151` | ChatAssist rpc = ChatController lambda -> SocketChatTransport.rpc -> GatewaySocket.call (adds session_id) |
| unknown method (gated) | `assist.mindmap.from_chat` | profile?, session_id |  | `data/mindmap/GatewayMindMaps.kt:121` | AppContainer.mindMapRpc -> AssistService.call -> GatewaySocket.call |
| unknown method (gated) | `assist.notes.delete` | kind, name, profile? |  | `data/mindmap/GatewayMindMaps.kt:62` | GatewayMindMapStore.call -> AppContainer.mindMapRpc -> AssistService.call -> GatewaySocket.call |
| unknown method (gated) | `assist.notes.get` | kind, name, profile? | live: -32601 unknown_method | `data/mindmap/GatewayMindMaps.kt:40` | GatewayMindMapStore.call -> AppContainer.mindMapRpc -> AssistService.call -> GatewaySocket.call |
| unknown method (gated) | `assist.notes.list` | kind, profile? | live: -32601 unknown_method | `data/mindmap/GatewayMindMaps.kt:30` | GatewayMindMapStore.call -> AppContainer.mindMapRpc -> AssistService.call -> GatewaySocket.call |
| unknown method (gated) | `assist.notes.put` | base_hash?, content, kind, name, profile? |  | `data/mindmap/GatewayMindMaps.kt:47` | GatewayMindMapStore.call -> AppContainer.mindMapRpc -> AssistService.call -> GatewaySocket.call |
| unknown method (gated) | `assist.settings.get` | profile? | live: -32601 unknown_method | `data/assist/AssistClient.kt:43` | AssistService rpc = Workspace lambda -> GatewaySocket.call |
| unknown method (gated) | `assist.settings.set` | capture?, enrich?, profile?, route? |  | `data/assist/AssistClient.kt:64` | AssistService rpc = Workspace lambda -> GatewaySocket.call |
| unknown method (gated) | `assist.triage` | attachments, code_session, profile?, session_id, text, want |  | `data/assist/AssistClient.kt:108` | ChatAssist rpc = ChatController lambda -> SocketChatTransport.rpc -> GatewaySocket.call (adds session_id) |
| unknown method (gated) | `assist.wiki.search` | limit, profile?, query | live: -32601 unknown_method | `data/assist/AssistClient.kt:82` | AssistService rpc = Workspace lambda -> GatewaySocket.call |
| unknown method (gated) | `kanban.threads` | cursor?, profile?, session_id | live: -32601 unknown_method | `data/threads/ThreadsGateway.kt:97` | SocketThreadsGateway.call -> GatewaySocket.call |
| unknown method (gated) | `keys.list` | profile? | live: -32601 unknown_method | `data/workspace/Workspace.kt:488` | GatewaySocket.call |
| unknown method (gated) | `keys.test` | id, profile? |  | `data/workspace/Workspace.kt:599` | GatewaySocket.call |
| unknown method (gated) | `scope.decision.respond` | chosen_project_id?, decision, profile?, request_id, revision?, session_id |  | `data/chat/SocketChatTransport.kt:324` | GatewaySocket.call |
| unknown method (gated) | `session.mode.set` | coordinator, profile?, session_id |  | `data/threads/ThreadsGateway.kt:89` | SocketThreadsGateway.call -> GatewaySocket.call |
| unknown method (gated) | `subagent.continue` | profile?, session_id, subagent_id, text |  | `data/threads/ThreadsGateway.kt:86` | SocketThreadsGateway.call -> GatewaySocket.call |
| unknown method (gated) | `subagent.reply` | answered_by, profile?, question_id, session_id, subagent_id, text |  | `data/threads/ThreadsGateway.kt:76` | SocketThreadsGateway.call -> GatewaySocket.call |
| unknown method (gated) | `subagent.transcript` | profile?, session_id, subagent_id | live: -32601 unknown_method | `data/threads/ThreadsGateway.kt:67` | SocketThreadsGateway.call -> GatewaySocket.call |
| unknown method (gated) | `ui.canvas.apply` | base_revision, ops, profile?, request_id, session_id, surface_id |  | `ui/artifacts/CanvasViews.kt:264` | SurfaceEnv.rpc = ChatController::surfaceRpc -> SocketChatTransport.rpc (adds session_id) |
| unknown method (gated) | `ui.mcp.message` | gesture_age_ms, host_context, message, profile?, session_id, surface_id |  | `ui/mcp/McpAppViews.kt:123` | SurfaceEnv.rpc = ChatController::surfaceRpc -> SocketChatTransport.rpc (adds session_id) |
| unknown method (gated) | `ui.mcp.resource` | profile?, session_id, surface_id |  | `ui/mcp/McpAppViews.kt:152` | SurfaceEnv.rpc = ChatController::surfaceRpc -> SocketChatTransport.rpc (adds session_id) |
| unknown method (gated) | `ui.surface.action` | action, context, profile?, request_id, revision, session_id, surface_id |  | `data/surfaces/SurfaceActions.kt:33` | SurfaceActions.rpc = ChatController::surfaceRpc -> SocketChatTransport.rpc (adds session_id) |
| unknown method (gated) | `ui.surface.get` | profile?, session_id, surface_id | live: -32601 unknown_method | `data/chat/ChatController.kt:176` | ChatController.surfaceRpc -> SocketChatTransport.rpc -> GatewaySocket.call (adds session_id) |
| ok | `approval.respond` | choice, execution_generation, profile?, prompt_id, session_id |  | `data/chat/SocketChatTransport.kt:297` | GatewaySocket.call |
| ok | `clarify.respond` | answer, execution_generation, profile?, prompt_id, session_id |  | `data/chat/SocketChatTransport.kt:341` | GatewaySocket.call |
| ok | `client.capabilities` | server_requests |  | `core/network/GatewaySocket.kt:278` | GatewaySocket.call (connect) (scoped = false) |
| ok | `client.capabilities` | client |  | `core/network/GatewaySocket.kt:281` | GatewaySocket.call (connect) (scoped = false) |
| ok | `delegation.pause` | paused, profile? |  | `data/threads/ThreadsGateway.kt:59` | SocketThreadsGateway.call -> GatewaySocket.call |
| ok | `delegation.status` | profile? |  | `data/threads/ThreadsGateway.kt:56` | SocketThreadsGateway.call -> GatewaySocket.call |
| ok | `file.attach` | data_url, name, path, profile?, session_id |  | `data/chat/SocketChatTransport.kt:184` | GatewaySocket.call |
| ok | `gateway.ping` | (none) |  | `core/network/GatewaySocket.kt:176` | raw ws.send (no profile; any answering frame counts as alive) |
| ok | `gateway.ping` | (none) |  | `core/network/GatewaySocket.kt:300` | raw ws.send (no profile; any answering frame counts as alive) |
| ok | `projects.add_folder` | id, is_primary, label, path, profile? |  | `data/files/ProjectFolders.kt:162` | GatewaySocket.call |
| ok | `projects.archive` | id, profile?, restore? |  | `data/workspace/Workspace.kt:433` | GatewaySocket.call |
| ok | `projects.create` | description?, folders?, name, primary_path?, profile? |  | `data/files/ProjectFolders.kt:147` | GatewaySocket.call |
| ok | `projects.create` | description?, name, profile? |  | `data/workspace/Workspace.kt:422` | GatewaySocket.call |
| ok | `projects.delete` | id, profile? |  | `data/workspace/Workspace.kt:429` | GatewaySocket.call |
| ok | `projects.list` | profile? |  | `data/workspace/Workspace.kt:402` | GatewaySocket.call |
| ok | `projects.project_sessions` | profile?, project_id, session_limit |  | `data/workspace/Workspace.kt:456` | GatewaySocket.call |
| ok | `projects.project_sessions` | profile?, project_id, session_limit |  | `data/workspace/Workspace.kt:477` | GatewaySocket.call |
| ok | `prompt.submit` | clarify_batch, profile?, session_id, submission_id, text |  | `data/chat/SocketChatTransport.kt:197` | GatewaySocket.call |
| ok | `session.active_list` | profile? |  | `data/workspace/Workspace.kt:127` | GatewaySocket.call |
| ok | `session.create` | model?, profile?, project_id? |  | `data/chat/SocketChatTransport.kt:100` | GatewaySocket.call |
| ok | `session.interrupt` | execution_generation, profile?, session_id |  | `data/chat/SocketChatTransport.kt:215` | GatewaySocket.call |
| ok | `session.mutate` | expected_generation, expected_revision, operation, payload, profile?, request_id, session_id |  | `data/chat/SocketChatTransport.kt:275` | GatewaySocket.call |
| ok | `session.mutate` | expected_generation, expected_revision, operation, payload, profile?, request_id, session_id |  | `data/workspace/Workspace.kt:581` | GatewaySocket.call |
| ok | `session.resume` | defer_history, omit_messages, profile?, session_id |  | `data/chat/SocketChatTransport.kt:118` | GatewaySocket.call |
| ok | `session.resume` | defer_history, omit_messages, profile?, session_id |  | `data/chat/SocketChatTransport.kt:248` | GatewaySocket.call |
| ok | `session.resume` | omit_messages, profile?, session_id |  | `data/workspace/Workspace.kt:578` | GatewaySocket.call |
| ok | `session.steer` | execution_generation, profile?, session_id, text |  | `data/chat/SocketChatTransport.kt:226` | GatewaySocket.call |
| ok | `subagent.interrupt` | profile?, session_id, subagent_id |  | `data/threads/ThreadsGateway.kt:73` | SocketThreadsGateway.call -> GatewaySocket.call |
| ok | `subagent.list` | profile?, session_id |  | `data/threads/ThreadsGateway.kt:54` | SocketThreadsGateway.call -> GatewaySocket.call |
| ok | `subagent.steer` | profile?, session_id, subagent_id, text |  | `data/threads/ThreadsGateway.kt:70` | SocketThreadsGateway.call -> GatewaySocket.call |
| ok | `subagent.tail` | profile?, session_id, subagent_id |  | `data/threads/ThreadsGateway.kt:64` | SocketThreadsGateway.call -> GatewaySocket.call |

Call-site paths are relative to `app/src/main/java/com/ryderdavid/hermes/`.

### Details

- `approval.respond` at `data/chat/SocketChatTransport.kt:297`: `profile` is stripped by dispatch for this method; canonical contract: unknown/missing keys answer 4001 invalid_params before the handler; handler requires exactly {choice, execution_generation, prompt_id, session_id} (gateway/session_controls.py); else 4001 invalid_params
- `assist.branch` at `data/assist/AssistClient.kt:118`: neither the session authority nor the legacy sidecar registers it: -32601
- `assist.capture` at `data/assist/AssistClient.kt:132`: neither the session authority nor the legacy sidecar registers it: -32601
- `assist.capture.save` at `data/assist/AssistClient.kt:143`: neither the session authority nor the legacy sidecar registers it: -32601; `body` is the local value at line 135
- `assist.merge_back` at `data/assist/AssistClient.kt:130`: neither the session authority nor the legacy sidecar registers it: -32601
- `assist.mindmap.expand` at `data/mindmap/GatewayMindMaps.kt:111`: neither the session authority nor the legacy sidecar registers it: -32601
- `assist.mindmap.from_chat` at `data/assist/AssistClient.kt:151`: neither the session authority nor the legacy sidecar registers it: -32601
- `assist.mindmap.from_chat` at `data/mindmap/GatewayMindMaps.kt:121`: neither the session authority nor the legacy sidecar registers it: -32601
- `assist.notes.delete` at `data/mindmap/GatewayMindMaps.kt:62`: neither the session authority nor the legacy sidecar registers it: -32601
- `assist.notes.get` at `data/mindmap/GatewayMindMaps.kt:40`: neither the session authority nor the legacy sidecar registers it: -32601
- `assist.notes.list` at `data/mindmap/GatewayMindMaps.kt:30`: neither the session authority nor the legacy sidecar registers it: -32601
- `assist.notes.put` at `data/mindmap/GatewayMindMaps.kt:47`: neither the session authority nor the legacy sidecar registers it: -32601
- `assist.settings.get` at `data/assist/AssistClient.kt:43`: neither the session authority nor the legacy sidecar registers it: -32601
- `assist.settings.set` at `data/assist/AssistClient.kt:64`: neither the session authority nor the legacy sidecar registers it: -32601; `changes` is a parameter of update(); keys from its 3 caller(s): data/assist/AssistClient.kt:68, data/assist/AssistClient.kt:70, data/assist/AssistClient.kt:72
- `assist.triage` at `data/assist/AssistClient.kt:108`: neither the session authority nor the legacy sidecar registers it: -32601; `params` is the local value at line 101
- `assist.wiki.search` at `data/assist/AssistClient.kt:82`: neither the session authority nor the legacy sidecar registers it: -32601
- `clarify.respond` at `data/chat/SocketChatTransport.kt:341`: `profile` is stripped by dispatch for this method; canonical contract: unknown/missing keys answer 4001 invalid_params before the handler; handler requires exactly {answer, execution_generation, prompt_id, session_id} (gateway/session_controls.py); else 4001 invalid_params
- `client.capabilities` at `core/network/GatewaySocket.kt:278`: served by the legacy sidecar fallback (authority answers -32601 first); legacy dispatcher: unknown keys answer 4000; missing keys are the handler's to refuse
- `client.capabilities` at `core/network/GatewaySocket.kt:281`: served by the legacy sidecar fallback (authority answers -32601 first); legacy dispatcher: unknown keys answer 4000; missing keys are the handler's to refuse
- `delegation.pause` at `data/threads/ThreadsGateway.kt:59`: authority handler with a shared (TUI) contract: dispatch does not refuse keys; the handler owns its checks; handler refuses keys outside {paused, profile, session_id} (gateway/session_tui_ops.py)
- `delegation.status` at `data/threads/ThreadsGateway.kt:56`: served by the legacy sidecar fallback (authority answers -32601 first); legacy dispatcher: unknown keys answer 4000; missing keys are the handler's to refuse
- `file.attach` at `data/chat/SocketChatTransport.kt:184`: authority handler with a shared (TUI) contract: dispatch does not refuse keys; the handler owns its checks; handler refuses keys outside {data_url, name, path, profile, session_id, staged_upload} (gateway/session_ancillary.py)
- `gateway.ping` at `core/network/GatewaySocket.kt:176`: answered by the /api/ws read loop itself (tui_gateway/ws.py), params ignored
- `gateway.ping` at `core/network/GatewaySocket.kt:300`: answered by the /api/ws read loop itself (tui_gateway/ws.py), params ignored
- `kanban.threads` at `data/threads/ThreadsGateway.kt:97`: neither the session authority nor the legacy sidecar registers it: -32601; params built by scoped() at data/threads/ThreadsGateway.kt:49
- `keys.list` at `data/workspace/Workspace.kt:488`: neither the session authority nor the legacy sidecar registers it: -32601
- `keys.test` at `data/workspace/Workspace.kt:599`: neither the session authority nor the legacy sidecar registers it: -32601
- `projects.add_folder` at `data/files/ProjectFolders.kt:162`: served by the legacy sidecar fallback (authority answers -32601 first); legacy dispatcher: unknown keys answer 4000; missing keys are the handler's to refuse
- `projects.archive` at `data/workspace/Workspace.kt:433`: served by the legacy sidecar fallback (authority answers -32601 first); legacy dispatcher: unknown keys answer 4000; missing keys are the handler's to refuse
- `projects.create` at `data/files/ProjectFolders.kt:147`: served by the legacy sidecar fallback (authority answers -32601 first); legacy dispatcher: unknown keys answer 4000; missing keys are the handler's to refuse
- `projects.create` at `data/workspace/Workspace.kt:422`: served by the legacy sidecar fallback (authority answers -32601 first); legacy dispatcher: unknown keys answer 4000; missing keys are the handler's to refuse
- `projects.delete` at `data/workspace/Workspace.kt:429`: served by the legacy sidecar fallback (authority answers -32601 first); legacy dispatcher: unknown keys answer 4000; missing keys are the handler's to refuse
- `projects.list` at `data/workspace/Workspace.kt:402`: served by the legacy sidecar fallback (authority answers -32601 first); legacy dispatcher: unknown keys answer 4000; missing keys are the handler's to refuse
- `projects.project_sessions` at `data/workspace/Workspace.kt:456`: served by the legacy sidecar fallback (authority answers -32601 first); legacy dispatcher: unknown keys answer 4000; missing keys are the handler's to refuse
- `projects.project_sessions` at `data/workspace/Workspace.kt:477`: served by the legacy sidecar fallback (authority answers -32601 first); legacy dispatcher: unknown keys answer 4000; missing keys are the handler's to refuse
- `prompt.submit` at `data/chat/SocketChatTransport.kt:197`: `profile` is stripped by dispatch for this method; canonical contract: unknown/missing keys answer 4001 invalid_params before the handler
- `scope.decision.respond` at `data/chat/SocketChatTransport.kt:324`: neither the session authority nor the legacy sidecar registers it: -32601; `payload` is the local value at line 314
- `session.active_list` at `data/workspace/Workspace.kt:127`: authority handler with a shared (TUI) contract: dispatch does not refuse keys; the handler owns its checks; handler refuses keys outside {current_session_id, profile} (gateway/session_active_list.py)
- `session.create` at `data/chat/SocketChatTransport.kt:100`: `profile` is stripped by dispatch for this method; canonical contract: unknown/missing keys answer 4001 invalid_params before the handler
- `session.interrupt` at `data/chat/SocketChatTransport.kt:215`: `profile` is stripped by dispatch for this method; canonical contract: unknown/missing keys answer 4001 invalid_params before the handler
- `session.mode.set` at `data/threads/ThreadsGateway.kt:89`: neither the session authority nor the legacy sidecar registers it: -32601; params built by scoped() at data/threads/ThreadsGateway.kt:49
- `session.mutate` at `data/chat/SocketChatTransport.kt:275`: `profile` is stripped by dispatch for this method; canonical contract: unknown/missing keys answer 4001 invalid_params before the handler
- `session.mutate` at `data/workspace/Workspace.kt:581`: `profile` is stripped by dispatch for this method; canonical contract: unknown/missing keys answer 4001 invalid_params before the handler
- `session.resume` at `data/chat/SocketChatTransport.kt:118`: `profile` is stripped by dispatch for this method; canonical contract: unknown/missing keys answer 4001 invalid_params before the handler
- `session.resume` at `data/chat/SocketChatTransport.kt:248`: `profile` is stripped by dispatch for this method; canonical contract: unknown/missing keys answer 4001 invalid_params before the handler
- `session.resume` at `data/workspace/Workspace.kt:578`: `profile` is stripped by dispatch for this method; canonical contract: unknown/missing keys answer 4001 invalid_params before the handler
- `session.steer` at `data/chat/SocketChatTransport.kt:226`: canonical contract: unknown/missing keys answer 4001 invalid_params before the handler; handler refuses keys outside {execution_generation, profile, session_id, text, voice_aside} (gateway/session_busy_controls.py)
- `subagent.continue` at `data/threads/ThreadsGateway.kt:86`: neither the session authority nor the legacy sidecar registers it: -32601; params built by scoped() at data/threads/ThreadsGateway.kt:49
- `subagent.interrupt` at `data/threads/ThreadsGateway.kt:73`: authority handler with a shared (TUI) contract: dispatch does not refuse keys; the handler owns its checks; params built by scoped() at data/threads/ThreadsGateway.kt:49
- `subagent.list` at `data/threads/ThreadsGateway.kt:54`: authority handler with a shared (TUI) contract: dispatch does not refuse keys; the handler owns its checks; params built by scoped() at data/threads/ThreadsGateway.kt:49
- `subagent.reply` at `data/threads/ThreadsGateway.kt:76`: neither the session authority nor the legacy sidecar registers it: -32601; params built by scoped() at data/threads/ThreadsGateway.kt:49
- `subagent.steer` at `data/threads/ThreadsGateway.kt:70`: authority handler with a shared (TUI) contract: dispatch does not refuse keys; the handler owns its checks; params built by scoped() at data/threads/ThreadsGateway.kt:49
- `subagent.tail` at `data/threads/ThreadsGateway.kt:64`: authority handler with a shared (TUI) contract: dispatch does not refuse keys; the handler owns its checks; params built by scoped() at data/threads/ThreadsGateway.kt:49
- `subagent.transcript` at `data/threads/ThreadsGateway.kt:67`: neither the session authority nor the legacy sidecar registers it: -32601; params built by scoped() at data/threads/ThreadsGateway.kt:49
- `ui.canvas.apply` at `ui/artifacts/CanvasViews.kt:264`: neither the session authority nor the legacy sidecar registers it: -32601; params built by CanvasOps.applyParams() at data/surfaces/RendererWire.kt:137
- `ui.mcp.message` at `ui/mcp/McpAppViews.kt:123`: neither the session authority nor the legacy sidecar registers it: -32601; gesture_age_ms: put on both branches of an if/else; params built by McpViewDecision.messageParams() at data/surfaces/RendererWire.kt:313
- `ui.mcp.resource` at `ui/mcp/McpAppViews.kt:152`: neither the session authority nor the legacy sidecar registers it: -32601
- `ui.surface.action` at `data/surfaces/SurfaceActions.kt:33`: neither the session authority nor the legacy sidecar registers it: -32601; params built by SurfaceActionWire.params() at data/surfaces/SurfaceWire.kt:451; `params` is the local value at line 31
- `ui.surface.get` at `data/chat/ChatController.kt:176`: neither the session authority nor the legacy sidecar registers it: -32601

## Method-name forwarders (method passed through a variable)

| file:line | callee | known wrapper |
|---|---|---|
| `AppContainer.kt:53` | `assist.call(method, …)` | yes |
| `core/network/DashboardApi.kt:139` | `call(method, …)` | yes |
| `core/network/DashboardApi.kt:256` | `call(method, …)` | yes |
| `core/network/GatewayApi.kt:36` | `request(path, …)` | yes |
| `core/network/GatewaySocket.kt:284` | `call(method, …)` | yes |
| `data/assist/AssistClient.kt:37` | `rpc(method, …)` | yes |
| `data/chat/ChatController.kt:102` | `transport.rpc(method, …)` | yes |
| `data/chat/ChatController.kt:183` | `transport.rpc(method, …)` | yes |
| `data/chat/ChatEvent.kt:82` | `rpc(method, …)` | yes |
| `data/chat/SocketChatTransport.kt:391` | `rpc(method, …)` | yes |
| `data/chat/SocketChatTransport.kt:394` | `socket.call(method, …)` | yes |
| `data/kanban/KanbanClient.kt:27` | `request(method, …)` | yes |
| `data/mindmap/GatewayMindMaps.kt:27` | `rpc(method, …)` | yes |
| `data/threads/ThreadsGateway.kt:47` | `socket.call(method, …)` | yes |
| `data/workspace/Workspace.kt:265` | `socket.call(method, …)` | yes |

## REST calls (live GET probe)

| host | app method | path | exists? | status | call site |
|---|---|---|---|---|---|
| API server :8642 | GET | `/api/model/options` | yes | 200 | `core/network/GatewayApi.kt:80` |
| API server :8642 | GET | `/api/sessions` | yes | 200 | `core/network/GatewayApi.kt:49` |
| API server :8642 | GET | `/api/sessions` | yes | 200 | `core/network/GatewayApi.kt:45` |
| API server :8642 | DELETE | `/api/sessions/$id` | yes (404 from the handler: placeholder id unknown) | 404 | `core/network/GatewayApi.kt:68` |
| API server :8642 | GET | `/api/sessions/$id` | yes (404 from the handler: placeholder id unknown) | 404 | `core/network/GatewayApi.kt:55` |
| API server :8642 | PATCH | `/api/sessions/$id` | yes (404 from the handler: placeholder id unknown) | 404 | `core/network/GatewayApi.kt:58` |
| API server :8642 | PATCH | `/api/sessions/$id` | yes (404 from the handler: placeholder id unknown) | 404 | `core/network/GatewayApi.kt:63` |
| API server :8642 | GET | `/api/sessions/$id/messages` | yes (404 from the handler: placeholder id unknown) | 404 | `core/network/GatewayApi.kt:76` |
| API server :8642 | GET | `/health` | yes | 200 | `core/network/GatewayApi.kt:42` |
| API server :8642 | POST | `/v1/chat/completions` | yes (405: path exists, GET not allowed) | 405 | `data/chat/SseChatTransport.kt:72` |
| API server :8642 | GET | `/v1/models` | yes | 200 | `core/network/GatewayApi.kt:83` |
| dashboard :9120 | GET | `/` | no (not in the gateway's OpenAPI route table) | 404 | `core/network/DashboardApi.kt:106` |
| dashboard :9120 | POST | `/api/auth/ws-ticket` | yes (POST) |  | `core/network/GatewaySocket.kt:232` |
| dashboard :9120 | GET | `/api/config` | yes (GET) | 200 | `core/network/DashboardApi.kt:195` |
| dashboard :9120 | GET | `/api/cron/jobs` | yes (GET) | 200 | `core/network/DashboardApi.kt:161` |
| dashboard :9120 | POST | `/api/cron/jobs` | yes (POST) |  | `core/network/DashboardApi.kt:164` |
| dashboard :9120 | DELETE | `/api/cron/jobs/$id` | yes (DELETE) |  | `core/network/DashboardApi.kt:180` |
| dashboard :9120 | PUT | `/api/cron/jobs/$id` | yes (PUT) |  | `core/network/DashboardApi.kt:170` |
| dashboard :9120 | POST | `/api/cron/jobs/$id/pause` | yes (POST) |  | `core/network/DashboardApi.kt:177` |
| dashboard :9120 | POST | `/api/cron/jobs/$id/resume` | yes (POST) |  | `core/network/DashboardApi.kt:178` |
| dashboard :9120 | GET | `/api/cron/jobs/$id/runs` | yes (GET) | 200 | `core/network/DashboardApi.kt:183` |
| dashboard :9120 | POST | `/api/cron/jobs/$id/trigger` | yes (POST) |  | `core/network/DashboardApi.kt:179` |
| dashboard :9120 | DELETE | `/api/env` | yes (DELETE) |  | `data/providers/ProviderAccounts.kt:129` |
| dashboard :9120 | GET | `/api/env` | yes (GET) | 200 | `data/providers/ProviderAccounts.kt:105` |
| dashboard :9120 | PUT | `/api/env` | yes (PUT) |  | `data/providers/ProviderAccounts.kt:123` |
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
| dashboard :9120 | GET | `/api/gemini/routes` | no (404 No such API endpoint) | 404 | `data/workspace/Workspace.kt:561` |
| dashboard :9120 | PUT | `/api/gemini/routes` | no (not in the gateway's OpenAPI route table) |  | `data/gemini/GeminiRoutes.kt:158` |
| dashboard :9120 | POST | `/api/gemini/ultra/signin/complete` | no (not in the gateway's OpenAPI route table) |  | `data/gemini/GeminiRoutes.kt:175` |
| dashboard :9120 | POST | `/api/gemini/ultra/signin/start` | no (not in the gateway's OpenAPI route table) |  | `data/gemini/GeminiRoutes.kt:171` |
| dashboard :9120 | POST | `/api/gemini/ultra/signout` | no (not in the gateway's OpenAPI route table) |  | `data/gemini/GeminiRoutes.kt:180` |
| dashboard :9120 | GET | `/api/git/worktrees` | yes (GET) | 422 | `ui/chat/ChatViewModel.kt:209` |
| dashboard :9120 | GET | `/api/mcp/servers` | yes (GET) | 200 | `data/surfaces/SurfaceDashboard.kt:37` |
| dashboard :9120 | GET | `/api/memory` | yes (GET) | 200 | `core/network/DashboardApi.kt:192` |
| dashboard :9120 | GET | `/api/model/info` | yes (GET) | 200 | `core/network/DashboardApi.kt:148` |
| dashboard :9120 | GET | `/api/model/options` | yes (GET) | 200 | `core/network/DashboardApi.kt:152` |
| dashboard :9120 | POST | `/api/model/set` | yes (POST) |  | `core/network/DashboardApi.kt:155` |
| dashboard :9120 | GET | `/api/plugins/atlas-intelligent-ui/canvases` | yes (GET) | 200 | `data/pluginui/PluginUiApi.kt:87` |
| dashboard :9120 | GET | `/api/plugins/atlas-intelligent-ui/canvases/${seg(canvasId)}` | yes (GET) | 404 | `data/pluginui/PluginUiApi.kt:90` |
| dashboard :9120 | GET | `/api/plugins/atlas-intelligent-ui/canvases/${seg(canvasId)}/draft` | yes (GET) | 200 | `data/pluginui/PluginUiApi.kt:101` |
| dashboard :9120 | PUT | `/api/plugins/atlas-intelligent-ui/canvases/${seg(canvasId)}/draft` | yes (PUT) |  | `data/pluginui/PluginUiApi.kt:107` |
| dashboard :9120 | GET | `/api/plugins/atlas-intelligent-ui/canvases/${seg(canvasId)}/export` | yes (GET) | 404 | `data/pluginui/PluginUiApi.kt:97` |
| dashboard :9120 | GET | `/api/plugins/hermes-rich-ui/cards/${seg(cardId)}` | yes (GET) | 404 | `data/pluginui/PluginUiApi.kt:78` |
| dashboard :9120 | GET | `/api/plugins/hermes-rich-ui/views` | yes (GET) | 200 | `data/pluginui/PluginUiApi.kt:84` |
| dashboard :9120 | GET | `/api/plugins/mock-review/reviews` | yes (GET) | 200 | `data/pluginui/PluginUiApi.kt:116` |
| dashboard :9120 | GET | `/api/plugins/mock-review/reviews/${seg(reviewId)}/view` | yes (GET) | 404 | `data/pluginui/PluginUiApi.kt:123` |
| dashboard :9120 | GET | `/api/plugins/open-design/projects` | yes (GET) | 200 | `data/pluginui/PluginUiApi.kt:129` |
| dashboard :9120 | GET | `/api/plugins/open-design/projects/${seg(projectId)}/preview` | yes (GET) | 404 | `data/pluginui/PluginUiApi.kt:143` |
| dashboard :9120 | GET | `/api/providers/oauth` | yes (GET) | 200 | `data/providers/ProviderAccounts.kt:55` |
| dashboard :9120 | DELETE | `/api/providers/oauth/$providerId` | yes (DELETE) |  | `data/providers/ProviderAccounts.kt:100` |
| dashboard :9120 | GET | `/api/providers/oauth/$providerId/poll/$sessionId` | yes (GET) | 404 | `data/providers/ProviderAccounts.kt:83` |
| dashboard :9120 | POST | `/api/providers/oauth/$providerId/start` | yes (POST) |  | `data/providers/ProviderAccounts.kt:72` |
| dashboard :9120 | POST | `/api/providers/oauth/$providerId/submit` | yes (POST) |  | `data/providers/ProviderAccounts.kt:89` |
| dashboard :9120 | DELETE | `/api/providers/oauth/sessions/$sessionId` | yes (DELETE) |  | `data/providers/ProviderAccounts.kt:96` |
| dashboard :9120 | GET | `/api/sessions` | yes (GET) | 200 | `core/network/DashboardApi.kt:232` |
| dashboard :9120 | GET | `/api/sessions` | yes (GET) | 200 | `core/network/DashboardApi.kt:240` |
| dashboard :9120 | GET | `/api/sessions/search` | yes (GET) | 200 | `core/network/DashboardApi.kt:217` |
| dashboard :9120 | GET | `/api/skills` | yes (GET) | 200 | `core/network/DashboardApi.kt:186` |
| dashboard :9120 | POST | `/auth/password-login` | yes (POST) |  | `core/network/DashboardApi.kt:79` |
