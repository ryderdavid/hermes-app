"""Minimal fake Hermes gateway for UI testing. Test data only."""
import json, time, re, sys, threading, urllib.request
from http.server import ThreadingHTTPServer, BaseHTTPRequestHandler
from urllib.parse import urlparse, parse_qs

KEY = "mock-test-key"
# The dashboard mock to forward unknown sessions to (one Hermes server split across two mocks).
DASHBOARD = "http://127.0.0.1:18778"
now = time.time()
SESSIONS = {
  "s1": {"id": "s1", "title": "Refactor the build script", "model": "hermes-agent", "source": "cli",
         "message_count": 4, "preview": "Here is the plan for the build", "started_at": now - 3600, "last_active": now - 600},
  "s2": {"id": "s2", "title": "Weekly digest of repo activity", "model": "hermes-agent", "source": "cron",
         "message_count": 2, "preview": "Twelve commits landed this week", "started_at": now - 90000, "last_active": now - 86000},
  "s3": {"id": "s3", "title": "Debug flaky socket test", "model": "hermes-agent", "source": "api_server",
         "message_count": 6, "preview": "The heartbeat timer races the close", "started_at": now - 400000, "last_active": now - 390000},
}
MESSAGES = {
  "s1": [
    {"id": "m1", "role": "user", "content": "Can you tidy the build script?", "timestamp": now - 3600},
    {"id": "m2", "role": "assistant", "content": "", "tool_calls": [
        {"id": "c1", "function": {"name": "read_file", "arguments": "{\"path\": \"build.sh\"}"}},
        {"id": "c2", "function": {"name": "terminal", "arguments": "{\"command\": \"shellcheck build.sh\"}"}}], "timestamp": now - 3590},
    {"id": "m3", "role": "tool", "tool_call_id": "c1", "content": "#!/bin/sh\nset -e\n..."},
    {"id": "m4", "role": "tool", "tool_call_id": "c2", "content": "SC2086: Double quote to prevent globbing."},
    {"id": "m5", "role": "assistant", "content": "Here is the plan for the build:\n\n1. Quote every variable.\n2. Use `set -euo pipefail`.\n\n```sh\nset -euo pipefail\ncp \"$SRC\" \"$DST\"\n```\n\nShall I apply it?", "timestamp": now - 3500},
  ],
}

class H(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"
    def log_message(self, *a): sys.stderr.write("%s %s\n" % (self.command, self.path))
    def send_json(self, obj, code=200):
        b = json.dumps(obj).encode()
        self.send_response(code); self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(b))); self.end_headers(); self.wfile.write(b)
    def authed(self):
        if self.headers.get("Authorization") == "Bearer " + KEY: return True
        self.send_json({"error": {"message": "Invalid API key"}}, 401); return False
    def body(self):
        n = int(self.headers.get("Content-Length") or 0)
        return json.loads(self.rfile.read(n) or b"{}") if n else {}
    def do_GET(self):
        u = urlparse(self.path); q = parse_qs(u.query); p = u.path
        if p == "/health": return self.send_json({"status": "ok"})
        if not self.authed(): return
        if p == "/v1/models": return self.send_json({"data": [{"id": "hermes-agent"}]})
        if p == "/api/sessions":
            items = sorted(SESSIONS.values(), key=lambda s: -s["last_active"])
            t = (q.get("title") or [""])[0].lower()
            if t: items = [s for s in items if t in (s["title"] or "").lower()]
            return self.send_json({"sessions": items, "has_more": False})
        m = re.match(r"/api/sessions/([^/]+)(/messages)?$", p)
        if m:
            sid = m.group(1)
            if sid not in SESSIONS and m.group(2) and DASHBOARD:
                # Chats made over the WebSocket live in the dashboard mock: act as one server.
                try:
                    with urllib.request.urlopen(DASHBOARD + self.path, timeout=3) as r:
                        body = r.read()
                    self.send_response(200); self.send_header("Content-Type", "application/json")
                    self.send_header("Content-Length", str(len(body))); self.end_headers(); self.wfile.write(body); return
                except Exception:
                    pass
            if sid not in SESSIONS: return self.send_json({"error": "not found"}, 404)
            if m.group(2):
                return self.send_json({"messages": MESSAGES.get(sid, [])})
            return self.send_json({"session": SESSIONS[sid]})
        self.send_json({"error": "not found"}, 404)
    def do_PATCH(self):
        if not self.authed(): return
        sid = self.path.split("/")[3]; b = self.body()
        if sid in SESSIONS: SESSIONS[sid]["title"] = b.get("title")
        self.send_json({"ok": True})
    def do_DELETE(self):
        if not self.authed(): return
        SESSIONS.pop(self.path.split("/")[3], None); self.send_json({"ok": True})
    def do_POST(self):
        if not self.authed(): return
        if self.path != "/v1/chat/completions": return self.send_json({"error": "not found"}, 404)
        b = self.body(); sid = self.headers.get("X-Hermes-Session-Id")
        text = b["messages"][-1]["content"]
        if isinstance(text, list): text = " ".join(p.get("text", "") for p in text if p.get("type") == "text")
        self.send_response(200); self.send_header("Content-Type", "text/event-stream")
        self.send_header("Cache-Control", "no-cache"); self.send_header("Connection", "close"); self.end_headers()
        def ev(data, typ=None):
            s = (f"event: {typ}\n" if typ else "") + f"data: {json.dumps(data) if not isinstance(data, str) else data}\n\n"
            self.wfile.write(s.encode()); self.wfile.flush()
        try:
            time.sleep(0.6)
            ev({"tool_id": "t1", "name": "web_search", "purpose": "Searching the web", "status": "running", "args": {"query": text}}, "hermes.tool.progress")
            time.sleep(1.2)
            ev({"tool_id": "t1", "name": "web_search", "purpose": "Searched the web", "status": "completed"}, "hermes.tool.progress")
            reply = f"You said **{text}**. Here is a short answer with a list:\n\n- First point\n- Second point\n\n`inline code` and done."
            for i in range(0, len(reply), 6):
                ev({"choices": [{"delta": {"content": reply[i:i+6]}}]}); time.sleep(0.05)
            ev("[DONE]")
            if sid and sid not in SESSIONS:
                SESSIONS[sid] = {"id": sid, "title": text[:40], "model": "hermes-agent", "source": "api_server",
                                 "message_count": 2, "preview": reply[:60], "started_at": time.time(), "last_active": time.time()}
        except (BrokenPipeError, ConnectionResetError):
            pass

ThreadingHTTPServer(("0.0.0.0", int(sys.argv[1]) if len(sys.argv) > 1 else 18642), H).serve_forever()
