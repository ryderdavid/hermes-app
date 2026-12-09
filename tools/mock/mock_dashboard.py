"""Fake Hermes dashboard + desktop WebSocket gateway (proxied mode, no auth). Test data only."""
import asyncio, json, sys, time, itertools, http
from urllib.parse import urlparse, parse_qs
import base64, hashlib, struct

now = time.time()
CRON = [
  {"id": "j1", "name": "Morning digest", "prompt": "Summarise overnight repo activity", "schedule": {"expr": "0 8 * * *", "display": "Every day at 08:00"},
   "state": "scheduled", "last_run_at": now - 80000, "next_run_at": now + 6000},
  {"id": "j2", "name": "Disk check", "prompt": "Check free disk space on the build box", "schedule": {"expr": "*/30 * * * *", "display": "Every 30 minutes"},
   "state": "paused", "last_run_at": now - 9000, "next_run_at": None},
]
SKILLS = [{"name": "web_search", "enabled": True, "description": "Search the web and read pages"},
          {"name": "github", "enabled": True, "description": "Issues, pull requests and CI"},
          {"name": "home_assistant", "enabled": False, "description": "Lights, climate and scenes"}]
MEMORY = {"entries": [{"target": "user", "content": "Prefers short answers that lead with the result."},
                      {"target": "memory", "content": "The build box is reachable over Tailscale."}]}
MODELS = {"providers": [{"slug": "anthropic", "name": "Anthropic", "models": ["claude-opus-5-5", "claude-sonnet-5-5"]},
                        {"slug": "local", "name": "Local", "models": [{"id": "qwen3", "display_name": "Qwen 3"}], "available": False, "unavailable_reason": "Server offline"}]}
PROJECTS = [{"id": "p1", "name": "Hermes app", "description": "Compose rewrite", "primary_path": "~/Code/hermes-material", "color": "#6750A4"}]
KEYS = [{"id": "k1", "display_name": "Anthropic", "owner": "anthropic", "status": "ok", "source": "env", "last4": "a1b2"},
        {"id": "k2", "display_name": "GitHub", "owner": "github", "status": "missing", "source": None, "last4": None}]

# ---- Agent-made UI (surfaces). A prompt containing one of these words makes the mock turn
# emit that kind: "surface" (A2UI form, streamed first), "chart" (Vega-Lite), "canvas",
# "mock" or "studio" (MockStudio), "mcp" (MCP App) and "html" (a MEDIA: HTML artifact).
import os
SURFACES = {}
MCP_SERVERS = [{"name": "github"}, {"name": "weather"}]
CATALOG = "https://github.com/ryderdavid/hermes-agent/a2ui/catalogs/hermes/v1.1/catalog.json"
DEMO_HTML = ("<!doctype html><html><head><title>Mock report</title><style>body{font-family:sans-serif;padding:16px}"
             ".bar{height:14px;background:#6750a4;border-radius:4px;margin:4px 0}</style></head><body>"
             "<h1>Build report</h1><p>Rendered offline in the T2 artifact view. Scripts run; the network is closed.</p>"
             "<div class=bar style='width:80%'></div><div class=bar style='width:55%'></div><div class=bar style='width:30%'></div>"
             "<p id=js>JavaScript did not run.</p><img src='https://example.com/x.png' alt='blocked remote image'>"
             "<script>document.getElementById('js').textContent='JavaScript ran at '+new Date().toLocaleTimeString();</script></body></html>")
MCP_VIEW_HTML = ("<!doctype html><html><body style='font-family:sans-serif;padding:12px'><h3>Weather (mock MCP App)</h3>"
                 "<p>Tomorrow: 14&deg;C, light rain.</p><button id=b>Send a message to Hermes</button><pre id=o></pre><script>"
                 "var o=document.getElementById('o');window.addEventListener('message',function(e){o.textContent='Host replied: '+JSON.stringify(e.data);});"
                 "document.getElementById('b').onclick=function(){window.parent.postMessage({jsonrpc:'2.0',id:1,method:'ui/message',"
                 "params:{role:'user',content:{type:'text',text:'What should I wear?'}}},'*');};</script></body></html>")

def _mock_tree():
    here = os.path.dirname(os.path.abspath(__file__))
    try:
        with open(os.path.join(here, "../../../web/mock_studio/test/fixtures/coordinator_threads.json")) as f:
            d = json.load(f); return d["tree"], d["rules"]
    except OSError:
        return [{"tag": "h1", "attrs": {"class": "screen-title", "data-mid": "title"}, "children": ["Mock screen"]}], []

