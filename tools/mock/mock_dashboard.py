"""Fake Hermes dashboard + desktop WebSocket gateway (proxied mode, no auth). Test data only."""
import asyncio, hashlib, json, sys, time, itertools, http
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
PROJECTS = [{"id": "p1", "name": "Hermes app", "description": "Compose rewrite", "primary_path": "~/Code/hermes-material", "color": "#6750A4"},
            # The self-build repository's project: its page carries the Release section (mock_selfbuild.REL_REPO).
            {"id": "p2", "name": "Hermes Agent", "description": "Gateway and app", "primary_path": "/Users/mock/Code/hermes-agent", "color": "#006A6A"}]
KEYS = [{"id": "k1", "display_name": "Anthropic", "owner": "anthropic", "status": "ok", "source": "env", "last4": "a1b2"},
        {"id": "k2", "display_name": "GitHub", "owner": "github", "status": "missing", "source": None, "last4": None}]

# --- Agent threads and project boards (test data only) -----------------------
# A prompt containing "thread" or "delegate" starts two threads: one reports an
# update and finishes; the other asks a question and waits for the answer.
THREAD_CAPS = ["threads.roster", "threads.steer", "threads.messages", "threads.continue", "threads.transcript", "coordinator_mode"]
THREADS = {}        # runtime session id -> {subagent_id: thread dict}
SESSION_ROWS = {}   # stored session id -> history rows served by /api/sessions/{id}/messages
KANBAN = {}         # runtime session id -> [kanban card]
DELEGATION = {"paused": False}

# A reply with issue ids and wikilinks, for trying the extension packs' link rules
# ("brainstorm", "wiki" or "issue" in the prompt). Ids inside code stay plain text.
IDEAS_REPLY = """Three directions worth pushing on:

1. **Branch first, decide later.** Fork the chat at each idea and let every branch run to a verdict. Tracked as hc-ptd; the gateway side is bd-a1b.2.
2. **Write it down as you go.** Each conclusion becomes a note: see [[Hermes UI decisions]] and [[Agent workflows|how I run agents]].
3. **Fan out.** One card per idea on the board, one worker per card.

Run `bd show hc-ptd` for the epic. Which one should I take further?"""

def wants_threads(text): return any(w in (text or "").lower() for w in ("thread", "delegate"))
def stored_of(sid): return "ws-" + sid.split("-", 1)[1] if sid and sid.startswith("rt-") else sid
def hms(t): return time.strftime("%H:%M:%S", time.localtime(t))

def thread_row(t):
    row = {k: t[k] for k in ("subagent_id", "goal", "delegation_id", "model", "started_at", "tool_count", "title", "child_session_id") if k in t}
    row.update({"depth": 0, "status": "running", "last_tool": t.get("last_tool"), "accepting_steer": True,
                "worker_state": "running", "step": t.get("step")})
    if t.get("question"): row["pending_question"] = t["question"]
    return row

def finished_row(t):
    return {"subagent_id": t["subagent_id"], "goal": t["goal"], "status": t["status"], "delegation_id": t["delegation_id"],
            "tool_count": t["tool_count"], "duration_seconds": round(t["ended_at"] - t["started_at"], 1), "model": t["model"],
            "started_at": t["started_at"], "completed_at": t["ended_at"], "child_session_id": t["child_session_id"],
            "title": t.get("title"), "result_line": t.get("result_line")}

def transcript_rows(t):
    rows = [{"id": f'{t["subagent_id"]}-task', "role": "user", "content": t["goal"], "timestamp": t["started_at"]}]
    for i, (kind, a, b) in enumerate(t["log"]):
        ts = t["started_at"] + i
        if kind == "say": rows.append({"id": f'{t["subagent_id"]}-{i}', "role": "assistant", "content": a, "timestamp": ts})
        elif kind == "tool":
            cid = f'{t["subagent_id"]}-c{i}'
            rows.append({"id": f'{t["subagent_id"]}-{i}', "role": "assistant", "content": "", "timestamp": ts,
                         "tool_calls": [{"id": cid, "function": {"name": a, "arguments": json.dumps(b)}}]})
            rows.append({"role": "tool", "tool_call_id": cid, "content": "ok"})
        elif kind == "steer": rows.append({"id": f'{t["subagent_id"]}-{i}', "role": "user", "content": a, "timestamp": ts})
    return rows

def tail_text(t):
    lines = [f'{hms(t["started_at"])} user      | kickoff: {t["goal"]}']
    for kind, a, b in t["log"]:
        if kind == "say": lines.append(f'{hms(time.time())} assistant | {a}')
        elif kind == "tool":
            lines.append(f'{hms(time.time())} tool      | -> {a}({json.dumps(b)})')
            lines.append(f'{hms(time.time())} result    | {a} ok 0.3s: done')
    return "\n".join(lines)

BOARD_ISSUES = [
    {"id": "hm-100", "title": "Native Compose client", "status": "open", "board_status": "in_progress", "priority": 0, "issue_type": "epic"},
    {"id": "hm-101", "title": "Port agent threads to Compose", "status": "in_progress", "board_status": "in_progress", "priority": 1, "issue_type": "feature", "labels": ["compose", "threads"], "assignee": "hermes", "unlocks": 1},
    {"id": "hm-102", "title": "Project board with Beads columns", "status": "in_progress", "board_status": "in_progress", "priority": 1, "issue_type": "feature", "labels": ["compose"]},
    {"id": "hm-103", "title": "Decide the tablet two-pane layout", "status": "open", "board_status": "blocked", "priority": 2, "issue_type": "task", "waiting_on": 1},
    {"id": "hm-104", "title": "Fix reconnect after Wi-Fi handoff", "status": "open", "board_status": "ready", "priority": 1, "issue_type": "bug", "unlocks": 2},
    {"id": "hm-105", "title": "Thread notifications", "status": "open", "board_status": "ready", "priority": 3, "issue_type": "feature"},
    {"id": "hm-106", "title": "Settings search", "status": "deferred", "board_status": "other", "priority": 4, "issue_type": "feature"},
    {"id": "hm-107", "title": "Dynamic colour on Android 16", "status": "closed", "board_status": "done", "priority": 2, "issue_type": "task"},
    {"id": "hm-108", "title": "Splash screen", "status": "closed", "board_status": "done", "priority": 3, "issue_type": "chore"},
]
BOARD_DETAIL = {
    "hm-101": {"description": "Subagent threads spawned during a turn must show live in the chat and open into their own page.",
               "design": "Thread events ride the chat's socket session. A per-workspace controller seeds from `subagent.list`.",
               "acceptance_items": ["Started card lists each thread", "Thread page shows the live transcript", "Questions can be answered from the card"],
               "notes": "Port faithfully from the Flutter client.", "created_at": "2026-12-01", "comment_count": 3,
               "unlocks_issues": [{"id": "hm-105", "title": "Thread notifications", "status": "open"}], "parent": {"id": "hm-100", "title": "Native Compose client"}},
    "hm-102": {"description": "Columns scroll sideways on wide windows; phones switch columns with tabs.",
               "acceptance_items": ["Started card lists each thread"], "parent": {"id": "hm-100", "title": "Native Compose client"}},
    "hm-103": {"description": "Pick between list-detail and supporting pane.",
               "waiting_on_issues": [{"id": "hm-102", "title": "Project board with Beads columns", "status": "in_progress"}]},
}

