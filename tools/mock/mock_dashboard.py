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
            asyncio.create_task(turn(params["session_id"], params.get("text", "")))
            result = {"ok": True}
        elif method == "clarify.respond":
            w = clarify_waiters.pop(params.get("request_id"), None)
            if w: w.set_result(params.get("answer"))
            result = {"ok": True}
        elif method == "projects.list": result = {"projects": PROJECTS}
        elif method == "projects.project_sessions": result = {"project": {"sessions": [{"id": "s1"}]}}
        elif method == "keys.list": result = {"slots": KEYS}
        await send({"jsonrpc": "2.0", "id": mid, "result": result})

async def main(port):
    server = await asyncio.start_server(conn, "0.0.0.0", port)
    async with server: await server.serve_forever()

asyncio.run(main(int(sys.argv[1]) if len(sys.argv) > 1 else 18778))