def surface_kind(text):
    t = text.lower()
    for word, kind in (("surface", "a2ui"), ("chart", "vega_lite"), ("canvas", "canvas"), ("studio", "mock"), ("mock", "mock"), ("mcp", "mcp_app"), ("html", "html")):
        if word in t: return kind
    return None

def envelope(sid, renderer, title, fallback, payload, actions=(), status="ready", size_hint=None):
    e = {"schema": 1, "surface_id": sid, "name": renderer + "_demo", "renderer": renderer, "renderer_version": {"a2ui": "1.0", "vega_lite": "5"}.get(renderer, "1"),
         "revision": 1, "title": title, "fallback_text": fallback, "status": status, "actions": list(actions), "payload": payload,
         "created_at": time.strftime("%Y-%m-%dT%H:%M:%SZ"), "updated_at": time.strftime("%Y-%m-%dT%H:%M:%SZ")}
    if renderer == "a2ui": e["catalog_id"] = CATALOG
    if size_hint: e["size_hint"] = size_hint
    SURFACES[sid] = e
    return e

def a2ui_messages(sid):
    comps = [
        {"id": "root", "component": "Column", "children": ["intro", "tabs"]},
        {"id": "intro", "component": "Text", "text": "Pick a deploy window. Everything below is native Material 3."},
        {"id": "tabs", "component": "Tabs", "tabs": [{"title": "Form", "child": "form"}, {"title": "Status", "child": "status"}, {"title": "Charts", "child": "charts"}]},
        {"id": "form", "component": "Column", "children": ["name", "env", "replicas", "notify", "decide", "buttons"]},
        {"id": "name", "component": "TextField", "label": "Release name", "value": {"@path": "/name"},
         "@checks": [{"condition": {"@call": "required", "args": {"value": {"@path": "/name"}}}, "message": "Give the release a name"}]},
        {"id": "env", "component": "ChoicePicker", "label": "Environment", "variant": "mutuallyExclusive", "displayStyle": "chips",
         "options": [{"label": "Staging", "value": "staging"}, {"label": "Production", "value": "prod"}], "value": {"@path": "/env"}},
        {"id": "replicas", "component": "Slider", "label": "Replicas", "min": 1, "max": 10, "steps": 9, "value": {"@path": "/replicas"}},
        {"id": "notify", "component": "CheckBox", "label": "Notify the team", "value": {"@path": "/notify"}},
        {"id": "decide", "component": "Text", "variant": "caption", "text": {"@call": "formatString", "args": {"value": "Deploying ${/replicas} replicas to ${/env}"}}},
        {"id": "buttons", "component": "Row", "justify": "end", "children": ["cancel", "submit"]},
        {"id": "cancel", "component": "Button", "variant": "borderless", "child": "cancel_t", "action": {"event": {"name": "cancel", "context": {}}}},
        {"id": "cancel_t", "component": "Text", "text": "Cancel"},
        {"id": "submit", "component": "Button", "variant": "primary", "child": "submit_t",
         "action": {"event": {"name": "submit", "context": {"name": {"@path": "/name"}, "env": {"@path": "/env"}, "replicas": {"@path": "/replicas"}, "notify": {"@path": "/notify"}}}},
         "@checks": [{"condition": {"@call": "required", "args": {"value": {"@path": "/name"}}}, "message": "Give the release a name"}]},
        {"id": "submit_t", "component": "Text", "text": "Deploy"},
        {"id": "status", "component": "Column", "children": ["m1", "s1", "s2", "p1", "b1", "code"]},
        {"id": "m1", "component": "Metric", "label": "p95 latency", "value": "212", "unit": "ms", "delta": "-18 ms", "trend": "down", "provenance": "measured", "as_of": "10:42"},
        {"id": "s1", "component": "StatusRow", "label": "Build", "status": "ok", "detail": "Passed in 4 min"},
        {"id": "s2", "component": "StatusRow", "label": "Canary", "status": "running", "detail": "2 of 5 regions"},
        {"id": "p1", "component": "Progress", "label": "Rollout", "value": 40, "max": 100},
        {"id": "b1", "component": "Badge", "label": "Needs review", "tone": "warn"},
        {"id": "code", "component": "CodeBlock", "language": "bash", "code": "hermes deploy --env staging --replicas 3"},
        {"id": "charts", "component": "Column", "children": ["bars", "chart", "diagram"]},
        {"id": "bars", "component": "BarList", "items": [{"label": "Tests", "value": 240, "display": "4 min"}, {"label": "Build", "value": 120, "display": "2 min"}, {"label": "Lint", "value": 30, "display": "30 s"}]},
        {"id": "chart", "component": "Chart", "kind": "line", "summary": "Latency fell from 260 to 212 ms over five days", "provenance": "measured", "unit": "ms", "as_of": "today",
         "series": [{"name": "p95", "points": [{"x": 1, "y": 260}, {"x": 2, "y": 251}, {"x": 3, "y": 240}, {"x": 4, "y": 228}, {"x": 5, "y": 212}]},
                    {"name": "p50", "points": [{"x": 1, "y": 120}, {"x": 2, "y": 118}, {"x": 3, "y": 110}, {"x": 4, "y": 104}, {"x": 5, "y": 99}]}]},
        {"id": "diagram", "component": "Diagram", "summary": "Commit flows to build, then canary, then production", "direction": "down",
         "nodes": [{"id": "commit", "label": "Commit"}, {"id": "build", "label": "Build", "tone": "ok"}, {"id": "canary", "label": "Canary", "tone": "warn", "shape": "pill"}, {"id": "prod", "label": "Production", "shape": "diamond"}],
         "edges": [{"from": "commit", "to": "build"}, {"from": "build", "to": "canary"}, {"from": "canary", "to": "prod", "label": "healthy"}]},
    ]
    return [{"version": "1.0", "createSurface": {"surfaceId": sid, "catalogId": CATALOG, "components": comps,
             "dataModel": {"name": "", "env": ["staging"], "replicas": 3, "notify": True}}}]