def board_live():
    cards = [
        {"run_id": "run-1", "issue_id": "hm-101", "phase": "running", "phase_label": "Working", "live": True, "attempt": 2,
         "detail": "Writing the thread screen", "route": {"provider": "anthropic", "model": "claude-opus-5-5"}, "attempt_started_at": int(now) - 600},
        {"run_id": "run-1", "issue_id": "hm-102", "phase": "verifying", "phase_label": "Verifying", "live": True, "attempt": 1},
        {"run_id": "run-1", "issue_id": "hm-103", "phase": "parked", "phase_label": "Parked", "live": False, "needs_you": True, "detail": "Needs a layout decision"},
        {"run_id": "run-1", "issue_id": "hm-107", "phase": "integrated", "phase_label": "Integrated", "live": False},
    ]
    return {"cursor": int(time.time() - now), "cards": cards,
            "runs": [{"run_id": "run-1", "epic_id": "hm-100", "status": "running", "total": 4, "done": 1, "live": 2, "needs_you": 1}]}

def board_card(issue_id):
    card = next((c for c in board_live()["cards"] if c["issue_id"] == issue_id), None)
    if card is None: return None
    t0 = int(now) - 1800
    j = dict(card)
    j.update({"picked_up": {"state": "done", "at": t0, "base_sha": "a9a3cb11f00d"},
              "attempts": [{"n": 1, "status": "failed", "outcome": "failed", "started_at": t0, "ended_at": t0 + 600, "error": "lint error"},
                           {"n": 2, "status": "running", "started_at": t0 + 700, "route": {"provider": "anthropic", "model": "claude-opus-5-5"}}],
              "handoff": {"state": "pending"}, "verification": {"state": "pending"}, "landing": {"state": "pending"},
              "closed_in_beads": {"state": "pending"}, "cursor": int(time.time() - now)})
    if card["phase"] == "verifying":
        j["attempts"] = [{"n": 1, "status": "done", "outcome": "handed off", "started_at": t0 + 700, "ended_at": t0 + 1500}]
        j["handoff"] = {"state": "done", "at": t0 + 1500, "summary": "Board lanes and phone tabs done.", "changed_paths": 6,
                        "evidence": [{"criterion": "Started card lists each thread", "evidence": "ThreadTranscriptTest"}]}
        j["verification"] = {"state": "active", "checks": [{"name": "unit tests", "passed": True}, {"name": "lint", "passed": True}],
                             "probes": [{"criterion": "Started card lists each thread", "passed": True}]}
    if card["phase"] == "parked":
        j["attempts"] = j["attempts"][:1]
        j["handoff"] = {"state": "failed"}
    if card["phase"] == "integrated":
        j["handoff"] = {"state": "done"}; j["verification"] = {"state": "done"}
        j["landing"] = {"state": "done", "sha": "4a8d6fa0c0de"}; j["closed_in_beads"] = {"state": "done"}
        j["attempts"] = [{"n": 1, "status": "done", "outcome": "landed", "started_at": t0, "ended_at": t0 + 900}]
    return j


CURRENT_MODEL = {"provider": "anthropic", "model": "claude-opus-5-5"}
LAST_BODY = [b""]
# ---- Agent-made UI (surfaces). A prompt containing one of these words makes the mock turn
# emit that kind: "surface" (A2UI form, streamed first), "chart" (Vega-Lite), "canvas",
# "mock" or "studio" (MockStudio), "mcp" (MCP App) and "html" (a MEDIA: HTML artifact).
# Native A2UI cards for one part of the catalog each (checked before the words above):
# "honest" (Chart, Metric and Sparkline with provenance and intervals; streamed first),
# "bigdiagram" (55 nodes), "diagram" (8 nodes, 4 frames), "grow" (a new revision of the last
# diagram with 2 more nodes), "sequence" (a Sequence with frames) and "table" (a sortable
# Table, and a Chart of a kind the app does not draw).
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
MCP_VIEW_HTML = ("<!doctype html><html><head><meta name=color-scheme content='light dark'></head><body style='font-family:sans-serif;padding:12px'><h3>Weather (mock MCP App)</h3>"
                 "<p>Tomorrow: 14&deg;C, light rain.</p><button id=b>Send a message to Hermes</button><pre id=o></pre><script>"
                 "var o=document.getElementById('o');window.addEventListener('message',function(e){o.textContent='Host replied: '+JSON.stringify(e.data);});"
                 "document.getElementById('b').onclick=function(){window.parent.postMessage({jsonrpc:'2.0',id:1,method:'ui/message',"
                 "params:{role:'user',content:{type:'text',text:'What should I wear?'}}},'*');};</script></body></html>")

def _mock_tree():
    here = os.path.dirname(os.path.abspath(__file__))
    try:
        # The fixture lives in the Hermes repository (HERMES_AGENT_REPO, default ~/Code/hermes-agent).
        hermes = os.environ.get("HERMES_AGENT_REPO", os.path.expanduser("~/Code/hermes-agent"))
        with open(os.path.join(hermes, "web/mock_studio/test/fixtures/coordinator_threads.json")) as f:
            d = json.load(f); return d["tree"], d["rules"]
    except OSError:
        return [{"tag": "h1", "attrs": {"class": "screen-title", "data-mid": "title"}, "children": ["Mock screen"]}], []

def surface_kind(text):
    t = text.lower()
    for word, kind in (("honest", "a2ui_honest"), ("bigdiagram", "a2ui_bigdiagram"), ("grow", "a2ui_grow"), ("diagram", "a2ui_diagram"),
                       ("sequence", "a2ui_sequence"), ("table", "a2ui_table"), ("surface", "a2ui"), ("chart", "vega_lite"), ("canvas", "canvas"), ("studio", "mock"), ("mock", "mock"), ("mcp", "mcp_app"), ("html", "html")):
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

def _create(sid, comps, data=None):
    return [{"version": "1.0", "createSurface": {"surfaceId": sid, "catalogId": CATALOG, "components": comps, "dataModel": data or {}}}]

