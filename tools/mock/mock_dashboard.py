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


CURRENT_MODEL = {"provider": "anthropic", "model": "claude-opus-5-5"}
LAST_BODY = [b""]


def route(method, path):
    u = urlparse(path); p = u.path
    if p == "/api/auth/ws-ticket": return {"ticket": "t-%d" % time.time_ns()}
    if p == "/api/cron/jobs": return {"jobs": CRON}
    if p.startswith("/api/cron/jobs/") and p.endswith("/runs"): return {"runs": []}
    if p.startswith("/api/cron/jobs/"): return {"ok": True}
    if p == "/api/skills": return {"skills": SKILLS}
    if p == "/api/memory": return MEMORY
    if p == "/api/model/options": return MODELS
    if p == "/api/model/info": return CURRENT_MODEL
    if p == "/api/model/set" and method == "POST":
        # Settings > Profile default model: remember the choice so model/info reports it.
        body = json.loads(LAST_BODY[0] or b"{}")
        CURRENT_MODEL.update(provider=body.get("provider"), model=body.get("model"))
        return {"ok": True}
    if p == "/api/sessions/search": return {"results": [{"session_id": "s3", "title": "Debug flaky socket test", "snippet": "the heartbeat timer races the close"}]}
    if p == "/api/sessions": return {"sessions": []}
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
        body = await reader.readexactly(n) if n else b""
        LAST_BODY[0] = body
        sys.stderr.write("HTTP %s %s\n" % (method, path))
        if urlparse(path).path == "/api/ws" and headers.get("upgrade", "").lower() == "websocket":
            acc = base64.b64encode(hashlib.sha1((headers["sec-websocket-key"] + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").encode()).digest()).decode()
            writer.write(f"HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Accept: {acc}\r\n\r\n".encode())
            await writer.drain()
            await handler(WS(reader, writer)); return
        extra = extra_route(method, path, body)
        if isinstance(extra, Raw):
            writer.write(f"HTTP/1.1 {extra.code} X\r\nContent-Type: {extra.ctype}\r\nContent-Length: {len(extra.data)}\r\n{extra.headers}Connection: close\r\n\r\n".encode() + extra.data)
            await writer.drain(); return
        obj = extra if extra is not None else route(method, path); code = 200 if obj is not None else 404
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
    clarify_waiters = {}
    await event(None, "gateway.ready", {"version": "mock"})

    async def say(sid, reply):
        for i in range(0, len(reply), 5):
            await event(sid, "message.delta", {"text": reply[i:i+5]}); await asyncio.sleep(0.04)
        await event(sid, "message.complete", {"text": reply, "usage": {"context_used": 4200, "context_max": 200000}})

    async def clarify_turn(sid, text):
        await event(sid, "message.start", {})
        k = next(counter); wid = f"srv-{k}"
        fut = asyncio.get_running_loop().create_future(); clarify_waiters[wid] = fut
        await send({"jsonrpc": "2.0", "id": wid, "method": "clarify", "params": {"session_id": sid, "request_id": wid,
                    "questions": [{"qid": "q1", "question": "Which branch should I deploy?", "choices": ["main", "staging", "release/3.0"], "recommended": "staging"}]}})
        try: answer = await asyncio.wait_for(fut, 120)
        except asyncio.TimeoutError: answer = "(no answer)"
        await say(sid, f"Deploying **{answer}**.")

    async def secret_turn(sid, text):
        await event(sid, "message.start", {})
        k = next(counter); wid = f"srv-{k}"
        fut = asyncio.get_running_loop().create_future(); pending[wid] = fut
        await send({"jsonrpc": "2.0", "id": wid, "method": "secret", "params": {"session_id": sid, "request_id": f"r-{k}",
                    "prompt": "Paste a GitHub token so I can open the pull request", "env_var": "GITHUB_TOKEN"}})
        try: res = await asyncio.wait_for(fut, 120)
        except asyncio.TimeoutError: res = {"error": "timeout"}
        got = "value" in res
        sys.stderr.write("SECRET answered: %s (%d chars)\n" % ("value" if got else res.get("error"), len(res.get("value", ""))))
        await say(sid, "Thanks, token received." if got else "No token, so I stopped.")

    async def turn(sid, text):
        await asyncio.sleep(0.4)
        if "clarify" in text.lower(): return await clarify_turn(sid, text)
        if "secret" in text.lower(): return await secret_turn(sid, text)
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
        record(sid, "assistant", reply); RUNNING.discard(stored(sid))

    async for raw in ws:
        m = json.loads(raw); method = m.get("method"); mid = m.get("id"); params = m.get("params") or {}
        if method is None and mid in pending:
            pending.pop(mid).set_result(m.get("result") or {}); continue
        sys.stderr.write("RPC %s\n" % method)
        result = {}
        if method == "session.create":
            n = next(counter); result = {"session_id": f"rt-{n}", "stored_session_id": f"ws-{n}"}
            RT2WS[f"rt-{n}"] = f"ws-{n}"
        elif method == "session.resume":
            result = {"session_id": params["session_id"], "stored_session_id": params["session_id"], "running": stored(params["session_id"]) in RUNNING}
        elif method == "prompt.submit":
            record(params["session_id"], "user", params.get("text", "")); RUNNING.add(stored(params["session_id"]))
            if "drop" in params.get("text", "").lower():
                asyncio.create_task(dropping_turn(ws, event, params["session_id"], params.get("text", "")))
            else:
                asyncio.create_task(turn(params["session_id"], params.get("text", "")))
            result = {"ok": True}
        elif method == "clarify.respond":
            w = clarify_waiters.pop(params.get("request_id"), None)
            if w: w.set_result(params.get("answer"))
            result = {"ok": True}
        elif method == "projects.list": result = {"projects": PROJECTS}
        elif method == "projects.project_sessions": result = {"project": {"sessions": [{"id": "s1"}]}}
        elif method == "keys.list": result = {"slots": KEYS}
        elif method == "projects.create": result = create_project(params)
        elif method == "projects.add_folder": result = add_project_folder(params)
        elif method == "session.workspace.move": result = {"ok": True, "scope": {"cwd": params.get("cwd")}}
        await send({"jsonrpc": "2.0", "id": mid, "result": result})


# ---- Extensions: remote files, Gemini routes, stored transcripts, a dropped socket ----

class Raw:
    def __init__(self, data, ctype, code=200, headers=""):
        self.data, self.ctype, self.code, self.headers = data, ctype, code, headers

# A 1x1 PNG (one teal pixel), so the image preview has something to decode.
PNG = base64.b64decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR4nGNgYPhfDwAEhQGAhKmMIQAAAABJRU5ErkJggg==")
ROOT = "/home/mock/project"
FS = {  # path -> None for a folder, or (bytes, mime)
    ROOT: None,
    ROOT + "/src": None,
    ROOT + "/docs": None,
    ROOT + "/README.md": (b"# Mock project\n\nA small tree served by mock_dashboard.py.\n", "text/markdown"),
    ROOT + "/src/main.py": (b"def main():\n    print('hello from the mock gateway')\n\n\nif __name__ == '__main__':\n    main()\n", "text/x-python"),
    ROOT + "/docs/logo.png": (PNG, "image/png"),
    "/home/mock": None,
    "/home/mock/Projects": None,
}
LANG = {".md": "markdown", ".py": "python", ".txt": "text"}

def fs_children(path):
    path = path.rstrip("/") or "/"
    return sorted(k for k in FS if k != path and k.rsplit("/", 1)[0] == path)

def fs_entry(k, snake=False):
    d = {"name": k.rsplit("/", 1)[1], "path": k}
    d["is_directory" if snake else "isDirectory"] = FS[k] is None
    return d

GEMINI = {
    "antigravity": {"labels": ["subscription", "experimental"], "found": True, "version": "1.4.2", "signed_in": True,
                    "models": ["gemini-3-pro", "gemini-3-flash"], "default_model": "gemini-3-pro", "idle_timeout_seconds": 1800},
    "gemini_api": {"labels": ["metered"], "enabled": False, "available": False, "unavailable_reason": "Turned off",
                   "key_ref_set": False, "key_ref": "", "key_state": "unset",
                   "models": ["gemini-3-flash", "gemini-3-pro"], "listed_models": None, "default_model": "gemini-3-flash",
                   "allow": {"chat": True, "delegation": False, "background": False},
                   "budget": {"spent_usd": 26.5, "monthly_usd": 32, "calls": 120, "input_tokens": 90000, "output_tokens": 12000,
                              "thinking_tokens": 3000, "cached_tokens": 500, "at_limit": "stop",
                              "fallback_provider": "anthropic", "fallback_model": "claude-sonnet-5-5"}},
}

def merge(dst, src):
    for k, v in src.items():
        if isinstance(v, dict) and isinstance(dst.get(k), dict): merge(dst[k], v)
        else: dst[k] = v

def gemini_put(body):
    api = body.get("gemini_api") or {}
    ref = api.get("key_ref")
    if ref is not None and ref and not ref.startswith("op://"):
        return Raw(json.dumps({"detail": "key_ref must be an op:// reference"}).encode(), "application/json", 400)
    if "monthly_usd" in api or "at_limit" in api:
        api = dict(api); b = {}
        for k in ("monthly_usd", "at_limit"):
            if k in api: b[k] = api.pop(k)
        api["budget"] = b
    merge(GEMINI, {**body, "gemini_api": api} if "gemini_api" in body else body)
    g = GEMINI["gemini_api"]
    g["key_ref_set"] = bool(g.get("key_ref"))
    g["available"] = g["enabled"] and g["key_ref_set"]
    g["unavailable_reason"] = None if g["available"] else ("Turned off" if not g["enabled"] else "No key reference")
    return GEMINI

TRANSCRIPTS = {}   # stored session id -> rows with integer ids
RUNNING = set()    # stored session ids with a turn in flight
RT2WS = {}
ROW_IDS = itertools.count(1)

def stored(sid): return RT2WS.get(sid, sid)

def record(sid, role, content):
    TRANSCRIPTS.setdefault(stored(sid), []).append({"id": next(ROW_IDS), "role": role, "content": content, "timestamp": time.time()})

async def dropping_turn(ws, event, sid, text):
    """Starts a reply, then closes the socket; the turn still finishes on the 'server' and lands in history."""
    await asyncio.sleep(0.4)
    await event(sid, "message.start", {})
    for chunk in ("Working on it", " while the line holds"):
        await event(sid, "message.delta", {"text": chunk}); await asyncio.sleep(0.3)
    sys.stderr.write("DROP closing the socket mid-turn for %s\n" % sid)
    ws.w.close()
    await asyncio.sleep(6)
    record(sid, "assistant", "Finished while you were away. You asked: " + text)
    RUNNING.discard(stored(sid))
    sys.stderr.write("DROP turn for %s finished server-side\n" % sid)

def create_project(params):
    n = len(PROJECTS) + 1
    slug = params.get("name", "project").strip().lower().replace(" ", "-")
    folders = params.get("folders") or []
    p = {"id": f"p{n}", "name": params.get("name", "Project"), "slug": slug, "description": params.get("description"),
         "primary_path": params.get("primary_path"), "folders": [{"path": f} for f in folders]}
    PROJECTS.append(p)
    return {"project": p}

def add_project_folder(params):
    for p in PROJECTS:
        if p["id"] == params.get("id"):
            p.setdefault("folders", []).append({"path": params["path"]})
            if params.get("is_primary"): p["primary_path"] = params["path"]
            return {"project": p}
    return {"error": "no such project"}

def extra_route(method, path, body):
    u = urlparse(path); p = u.path; q = {k: v[0] for k, v in parse_qs(u.query).items()}
    data = json.loads(body) if body else {}
    if p == "/api/fs/default-cwd": return {"cwd": ROOT, "branch": "main"}
    if p == "/api/fs/list":
        target = q.get("path", ROOT).rstrip("/") or "/"
        if FS.get(target, 0) is not None: return {"error": "not a directory"}
        return {"entries": [fs_entry(k) for k in fs_children(target)]}
    if p == "/api/fs/read-text":
        f = FS.get(q.get("path", ""))
        if not isinstance(f, tuple): return Raw(b'{"detail": "not found"}', "application/json", 404)
        raw, mime = f
        binary = not mime.startswith("text/")
        ext = "." + q["path"].rsplit(".", 1)[-1]
        return {"path": q["path"], "text": "" if binary else raw.decode(), "language": LANG.get(ext, "text"),
                "mimeType": mime, "byteSize": len(raw), "binary": binary, "truncated": False}
    if p == "/api/fs/download":
        f = FS.get(q.get("path", ""))
        if not isinstance(f, tuple): return Raw(b'{"detail": "not found"}', "application/json", 404)
        name = q["path"].rsplit("/", 1)[1]
        return Raw(f[0], f[1], headers=f'Content-Disposition: attachment; filename="{name}"\r\n')
    if p == "/api/files":
        target = (q.get("path") or "/home/mock").rstrip("/") or "/"
        if target not in FS: return Raw(b'{"detail": "not found"}', "application/json", 404)
        parent = target.rsplit("/", 1)[0] or "/"
        return {"path": target, "parent": parent if parent in FS else None, "entries": [fs_entry(k, snake=True) for k in fs_children(target)]}
    if p == "/api/files/mkdir" and method == "POST":
        FS[data["path"].rstrip("/")] = None; return {"ok": True}
    if p == "/api/fs/write-text" and method == "POST":
        FS[data["path"]] = (data.get("content", "").encode(), "text/plain"); return {"ok": True}
    if p == "/api/gemini/routes": return gemini_put(data) if method == "PUT" else GEMINI
    if p == "/api/gemini/key/test":
        ok = GEMINI["gemini_api"].get("key_ref", "").startswith("op://")
        GEMINI["gemini_api"]["key_state"] = "ok" if ok else "unset"
        return {"ok": ok, "state": "ok" if ok else "unset", "message": "" if ok else "No key reference saved"}
    if p == "/api/sessions" and TRANSCRIPTS:
        # Chats made in the app, newest first, so Chats has rows for spaces and source filtering.
        return {"sessions": [{"id": sid, "title": rows[0]["content"][:40], "source": "mobile", "message_count": len(rows),
                              "started_at": rows[0]["timestamp"], "last_active": rows[-1]["timestamp"]}
                             for sid, rows in sorted(TRANSCRIPTS.items(), key=lambda kv: -kv[1][-1]["timestamp"])],
                "has_more": False}
    m = __import__("re").match(r"/api/sessions/([^/]+)(/messages)?$", p)
    if m and m.group(1) in TRANSCRIPTS:
        sid = m.group(1); rows = TRANSCRIPTS[sid]
        if m.group(2): return {"messages": rows}
        return {"session": {"id": sid, "title": rows[0]["content"][:40] if rows else "Chat", "source": "mobile",
                            "message_count": len(rows), "started_at": rows[0]["timestamp"] if rows else now}}
    return None

async def main(port):
    server = await asyncio.start_server(conn, "0.0.0.0", port)
    async with server: await server.serve_forever()

asyncio.run(main(int(sys.argv[1]) if len(sys.argv) > 1 else 18778))