def canvas_payload():
    return {"document": {"schema": 1, "elements": [
        {"id": "idea", "kind": "node", "label": "Compose rewrite", "x": 0, "y": 0, "w": 180, "h": 60, "tone": "info"},
        {"id": "chat", "kind": "node", "label": "Chat", "x": 260, "y": -80, "w": 140, "h": 56},
        {"id": "surfaces", "kind": "node", "label": "Surfaces", "x": 260, "y": 40, "w": 140, "h": 56, "tone": "ok"},
        {"id": "note1", "kind": "note", "label": "WebView only for canvas, charts, mocks, MCP", "x": 0, "y": 120, "w": 220, "h": 70},
        {"id": "e1", "kind": "edge", "source": "idea", "target": "chat"},
        {"id": "e2", "kind": "edge", "source": "idea", "target": "surfaces"}]}, "facts": {}}

def vega_payload():
    return {"provenance": "illustrative", "unit": "builds", "as_of": "2026-12-09", "spec": {
        "$schema": "https://vega.github.io/schema/vega-lite/v5.json", "width": 360, "height": 200,
        "data": {"values": [{"day": d, "builds": b, "kind": k} for d, b, k in
                            [("Mon", 12, "ok"), ("Tue", 18, "ok"), ("Wed", 9, "ok"), ("Thu", 22, "ok"), ("Fri", 15, "ok"),
                             ("Mon", 2, "failed"), ("Tue", 1, "failed"), ("Wed", 4, "failed"), ("Thu", 0, "failed"), ("Fri", 3, "failed")]]},
        "mark": "bar", "encoding": {"x": {"field": "day", "type": "ordinal", "sort": None}, "y": {"field": "builds", "type": "quantitative", "stack": True},
                                     "color": {"field": "kind", "type": "nominal"}}}}

def canvas_apply(doc, ops):
    els = doc["elements"]
    for op in ops:
        kind = op.get("op")
        if kind == "create": els.append(op["element"])
        elif kind == "update":
            for e in els:
                if e["id"] == op["id"]: e.update({k: v for k, v in op.get("patch", {}).items() if k not in ("id", "kind")})
        elif kind == "delete":
            els[:] = [e for e in els if e["id"] != op["id"] and e.get("source") != op["id"] and e.get("target") != op["id"]]
        elif kind == "connect":
            els.append({"id": op["id"], "kind": "edge", "label": op.get("label", ""), "source": op["source"], "target": op["target"]})