def honest_messages(sid):
    """Figures that say what they are: measured, estimated with bounds, and one that does not say."""
    days = ["Mon", "Tue", "Wed", "Thu", "Fri"]
    comps = [
        {"id": "root", "component": "Column", "children": ["metrics", "t1", "measured", "t2", "estimated", "t3", "unstated", "spark"]},
        {"id": "metrics", "component": "Row", "justify": "spaceBetween", "align": "start", "children": ["m1", "m2"]},
        {"id": "m1", "component": "Metric", "label": "p95 latency", "value": "212", "unit": "ms", "delta": "-18 ms", "trend": "down",
         "provenance": "measured", "as_of": "10:42", "interval": {"low": 198, "high": 226}},
        {"id": "m2", "component": "Metric", "label": "Cost next month", "value": "1,840", "unit": "USD", "delta": "+6%", "trend": "up",
         "provenance": "estimated", "as_of": "today", "interval": [1650, 2100]},
        {"id": "t1", "component": "Text", "variant": "caption", "text": "Measured: solid lines."},
        {"id": "measured", "component": "Chart", "kind": "line", "summary": "Latency fell from 260 to 212 ms over five days",
         "provenance": "measured", "unit": "ms", "as_of": "today", "xLabel": "Day",
         "series": [{"name": "p95", "points": [{"x": d, "y": y} for d, y in zip(days, [260, 251, 240, 228, 212])]},
                    {"name": "p50", "points": [{"x": d, "y": y} for d, y in zip(days, [120, 118, 110, 104, 99])]}]},
        {"id": "t2", "component": "Text", "variant": "caption", "text": "Estimated: a dashed line inside its interval band. The measured part stays solid."},
        {"id": "estimated", "component": "Chart", "kind": "line", "summary": "Latency is forecast to settle near 190 ms next week",
         "provenance": "estimated", "unit": "ms", "as_of": "today", "xLabel": "Day",
         "series": [{"name": "p95 so far", "provenance": "measured", "points": [{"x": i + 1, "y": y} for i, y in enumerate([260, 251, 240, 228, 212])]},
                    {"name": "p95 forecast", "interval": {"low": [212, 196, 184, 174, 166], "high": [212, 214, 214, 216, 220]},
                     "points": [{"x": i + 5, "y": y} for i, y in enumerate([212, 205, 199, 194, 190])]}]},
        {"id": "t3", "component": "Text", "variant": "caption", "text": "No provenance given: the card says so."},
        {"id": "unstated", "component": "Chart", "kind": "bar", "summary": "Builds per day, Monday to Friday", "unit": "builds",
         "series": [{"name": "Passed", "points": [{"x": d, "y": y} for d, y in zip(days, [12, 18, 9, 22, 15])]},
                    {"name": "Failed", "points": [{"x": d, "y": y, "low": max(y - 1, 0), "high": y + 2} for d, y in zip(days, [2, 1, 4, 0, 3])]}]},
        {"id": "spark", "component": "Sparkline", "label": "Queue depth, next hour", "latest": "about 40", "values": [62, 58, 55, 51, 49, 46, 43, 40],
         "provenance": "illustrative", "unit": "jobs", "as_of": "10:42",
         "interval": [[60, 64], [54, 62], [49, 61], [43, 59], [39, 58], [35, 57], [30, 55], [26, 54]]},
    ]
    return _create(sid, comps)

DIAGRAM_NODES = [{"id": "commit", "label": "Commit"}, {"id": "build", "label": "Build", "tone": "ok"}, {"id": "lint", "label": "Lint", "tone": "ok"},
                 {"id": "test", "label": "Test", "tone": "ok"}, {"id": "package", "label": "Package"}, {"id": "canary", "label": "Canary", "tone": "warn", "shape": "pill"},
                 {"id": "prod", "label": "Production", "shape": "diamond"}, {"id": "rollback", "label": "Roll back", "tone": "bad"}]
DIAGRAM_EDGES = [{"from": "commit", "to": "build"}, {"from": "commit", "to": "lint"}, {"from": "build", "to": "test"}, {"from": "lint", "to": "test"},
                 {"from": "test", "to": "package"}, {"from": "package", "to": "canary"}, {"from": "canary", "to": "prod", "label": "healthy"},
                 {"from": "canary", "to": "rollback", "label": "unhealthy"}]
DIAGRAM_FRAMES = [{"highlight": ["commit", "build", "lint"], "note": "A commit starts the build and the linter side by side."},
                  {"highlight": ["build", "lint", "test"], "note": "Tests wait for both to pass."},
                  {"highlight": ["test", "package", "canary"], "note": "A green test run is packaged and goes to the canary, which takes a twentieth of the traffic for ten minutes."},
                  {"highlight": ["canary", "prod", "rollback"], "note": "A healthy canary is promoted. An unhealthy one rolls back."}]

def diagram_component(grown=False):
    nodes, edges, frames = list(DIAGRAM_NODES), list(DIAGRAM_EDGES), list(DIAGRAM_FRAMES)
    if grown:
        # A new revision: two more nodes. The eight already drawn must not move.
        nodes += [{"id": "scan", "label": "Security scan", "tone": "info"}, {"id": "notify", "label": "Notify team", "shape": "pill"}]
        edges += [{"from": "build", "to": "scan"}, {"from": "scan", "to": "package"}, {"from": "prod", "to": "notify"}]
        frames += [{"highlight": ["scan", "notify"], "note": "New in this revision: a security scan before packaging, and a note to the team after promotion."}]
    return {"id": "diagram", "component": "Diagram", "direction": "down", "nodes": nodes, "edges": edges, "frames": frames,
            "summary": "Commit flows through build, lint and test to a canary, then to production or back" + (", with a security scan and a team note" if grown else "")}

def diagram_messages(sid):
    return _create(sid, [{"id": "root", "component": "Column", "children": ["intro", "diagram"]},
                         {"id": "intro", "component": "Text", "text": "The release pipeline, step by step."}, diagram_component()])

def sequence_messages(sid):
    comps = [
        {"id": "root", "component": "Card", "child": "col"},
        {"id": "col", "component": "Column", "children": ["intro", "seq"]},
        {"id": "intro", "component": "Text", "text": "How a card answer reaches the agent."},
        {"id": "seq", "component": "Sequence", "summary": "The app sends an action, the gateway wakes the agent, the agent calls a tool and replies",
         "actors": [{"id": "app", "label": "App"}, {"id": "gw", "label": "Gateway"}, {"id": "agent", "label": "Agent"}, {"id": "tool", "label": "Tool"}],
         "messages": [{"id": "m1", "from": "app", "to": "gw", "label": "ui.surface.action"}, {"id": "m2", "from": "gw", "to": "app", "label": "answered", "kind": "reply"},
                      {"id": "m3", "from": "gw", "to": "agent", "label": "hidden turn", "kind": "async"}, {"id": "m4", "from": "agent", "to": "tool", "label": "deploy()"},
                      {"id": "m5", "from": "tool", "to": "agent", "label": "ok", "kind": "reply"}, {"id": "m6", "from": "agent", "to": "agent", "label": "summarise", "kind": "self"},
                      {"id": "m7", "from": "agent", "to": "app", "label": "message.delta", "kind": "async"}],
         "frames": [{"highlight": ["m1", "m2"], "note": "The tap is sent once; the gateway closes the card and says so."},
                    {"highlight": ["m3"], "note": "The answer becomes a hidden turn for the agent."},
                    {"highlight": ["m4", "m5", "m6"], "note": "The agent does the work with its tools."},
                    {"highlight": ["agent", "app"], "note": "Its reply streams back into the chat."},
                    {"note": "The whole exchange."}]},
    ]
    return _create(sid, comps)