def route(method, path):
    u = urlparse(path); p = u.path
    if p == "/api/auth/ws-ticket": return {"ticket": "t-%d" % time.time_ns()}
    if p == "/api/cron/jobs": return {"jobs": CRON}
    if p.startswith("/api/cron/jobs/") and p.endswith("/runs"): return {"runs": []}
    if p.startswith("/api/cron/jobs/"): return {"ok": True}
    if p == "/api/skills": return {"skills": SKILLS}
    if p == "/api/memory": return MEMORY
    if p == "/api/model/options": return MODELS
    if p == "/api/model/info": return {"provider": "anthropic", "model": "claude-opus-5-5"}
    if p == "/api/sessions/search": return {"results": [{"session_id": "s3", "title": "Debug flaky socket test", "snippet": "the heartbeat timer races the close"}]}
    if p == "/api/sessions": return {"sessions": []}
    if p == "/api/mcp/servers": return {"servers": MCP_SERVERS}
    return None

def route_raw(method, path):
    """Non-JSON responses: (content type, bytes) or None."""
    u = urlparse(path)
    if u.path == "/api/fs/download" and parse_qs(u.query).get("path", [""])[0].endswith(".html"): return ("text/html; charset=utf-8", DEMO_HTML.encode())
    return None

class WS:
    def __init__(self, r, w): self.r, self.w = r, w
    async def send(self, text):
        data = text.encode(); n = len(data)
        hdr = bytes([0x81]) + (bytes([n]) if n < 126 else bytes([126]) + struct.pack(">H", n) if n < 65536 else bytes([127]) + struct.pack(">Q", n))
        self.w.write(hdr + data); await self.w.drain()
    async def recv(self):
        while True:
            b1, b2 = await self.r.readexactly(2)
            op = b1 & 0x0F; n = b2 & 0x7F
            if n == 126: n = struct.unpack(">H", await self.r.readexactly(2))[0]
            elif n == 127: n = struct.unpack(">Q", await self.r.readexactly(8))[0]
            mask = await self.r.readexactly(4) if b2 & 0x80 else b"\0\0\0\0"
            data = bytes(c ^ mask[i % 4] for i, c in enumerate(await self.r.readexactly(n)))
            if op == 8: raise EOFError
            if op == 9: self.w.write(bytes([0x8A, len(data)]) + data); continue
            if op == 1: return data.decode()
    def __aiter__(self): return self
    async def __anext__(self):
        try: return await self.recv()
        except (EOFError, asyncio.IncompleteReadError, ConnectionError): raise StopAsyncIteration

async def conn(reader, writer):
    try:
        line = (await reader.readline()).decode()
        if not line: return
        method, path, _ = line.split(" ", 2)
        headers = {}
        while True:
            h = (await reader.readline()).decode().strip()
            if not h: break
            k, v = h.split(":", 1); headers[k.strip().lower()] = v.strip()
        n = int(headers.get("content-length", 0))
        if n: await reader.readexactly(n)
        sys.stderr.write("HTTP %s %s\n" % (method, path))
        if urlparse(path).path == "/api/ws" and headers.get("upgrade", "").lower() == "websocket":
            acc = base64.b64encode(hashlib.sha1((headers["sec-websocket-key"] + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").encode()).digest()).decode()
            writer.write(f"HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Accept: {acc}\r\n\r\n".encode())
            await writer.drain()
            await handler(WS(reader, writer)); return
        raw = route_raw(method, path)
        if raw is not None:
            writer.write(f"HTTP/1.1 200 X\r\nContent-Type: {raw[0]}\r\nContent-Length: {len(raw[1])}\r\nConnection: close\r\n\r\n".encode() + raw[1])
            await writer.drain(); return
        obj = route(method, path); code = 200 if obj is not None else 404
        body = json.dumps(obj if obj is not None else {"error": "not found"}).encode()
        writer.write(f"HTTP/1.1 {code} X\r\nContent-Type: application/json\r\nContent-Length: {len(body)}\r\nConnection: close\r\n\r\n".encode() + body)
        await writer.drain()
    except Exception as e:
        sys.stderr.write("ERR %r\n" % e)
    finally:
        writer.close()

counter = itertools.count(1)
async def handler(ws):
    async def send(o): await ws.send(json.dumps(o))
    async def event(sid, typ, payload): await send({"jsonrpc": "2.0", "method": "event", "params": {"type": typ, "session_id": sid, "payload": payload}})
    pending = {}
    await event(None, "gateway.ready", {"version": "mock"})

    async def turn(sid, text):
        await asyncio.sleep(0.4)
        await event(sid, "message.start", {})
        await asyncio.sleep(3)
        await event(sid, "tool.start", {"tool_id": "t1", "name": "terminal", "purpose": "Running a command", "args": {"command": "rm -rf build/"}})
        k = next(counter); wid = f"srv-{k}"
        fut = asyncio.get_running_loop().create_future(); pending[wid] = fut
        await send({"jsonrpc": "2.0", "id": wid, "method": "approval",
                    "params": {"session_id": sid, "request_id": f"r-{k}", "command": "rm -rf build/", "description": "Delete the build folder", "tool_name": "terminal"}})
        try:
            choice = (await asyncio.wait_for(fut, 120)).get("choice")
        except asyncio.TimeoutError:
            choice = "deny"
        ok = choice != "deny"
        await event(sid, "tool.complete", {"tool_id": "t1", "summary": "Removed build/" if ok else None, "error": None if ok else "Denied by user", "duration_s": 0.4})
        reply = f"Approval was **{choice}**. You asked: {text}"
        for i in range(0, len(reply), 5):
            await event(sid, "message.delta", {"text": reply[i:i+5]}); await asyncio.sleep(0.04)
        await event(sid, "message.complete", {"text": reply, "usage": {"context_used": 4200, "context_max": 200000}})

    async def say(sid, reply):
        await event(sid, "message.start", {})
        for i in range(0, len(reply), 8):
            await event(sid, "message.delta", {"text": reply[i:i+8]}); await asyncio.sleep(0.03)
        await event(sid, "message.complete", {"text": reply, "usage": {"context_used": 4300, "context_max": 200000}})

    async def surface_turn(sid, text):
        kind = surface_kind(text); n = next(counter); surf = f"s_{kind}_{n}"
        await asyncio.sleep(0.4)
        if kind == "html":
            await say(sid, "I wrote the report as a page you can open offline.\n\nMEDIA:/tmp/hermes-demo/build-report.html"); return
        await say(sid, "Here it is:")
        if kind == "a2ui":
            hint = {"v": 1, "blocks": [{"kind": "text", "lines": 1}, {"kind": "control", "count": 3}, {"kind": "rows", "count": 4}]}
            msgs = a2ui_messages(surf)
            # A provisional part first, so the card shows while it is written.
            part = [{"version": "1.0", "createSurface": {**msgs[0]["createSurface"], "components": msgs[0]["createSurface"]["components"][:3]}}]
            await event(sid, "ui.surface.stream", {"surface_id": surf, "revision": 1, "seq": 0, "messages": part, "size_hint": hint})
            await asyncio.sleep(1.2)
            e = envelope(surf, "a2ui", "Deploy window", "A form to pick the release name, environment and replica count.",
                         {"messages": msgs}, actions=("submit", "cancel"), status="waiting", size_hint=hint)
        elif kind == "vega_lite":
            e = envelope(surf, "vega_lite", "Builds this week", "Stacked bars of passed and failed builds, Monday to Friday.", vega_payload(),
                         size_hint={"v": 1, "blocks": [{"kind": "chart", "aspect": 1.8}]})
        elif kind == "canvas":
            e = envelope(surf, "canvas", "Rewrite map", "A canvas with the rewrite and its two parts.", canvas_payload(), actions=("ask_about",))
        elif kind == "mock":
            tree, rules = _mock_tree()
            e = envelope(surf, "mock", "Coordinator threads", "A mock of the coordinator threads screen.",
                         {"pack": "android-m3e", "targets": ["android-m3e", "ios-26", "web-saas"], "tree": tree, "rules": rules})
        else:
            e = envelope(surf, "mcp_app", "Weather forecast", "Tomorrow: 14 C, light rain (from the weather server).",
                         {"server": "weather", "tool": "forecast", "resource_uri": "ui://weather/forecast", "display_mode": "inline",
                          "source": {"kind": "mcp", "server": "weather", "label": "Weather", "tool": "forecast"}})
        await event(sid, "ui.surface.snapshot", {"surface": e})

    async for raw in ws:
        m = json.loads(raw); method = m.get("method"); mid = m.get("id"); params = m.get("params") or {}
        if method is None and mid in pending:
            pending.pop(mid).set_result(m.get("result") or {}); continue
        sys.stderr.write("RPC %s\n" % method)
        result = {}
        if method == "session.create":
            n = next(counter); result = {"session_id": f"rt-{n}", "stored_session_id": f"ws-{n}"}
        elif method == "session.resume":
            result = {"session_id": params["session_id"], "stored_session_id": params["session_id"], "running": False}
        elif method == "prompt.submit":
            asyncio.create_task((surface_turn if surface_kind(params.get("text", "")) else turn)(params["session_id"], params.get("text", "")))
            result = {"ok": True}
        elif method == "projects.list": result = {"projects": PROJECTS}
        elif method == "projects.project_sessions": result = {"project": {"sessions": [{"id": "s1"}]}}
        elif method == "keys.list": result = {"slots": KEYS}
        elif method in ("ui.surface.get", "ui.surface.action", "ui.canvas.apply", "ui.mcp.resource") and params.get("surface_id") not in SURFACES:
            await send({"jsonrpc": "2.0", "id": mid, "error": {"code": 4004, "message": "unknown surface", "data": {"reason": "unknown_surface"}}}); continue
        elif method == "ui.surface.get": result = {"surface": SURFACES[params["surface_id"]]}
        elif method == "ui.surface.list": result = {"surfaces": [{k: v for k, v in e.items() if k != "payload"} for e in SURFACES.values()], "open_asks": []}
        elif method == "ui.surface.action":
            e = SURFACES[params["surface_id"]]
            if params.get("revision") != e["revision"]:
                await send({"jsonrpc": "2.0", "id": mid, "error": {"code": 4009, "message": "stale", "data": {"reason": "stale_revision"}}}); continue
            sid = params.get("session_id"); action = params.get("action"); ctx = params.get("context") or {}
            if e["renderer"] == "a2ui":
                e["revision"] += 1; e["status"] = "answered"; e["actions"] = []; e["payload"]["answer"] = {"action": action, "context": ctx}
                result = {"kind": "answer", "revision": e["revision"]}
                async def answered(sid=sid, e=e, action=action, ctx=ctx):
                    await event(sid, "ui.surface.status", {"surface_id": e["surface_id"], "revision": e["revision"], "status": "answered", "answer": {"action": action, "context": ctx}})
                    await asyncio.sleep(0.3); await say(sid, f"Got **{action}** with {json.dumps(ctx)}.")
                asyncio.create_task(answered())
            else:
                result = {"kind": "follow_up", "revision": e["revision"], "turn_id": f"turn-{next(counter)}", "queued": False}
                asyncio.create_task(say(sid, f"You asked about **{ctx.get('label') or ctx.get('element_id')}** on the canvas. It is one part of the rewrite."))
        elif method == "ui.canvas.apply":
            e = SURFACES[params["surface_id"]]
            if params.get("base_revision") != e["revision"]:
                await send({"jsonrpc": "2.0", "id": mid, "error": {"code": 4009, "message": "stale", "data": {"reason": "stale_revision", "revision": e["revision"]}}}); continue
            canvas_apply(e["payload"]["document"], params.get("ops") or []); base = e["revision"]; e["revision"] += 1
            result = {"revision": e["revision"]}
            asyncio.create_task(event(params.get("session_id"), "ui.surface.patch", {"surface_id": e["surface_id"], "base_revision": base, "revision": e["revision"], "ops": params.get("ops") or []}))
        elif method == "ui.mcp.resource":
            e = SURFACES[params["surface_id"]]
            result = {"status": "ok", "fallback_text": e["fallback_text"], "html": MCP_VIEW_HTML, "csp": {"connectDomains": [], "resourceDomains": []}, "prefers_border": True, "display_mode": "inline"}
        elif method == "ui.mcp.message":
            msg = params.get("message") or {}
            result = {"decision": "allowed", "reply": {"jsonrpc": "2.0", "id": msg.get("id"), "result": {"accepted": True, "note": "Mock mediator saw " + str(msg.get("method"))}}}
        await send({"jsonrpc": "2.0", "id": mid, "result": result})

async def main(port):
    server = await asyncio.start_server(conn, "0.0.0.0", port)
    async with server: await server.serve_forever()

asyncio.run(main(int(sys.argv[1]) if len(sys.argv) > 1 else 18778))