def bigdiagram_messages(sid):
    """55 nodes: past what the card draws, so the app lists them."""
    teams = ["Edge", "Auth", "Billing", "Search", "Media"]
    nodes = [{"id": f"n{i}", "label": f"{teams[i % 5]} service {i // 5 + 1}"} for i in range(55)]
    edges = [{"from": f"n{i}", "to": f"n{i + 1}"} for i in range(54)] + [{"from": f"n{i}", "to": f"n{i + 5}"} for i in range(0, 50, 7)]
    return _create(sid, [{"id": "root", "component": "Column", "children": ["big"]},
                         {"id": "big", "component": "Diagram", "summary": "Every service and what it calls", "nodes": nodes, "edges": edges}])

def table_messages(sid):
    comps = [
        {"id": "root", "component": "Column", "children": ["intro", "table", "t2", "radar"]},
        {"id": "intro", "component": "Text", "text": "Tap a column heading to sort: up, down, then back to this order."},
        {"id": "table", "component": "Table", "caption": "Services, as of 10:42",
         "columns": [{"key": "service", "label": "Service"}, {"key": "owner", "label": "Owner"}, {"key": "p95", "label": "p95", "format": "duration", "align": "end"},
                     {"key": "errors", "label": "Errors", "format": "percent", "align": "end"}, {"key": "build", "label": "Last build"},
                     {"key": "size", "label": "Image", "format": "bytes", "align": "end"}],
         "rows": {"@path": "/services"}},
        {"id": "t2", "component": "Text", "variant": "caption", "text": "A chart of a kind this app does not draw is shown as a table of the same data."},
        {"id": "radar", "component": "Chart", "kind": "radar", "summary": "Team scores by area", "provenance": "illustrative", "unit": "points", "as_of": "Q4",
         "series": [{"name": "Platform", "points": [{"x": "Speed", "y": 8}, {"x": "Safety", "y": 6}, {"x": "Cost", "y": 4}]},
                    {"name": "Apps", "points": [{"x": "Speed", "y": 5}, {"x": "Safety", "y": 9}, {"x": "Cost", "y": 7}]}]},
    ]
    services = [
        {"service": "gateway", "owner": "Ada", "p95": 212, "errors": 0.4, "build": "run 10", "size": 184549376},
        {"service": "Auth", "owner": "grace", "p95": 1200, "errors": 2, "build": "run 9", "size": 73400320},
        {"service": "billing", "owner": "Bob", "p95": 88, "errors": 0, "build": "run 100", "size": 536870912},
        {"service": "cache", "owner": "", "p95": None, "errors": 0.1, "build": "Run 2", "size": 9437184},
        {"service": "docs", "owner": "Ada", "p95": "n/a", "errors": 12.5, "build": "run 9", "size": 2048},
        {"service": "search", "owner": "Chidi", "p95": 640, "errors": 1.5, "build": "run 31", "size": 1288490188},
    ]
    return _create(sid, comps, {"services": services})

# kind -> (messages, title, fallback text, size hint blocks); LAST_DIAGRAM: session -> the diagram "grow" updates.
A2UI_DEMOS = {
    "a2ui_honest": (honest_messages, "Latency, honestly", "Two figures and three charts of latency and builds, each marked measured, estimated or unstated.",
                    [{"kind": "rows", "count": 2}, {"kind": "chart", "aspect": 1.7}, {"kind": "chart", "aspect": 1.7}, {"kind": "chart", "aspect": 1.7}, {"kind": "rows", "count": 1}]),
    "a2ui_diagram": (diagram_messages, "Release pipeline", "Commit, build, lint, test, package, canary, then production or roll back.",
                     [{"kind": "text", "lines": 1}, {"kind": "diagram", "aspect": 0.8}]),
    "a2ui_sequence": (sequence_messages, "From tap to reply", "App to gateway to agent to tool and back.", [{"kind": "text", "lines": 1}, {"kind": "diagram", "aspect": 1.3}]),
    "a2ui_bigdiagram": (bigdiagram_messages, "Service map", "55 services and the 62 calls between them.", [{"kind": "rows", "count": 8}]),
    "a2ui_table": (table_messages, "Services", "Six services with owner, p95, error rate, last build and image size.", [{"kind": "text", "lines": 1}, {"kind": "table", "count": 6}, {"kind": "table", "count": 3}]),
}
LAST_DIAGRAM = {}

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
    if p == "/health": return {"status": "ok"}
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
    if p.startswith("/api/sessions/") and p.endswith("/messages") and p.split("/")[3] in SESSION_ROWS:
        return {"messages": SESSION_ROWS[p.split("/")[3]]}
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
        body = await reader.readexactly(n) if n else b""
        LAST_BODY[0] = body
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
QUESTION_FUTURES = {}   # thread question id -> future the subagent.reply RPC resolves
async def handler(ws):
    async def send(o): await ws.send(json.dumps(o))
    async def event(sid, typ, payload): await send({"jsonrpc": "2.0", "method": "event", "params": {"type": typ, "session_id": sid, "payload": payload}})
    pending = {}
    SB.SB_CLIENTS.add(send)   # self-build runs are told to every open socket
    await event(None, "gateway.ready", {"version": "mock"})

    async def say(sid, reply):
        for i in range(0, len(reply), 5):
            await event(sid, "message.delta", {"text": reply[i:i+5]}); await asyncio.sleep(0.04)
        await event(sid, "message.complete", {"text": reply, "usage": {"context_used": 4200, "context_max": 200000}})

    async def clarify_turn(sid, text):
        await event(sid, "message.start", {})
        k = next(counter); wid = f"srv-{k}"
        # As the real gateway does (tui_gateway/server.py _clarify_block): a server request whose
        # suggested choice is marked in its text, answered by one response frame {"answers": {qid: ...}};
        # an empty result is Skip. There is no clarify.respond method.
        fut = asyncio.get_running_loop().create_future(); pending[wid] = fut
        await send({"jsonrpc": "2.0", "id": wid, "method": "clarify", "params": {"session_id": sid,
                    "questions": [{"qid": "q1", "question": "Which branch should I deploy?", "choices": ["staging (Recommended)", "main", "release/3.0"], "multi_select": False}]}})
        try: res = await asyncio.wait_for(fut, 120)
        except asyncio.TimeoutError: res = {}
        answer = (res.get("answers") or {}).get("q1")
        await say(sid, f"Deploying **{answer}**." if answer else "Skipped, so I won't deploy.")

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
        if "brainstorm" in text.lower() or "wiki" in text.lower() or "issue" in text.lower(): 
            await say(sid, IDEAS_REPLY); record(sid, "assistant", IDEAS_REPLY); RUNNING.discard(stored(sid)); return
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

    async def routed_turn(sid, text, how):
        await asyncio.sleep(0.3)
        await event(sid, "message.start", {})
        reply = "Short answer from the quick model: " + (text[:80] or "done") + "."
        for i in range(0, len(reply), 8):
            await event(sid, "message.delta", {"text": reply[i:i+8]}); await asyncio.sleep(0.02)
        by = dict(ASSIST["route"]["candidates"][0], route=how)
        await event(sid, "message.complete", {"text": reply, "answered_by": by, "usage": {"context_used": 4200, "context_max": 200000}})
        record(sid, "assistant", reply); RUNNING.discard(stored(sid))

    async def quiet(sid, typ, payload):
        try: await event(sid, typ, payload)
        except Exception: pass   # the app reconnected; the roster repairs what it missed

    async def run_thread(sid, t, steps, question=None):
        """Plays one thread: tool steps, an optional question, then completion."""
        sa = t["subagent_id"]; base = {"subagent_id": sa, "goal": t["goal"], "delegation_id": t["delegation_id"], "model": t["model"]}
        for i, (tool, args, say) in enumerate(steps):
            if t["status"] != "running": return
            await asyncio.sleep(2.5)
            t["step"] = {"id": f"st{i}", "text": say, "calls": i + 1, "at": time.time()}
            await quiet(sid, "subagent.thinking", {**base, "text": say, "step": t["step"]})
            await asyncio.sleep(1.0)
            t["tool_count"] += 1; t["last_tool"] = tool; t["log"].append(("tool", tool, args))
            await quiet(sid, "subagent.tool", {**base, "tool_name": tool, "tool_preview": json.dumps(args), "tool_count": t["tool_count"], "step": t["step"]})
            if i == 0 and question is None:
                msg = {"type": "async_delegation_message", "kind": "update", "message_id": f"{sa}-u1", "subagent_id": sa,
                       "goal": t["goal"], "text": "Found **3 modules**: app, core and feature-chat. Reading the build files next.", "sent_at": time.time()}
                await quiet(sid, "subagent.message", msg)
                SESSION_ROWS.setdefault(stored_of(sid), []).append({"id": f"{sa}-u1", "role": "user", "timestamp": time.time(),
                    "content": f"[THREAD UPDATE — {sa}]\nThread task: {t['goal']}\n--- UPDATE ---\n{msg['text']}"})
        if question and t["status"] == "running":
            qid = question["question_id"]
            fut = asyncio.get_running_loop().create_future(); QUESTION_FUTURES[qid] = fut
            t["question"] = {**question, "asked_at": time.time()}
            await quiet(sid, "subagent.question", {**base, "status": "pending", **question})
            await quiet(sid, "subagent.message", {"type": "async_delegation_message", "kind": "question", "message_id": f"{sa}-{qid}", "subagent_id": sa,
                "goal": t["goal"], "question_id": qid, "text": question["text"], "options": question["options"], "sent_at": time.time(), "timeout_seconds": 300})
            try:
                answer = await asyncio.wait_for(fut, 300); status = "answered"
            except asyncio.TimeoutError:
                answer = None; status = "expired"
            QUESTION_FUTURES.pop(qid, None); t["question"] = None
            if t["status"] != "running": return
            await quiet(sid, "subagent.question", {**base, "question_id": qid, "status": status, "answer": answer, "answered_by": "user" if answer else None})
            t["log"].append(("say", f"Going with {answer or 'the default'}.", None))
            await asyncio.sleep(2)
            t["tool_count"] += 1; t["log"].append(("tool", "write_file", {"path": "RELEASE_NOTES.md"}))
            await quiet(sid, "subagent.tool", {**base, "tool_name": "write_file", "tool_count": t["tool_count"]})
        if t["status"] != "running": return
        await asyncio.sleep(2)
        t["status"] = "completed"; t["ended_at"] = time.time(); t["step"] = None
        t["title"] = t["goal"]
        t["result_line"] = t["summary"].split(".")[0] + "."
        t["log"].append(("say", t["summary"], None))
        await quiet(sid, "subagent.complete", {**base, "status": "completed", "summary": t["summary"], "tool_count": t["tool_count"],
            "duration_seconds": round(t["ended_at"] - t["started_at"], 1), "child_session_id": t["child_session_id"], "result_line": t["result_line"], "title": t["title"]})
        SESSION_ROWS.setdefault(stored_of(sid), []).append({"id": f"{sa}-report", "role": "user", "timestamp": time.time(),
            "content": f"[ASYNC DELEGATION COMPLETE — {t['delegation_id']}]\nOriginal goal: {t['goal']}\nStatus: completed  Duration: {round(t['ended_at'] - t['started_at'], 1)}s\n--- RESULT ---\n{t['summary']}"})
        SESSION_ROWS[t["child_session_id"]] = transcript_rows(t)

    async def thread_turn(sid, text):
        """A turn whose coordinator starts two threads, then answers while they run on."""
        stored = stored_of(sid); n = next(counter); d = f"del-{n}"
        rows = SESSION_ROWS.setdefault(stored, [])
        rows.append({"id": f"u-{n}", "role": "user", "content": text, "timestamp": time.time()})
        await asyncio.sleep(0.4)
        await event(sid, "message.start", {})
        await event(sid, "tool.start", {"tool_id": f"dt{n}", "name": "delegate_task", "purpose": "Starting 2 threads"})
        goals = [("Survey the repository layout", "The repo has three modules. app holds the UI, core the network and models, feature-chat the transcript."),
                 ("Draft release notes for the next version", "Release notes drafted in RELEASE_NOTES.md with five user-facing changes.")]
        threads = THREADS.setdefault(sid, {})
        made = []
        for i, (goal, summary) in enumerate(goals):
            sa = f"sa-{n}-{i + 1}"
            t = {"subagent_id": sa, "goal": goal, "summary": summary, "delegation_id": d, "model": "claude-sonnet-5-5", "started_at": time.time(),
                 "tool_count": 0, "status": "running", "child_session_id": f"child-{sa}", "log": [], "step": None}
            threads[sa] = t; made.append(t)
            payload = {"subagent_id": sa, "goal": goal, "delegation_id": d, "task_index": i, "task_count": 2, "model": t["model"], "depth": 0}
            await event(sid, "subagent.spawn_requested", payload)
            await event(sid, "subagent.start", payload)
        await event(sid, "tool.complete", {"tool_id": f"dt{n}", "summary": "Started 2 threads", "duration_s": 0.2})
        reply = "I started two threads: one surveys the repository, the other drafts release notes. I'll report back when they finish."
        for i in range(0, len(reply), 6):
            await event(sid, "message.delta", {"text": reply[i:i+6]}); await asyncio.sleep(0.03)
        await event(sid, "message.complete", {"text": reply, "usage": {"context_used": 5100, "context_max": 200000}})
        rows.append({"id": f"a-{n}", "role": "assistant", "content": reply, "timestamp": time.time(),
                     "tool_calls": [{"id": f"dt{n}", "function": {"name": "delegate_task", "arguments": "{}"}}]})
        rows.append({"role": "tool", "tool_call_id": f"dt{n}", "content": "Started 2 threads"})
        KANBAN[sid] = [{"task_id": f"k-{n}", "board": "hermes", "title": "Refresh store screenshots", "status": "running",
                        "update": "Capturing the chat screen", "created_at": time.time(), "updated_at": time.time(),
                        "runs": [{"run_id": 1, "status": "running", "transcript": True, "started_at": time.time()}], "runs_total": 1}]
        asyncio.create_task(run_thread(sid, made[0], [("read_file", {"path": "settings.gradle.kts"}, "Reading the module list"),
                                                      ("search_files", {"pattern": "build.gradle.kts"}, "Finding build files"),
                                                      ("read_file", {"path": "app/build.gradle.kts"}, "Reading the app build")]))
        asyncio.create_task(run_thread(sid, made[1], [("terminal", {"command": "git log --oneline -20"}, "Reading recent commits")],
                                       question={"question_id": f"q-{n}", "text": "Which version should the notes cover?", "options": ["v2.4", "v2.5"]}))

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
        if kind == "a2ui_grow":
            # The same surface, one revision on: a patch that replaces the Diagram component.
            e = SURFACES.get(LAST_DIAGRAM.get(sid))
            if e is None:
                await say(sid, "There is no diagram to grow yet. Ask for a diagram first."); return
            await say(sid, "I added a security scan and a team note to the pipeline above.")
            msg = {"version": "1.0", "updateComponents": {"surfaceId": e["surface_id"], "components": [diagram_component(grown=True)]}}
            base = e["revision"]; e["revision"] += 1; e["payload"]["messages"].append(msg)
            e["fallback_text"] = "Commit, build, lint, test, security scan, package, canary, then production (and a team note) or roll back."
            await event(sid, "ui.surface.patch", {"surface_id": e["surface_id"], "base_revision": base, "revision": e["revision"], "messages": [msg],
                                                  "fallback_text": e["fallback_text"]})
            return
        await say(sid, "Here it is:")
        if kind in A2UI_DEMOS:
            build, title, fallback, blocks = A2UI_DEMOS[kind]
            hint = {"v": 1, "blocks": blocks}; msgs = build(surf)
            if kind == "a2ui_honest":
                # Written in two parts, so the card is seen holding its height while it streams.
                part = [{"version": "1.0", "createSurface": {**msgs[0]["createSurface"], "components": msgs[0]["createSurface"]["components"][:4]}}]
                await event(sid, "ui.surface.stream", {"surface_id": surf, "revision": 1, "seq": 0, "messages": part, "size_hint": hint})
                await asyncio.sleep(1.5)
            if kind == "a2ui_diagram": LAST_DIAGRAM[sid] = surf
            e = envelope(surf, "a2ui", title, fallback, {"messages": msgs}, size_hint=hint)
        elif kind == "a2ui":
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
        error = None
        info = {"capabilities": THREAD_CAPS, "coordinator_mode": False}
        if method == "session.create":
            n = next(counter); result = {"session_id": f"rt-{n}", "stored_session_id": f"ws-{n}", "info": info}
            RT2WS[f"rt-{n}"] = f"ws-{n}"
        elif method == "session.resume":
            result = {"session_id": params["session_id"], "stored_session_id": params["session_id"], "running": stored(params["session_id"]) in RUNNING, "info": info}
        elif SB.handles(method, params):   # a tagged prompt, or a selfbuild.* call
            result, error = await SB.rpc(method, params)
        elif method == "prompt.submit" and wants_threads(params.get("text")):
            asyncio.create_task(thread_turn(params["session_id"], params.get("text", "")))
            result = {"ok": True}
        elif method == "prompt.submit" and params.get("route") in ("quick", "delegate"):
            # Auto-route: this turn alone runs on the quick model, and the reply says so.
            record(params["session_id"], "user", params.get("text", "")); RUNNING.add(stored(params["session_id"]))
            asyncio.create_task(routed_turn(params["session_id"], params.get("text", ""), params["route"]))
            result = {"ok": True}
        elif method == "prompt.submit":
            record(params["session_id"], "user", params.get("text", "")); RUNNING.add(stored(params["session_id"]))
            if "drop" in params.get("text", "").lower():
                asyncio.create_task(dropping_turn(ws, event, params["session_id"], params.get("text", "")))
            elif surface_kind(params.get("text", "")):
                asyncio.create_task(surface_turn(params["session_id"], params.get("text", "")))
            else:
                asyncio.create_task(turn(params["session_id"], params.get("text", "")))
            result = {"ok": True}
        elif method in ("session.branch", "session.branch_whole"):
            # A new chat holding the parent's stored rows, up to through_message_id when given.
            n = next(counter); parent = stored(params["session_id"]); rows = list(TRANSCRIPTS.get(parent, []))
            through = params.get("through_message_id")
            if through is not None:
                ids = [r["id"] for r in rows]
                if through not in ids: error = {"code": 4008, "message": "branch boundary not found"}
                else: rows = rows[:ids.index(through) + 1]
            if error is None:
                if not rows: rows = [{"role": "user", "content": "Can you tidy the build script?", "timestamp": time.time() - 60},
                                     {"role": "assistant", "content": "Here is the plan for the build (copied from the parent chat).", "timestamp": time.time() - 50}]
                TRANSCRIPTS[f"ws-{n}"] = [dict(r, id=next(ROW_IDS)) for r in rows]; RT2WS[f"rt-{n}"] = f"ws-{n}"
                title = params.get("name") or (rows[0]["content"][:32] + " (branch)")
                BRANCH_TITLES[f"ws-{n}"] = title
                result = {"session_id": f"rt-{n}", "stored_session_id": f"ws-{n}", "title": title, "parent": parent, "message_count": len(rows), "info": info, "messages_omitted": True}
        elif method and method.startswith("assist."):
            result, error = assist_rpc(method, params, stored(params.get("session_id") or ""), next(counter) if method == "assist.branch" else 0)
        elif method == "projects.list": result = {"projects": PROJECTS}
        elif method == "projects.project_sessions": result = {"project": {"sessions": [{"id": "s1"}]}}
        elif method == "keys.list": result = {"slots": KEYS}
        elif method == "projects.create": result = create_project(params)
        elif method == "projects.add_folder": result = add_project_folder(params)
        elif method == "session.workspace.move": result = {"ok": True, "scope": {"cwd": params.get("cwd")}}
        elif method == "config.set":
            print("config.set", params.get("key"), params.get("value"), flush=True)
            result = {"ok": True}
        # Agent threads: a resumed chat names its stored id (ws-N); threads are filed under rt-N.
        elif method and (method.startswith("subagent.") or method.startswith("kanban.") or method == "session.mode.set"):
            sid = params.get("session_id") or ""
            threads = THREADS.get("rt-" + sid[3:] if sid.startswith("ws-") else sid, {})
            t = threads.get(params.get("subagent_id"))
            if method == "subagent.list":
                result = {"subagents": [thread_row(x) for x in threads.values() if x["status"] == "running"],
                          "finished": [finished_row(x) for x in threads.values() if x["status"] != "running"], "queued": [], "delegations": []}
            elif t is None and method.startswith("subagent."):
                error = {"code": 4040, "message": "No such thread"}
            elif method == "subagent.tail": result = {"available": True, "text": tail_text(t)}
            elif method == "subagent.transcript":
                result = {"available": True, "title": t.get("title"), "messages": transcript_rows(t),
                          "live": {"step": t.get("step"), "tools": [{"id": "live", "name": t["last_tool"]}] if t["status"] == "running" and t.get("last_tool") else []}}
            elif method == "subagent.steer":
                t["log"].append(("steer", params.get("text", ""), None))
                result = {"status": "queued" if t["status"] == "running" else "rejected"}
            elif method == "subagent.interrupt":
                found = t["status"] == "running"
                if found:
                    t["status"] = "interrupted"; t["ended_at"] = time.time()
                    asyncio.create_task(quiet(sid, "subagent.complete", {"subagent_id": t["subagent_id"], "goal": t["goal"], "status": "interrupted", "tool_count": t["tool_count"]}))
                result = {"found": found}
            elif method == "subagent.reply":
                fut = QUESTION_FUTURES.get(params.get("question_id"))
                if fut is None or fut.done(): error = {"code": 4090, "message": "No longer waiting for an answer."}
                else: fut.set_result(params.get("text")); result = {"ok": True}
            elif method == "subagent.continue":
                if t["status"] == "running": result = {"status": "rejected", "error": "The thread is still running."}
                else:
                    t.update({"status": "running", "started_at": time.time(), "tool_count": 0, "summary": "Follow-up done: " + params.get("text", "")})
                    t["log"].append(("steer", params.get("text", ""), None))
                    asyncio.create_task(run_thread(sid, t, [("read_file", {"path": "README.md"}, "Picking up the follow-up")]))
                    result = {"status": "dispatched", "delegation_id": t["delegation_id"], "child_session_id": t["child_session_id"]}
            elif method == "session.mode.set": result = {"coordinator": bool(params.get("coordinator"))}
            elif method == "kanban.threads": result = {"threads": KANBAN.get("rt-" + sid[3:] if sid.startswith("ws-") else sid, [])}
            elif method == "kanban.thread.transcript":
                result = {"available": True, "running": True, "run_id": 1, "truncated": False,
                          "rows": [{"text": "Opened the emulator and signed in to the mock gateway."}, {"text": "Captured the chat list. Working on the chat screen now."}]}
        elif method == "delegation.status":
            active = [thread_row(x) for ts in THREADS.values() for x in ts.values() if x["status"] == "running"]
            result = {"active": active, "paused": DELEGATION["paused"], "max_concurrent_children": 3}
        elif method == "delegation.pause":
            DELEGATION["paused"] = bool(params.get("paused")); result = {"paused": DELEGATION["paused"]}
        # Project boards: project p1 has a Beads board and one epic run.
        elif method in ("projects.beads", "projects.beads.issue", "epic_runs.live", "epic_runs.card"):
            if params.get("id") != "p1":
                error = {"code": 5062, "message": "No such project"}
            elif method == "projects.beads":
                result = {"project_id": "p1", "read_at": int(time.time()), "beads_present": True, "issues": BOARD_ISSUES, "done_total": 14, "truncated": False}
            elif method == "projects.beads.issue":
                row = next((r for r in BOARD_ISSUES if r["id"] == params.get("issue_id")), None)
                if row is None: error = {"code": 5065, "message": "No such issue"}
                else: result = {"issue": {**row, **BOARD_DETAIL.get(row["id"], {})}}
            elif method == "epic_runs.live": result = board_live()
            else:
                result = board_card(params.get("issue_id"))
                if result is None: error = {"code": 5065, "message": "No such run card"}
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
        if error is not None:
            await send({"jsonrpc": "2.0", "id": mid, "error": error}); continue
        await send({"jsonrpc": "2.0", "id": mid, "result": result})
    SB.SB_CLIENTS.discard(send)


# ---- Assist: triage (route + topic), topic branches, wiki capture, notes ----
# Words in the message steer the mock judge: "quick"/"what is" -> quick model, "delegate" in a
# routed chat -> helper, "new topic" -> a sure new topic, "by the way" -> a tangent.
ASSIST = {
    "route": {"quick_model": None, "judge_model": {"provider": "google-ai-ultra", "id": "gemini-3.5-flash-lite", "label": "Gemini Flash-Lite"},
              "candidates": [
                  {"provider": "google-ai-ultra", "id": "gemini-3.5-flash-lite", "label": "Gemini Flash-Lite", "subscription": True, "speed": "fast", "available": True},
                  {"provider": "anthropic", "id": "claude-haiku-5-5", "label": "Claude Haiku 5.5", "subscription": True, "speed": "fast", "available": True},
                  {"provider": "openrouter", "id": "small-paid", "label": "Small (pay per use)", "subscription": False, "speed": "fast", "available": True}]},
    "enrich": {"eagerness": 2},
    "capture": {"mode": "suggest", "wiki_path": "Resources/Wiki", "available": True},
    "drift": {"available": True},
    "mindmap": {"folder": "Mind Maps", "available": True},
}
NOTES = {"Launch plan": "---\nhermes-mindmap: 1\n---\n# Launch plan\n- Audience\n  - Early adopters\n  - Teams\n- Channels\n  - Blog\n  - Newsletter\n- Risks\n  - Timing\n"}

def _note_hash(text): return hashlib.sha256(text.encode()).hexdigest()

def assist_rpc(method, params, sid, n):
    text = (params.get("text") or "").lower()
    if method == "assist.settings.get": return ASSIST, None
    if method == "assist.settings.set":
        for k, v in params.items():
            if isinstance(v, dict) and k in ASSIST: ASSIST[k].update(v)
        return ASSIST, None
    if method == "assist.triage":
        quick = any(w in text for w in ("quick", "what is", "convert", "rename"))
        route = {"route": "delegate" if "chore" in text else "quick" if quick else "main", "tier": "simple" if quick else "complex",
                 "confidence": 0.9, "reason": "mock rules", "source": "rules", "quick_model": ASSIST["route"]["candidates"][0]}
        label, conf = ("new_topic", 0.97) if "new topic" in text else ("new_topic", 0.88) if "unrelated" in text else ("tangent", 0.8) if "by the way" in text else ("continuation", 0.9)
        drift = {"label": label, "confidence": conf, "title": (params.get("text") or "")[:40].strip().capitalize() if label != "continuation" else None, "short": False, "source": "judge"}
        return {"route": route, "drift": drift, "elapsed_ms": 40}, None
    if method == "assist.branch":
        title = params.get("title") or (params.get("text") or "New topic")[:40]
        TRANSCRIPTS[f"ws-{n}"] = []; RT2WS[f"rt-{n}"] = f"ws-{n}"; BRANCH_TITLES[f"ws-{n}"] = title
        return {"stored_session_id": f"ws-{n}", "title": title, "summary": "Starts from a short summary of the earlier chat."}, None
    if method == "assist.merge_back":
        return {"text": "From the branch: we settled on the simpler plan, with two open questions."}, None
    if method == "assist.capture":
        return {"items": [
            {"id": "c1", "title": "Build folder is safe to delete", "kind": "fact", "body_md": "`build/` holds only generated output. Deleting it forces a clean rebuild.", "tags": ["build"], "confidence": 0.9},
            {"id": "c2", "title": "Prefer the wrapper script", "kind": "decision", "body_md": "Use `./gradlew` rather than a system Gradle so versions match.", "tags": ["build", "tooling"], "confidence": 0.8}],
            "round_summary": "Cleaned the build folder and agreed how to build."}, None
    if method == "assist.capture.save":
        return {"saved": [{"path": "Resources/Wiki/" + i.get("title", "Note") + ".md", "title": i.get("title", "Note")} for i in params.get("items", [])]}, None
    if method == "assist.wiki.search":
        return {"hits": [{"path": "Resources/Wiki/Build.md", "title": "Build", "snippet": "How this project builds and what is safe to delete."}]}, None
    if method == "assist.notes.list":
        return {"notes": [{"name": n_, "title": t.split("# ", 1)[-1].split("\n", 1)[0] if "# " in t else n_, "modified_at": time.time() - 3600,
                           "hash": _note_hash(t), "nodes": sum(1 for l in t.splitlines() if l.lstrip().startswith(("- ", "# ")))} for n_, t in NOTES.items()]}, None
    if method == "assist.notes.get":
        t = NOTES.get(params.get("name"))
        return ({"name": params["name"], "content": t, "hash": _note_hash(t)}, None) if t is not None else ({}, {"code": 4004, "message": "no such mind map"})
    if method == "assist.notes.put":
        old = NOTES.get(params.get("name"))
        if old is not None and params.get("base_hash") and params["base_hash"] != _note_hash(old):
            return {}, {"code": 4090, "message": "the note changed since it was read"}
        NOTES[params["name"]] = params.get("content", "")
        return {"name": params["name"], "hash": _note_hash(NOTES[params["name"]])}, None
    if method == "assist.notes.delete":
        NOTES.pop(params.get("name"), None); return {}, None
    if method == "assist.mindmap.expand":
        topic = (params.get("path") or [params.get("root") or "Idea"])[-1]
        return {"children": [{"text": topic + ": who it is for"}, {"text": topic + ": first step", "note": "Start small."}, {"text": topic + ": what could go wrong"}]}, None
    if method == "assist.mindmap.from_chat":
        return {"title": "Map of this chat", "markdown": "---\nhermes-mindmap: 1\n---\n# Map of this chat\n- Build\n  - Clean the build folder\n  - Use the wrapper\n- Open questions\n  - Release signing\n"}, None
    return {}, {"code": -32601, "message": "Method not found"}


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

GEMINI["google_ai_ultra"] = {
    "labels": ["subscription"], "installed": True, "signed_in": False, "email": None, "expires_at": None,
    "default_model": "gemini-4-hydrogen", "paused_until": None, "pause_reason": None, "pilot_ends": "2027-01-09", "unavailable_reason": None,
    "models": [{"id": "gemini-4-hydrogen", "label": "Gemini 4 Hydrogen", "thinking_levels": ["low", "medium", "high", "xhigh"], "default_level": "high"},
               {"id": "gemini-4-neon", "label": "Gemini 4 Neon", "thinking_levels": ["low", "medium", "high", "xhigh"], "default_level": "medium"},
               {"id": "gemini-4-carbon", "label": "Gemini 4 Carbon", "thinking_levels": ["low", "medium", "high"], "default_level": "medium"},
               {"id": "gemini-3.5-flash-lite", "label": "Gemini 3.5 Flash-Lite", "thinking_levels": ["minimal", "low", "medium", "high"], "default_level": "low"}]}

def gemini_ultra(path, data):
    u = GEMINI["google_ai_ultra"]
    # The mock "Google" page is the mock itself: it redirects straight to the loopback address.
    if path.endswith("/signin/start"): return {"auth_url": "https://example.invalid/mock-google", "port": 8085, "state": "mock-state"}
    if path.endswith("/signin/complete"):
        u.update(signed_in=True, email="you@example.com", expires_at=time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime(time.time() + 7 * 86400)))
    if path.endswith("/signout"): u.update(signed_in=False, email=None, expires_at=None)
    return GEMINI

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
BRANCH_TITLES = {}  # stored session id -> title of a chat made by session.branch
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
    sb = SB.sb_route(method, p, q, data)
    if sb is not None: return sb
    push = SB.push_route(method, p, q, data)
    if push is not None: return push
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
    if p.startswith("/api/gemini/ultra/") and method == "POST": return gemini_ultra(p, data)
    if p == "/api/gemini/key/test":
        ok = GEMINI["gemini_api"].get("key_ref", "").startswith("op://")
        GEMINI["gemini_api"]["key_state"] = "ok" if ok else "unset"
        return {"ok": ok, "state": "ok" if ok else "unset", "message": "" if ok else "No key reference saved"}
    if p == "/api/sessions" and TRANSCRIPTS:
        # Chats made in the app, newest first, so Chats has rows for spaces and source filtering.
        return {"sessions": [{"id": sid, "title": BRANCH_TITLES.get(sid) or rows[0]["content"][:40], "source": "mobile", "message_count": len(rows),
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

# Self-build ("Improvements") lives in mock_selfbuild.py. `python3 -I` leaves this folder off the path.
sys.path.insert(0, __import__("os").path.dirname(__import__("os").path.abspath(__file__)))
import mock_selfbuild as SB
SB.init(globals())

async def main(port):
    server = await asyncio.start_server(conn, "0.0.0.0", port)
    async with server: await server.serve_forever()

asyncio.run(main(next((int(a) for a in sys.argv[1:] if a.isdigit()), 18778)))
