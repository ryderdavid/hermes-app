"""Self-build ("Improvements", docs/self-build-protocol.md) for mock_dashboard.py: scripted runs, channels, an APK."""
import asyncio, hashlib, itertools, sys, time

def init(host):
    """Borrows the dashboard mock's transcript store and helpers."""
    globals().update({k: host[k] for k in ("record", "stored", "TRANSCRIPTS", "BRANCH_TITLES", "hms", "Raw")})

def handles(method, params):
    if (method or "").startswith("selfbuild."): return True
    return method == "prompt.submit" and SB_ON and sb_tag(params.get("text")) is not None

async def rpc(method, params):
    """(result, error) for a tagged prompt.submit or a selfbuild.* call."""
    if method == "prompt.submit":
        # A tagged message files a run: stored, acknowledged later by the run, and no turn starts.
        record(params["session_id"], "user", params.get("text", ""))
        sb_new(params.get("text", ""), params["session_id"])
        return {"ok": True}, None
    return await sb_rpc(method, params)

# A message that starts with @Hermes files a run instead of starting a turn. The run walks
# filing -> working -> checking -> building -> ready in about 12 s. Words in the request steer it:
# "fail" fails the checks, "ask" stops at a question until it is answered. Environment:
#   MOCK_SELFBUILD=0            answer as a gateway without self-build (method not found, REST 404)
#   MOCK_SELFBUILD_APK=<path>   the APK every app dev build serves (else its download is a 404)
#   MOCK_SELFBUILD_VERSION=<v>  that APK's versionName (default 3.0.0-compose.16-dev.2)
#   MOCK_SELFBUILD_SPEED=<n>    run n times faster; also GET /api/selfbuild/mock?speed=<n>, or --fast (4x)
import os, re as _re
SB_ON = os.environ.get("MOCK_SELFBUILD", "1") != "0"
SB_APK = os.environ.get("MOCK_SELFBUILD_APK")
SB_APK_VERSION = os.environ.get("MOCK_SELFBUILD_VERSION", "3.0.0-compose.16-dev.2")
SB_SPEED = [float(os.environ.get("MOCK_SELFBUILD_SPEED", "4" if "--fast" in sys.argv else "1"))]
SB_CLIENTS = set()     # send coroutines of every open socket: runs are told to all of them
SB_RUNS = {}           # run id -> run, in filing order
SB_TASKS = {}          # run id -> the task walking it
SB_ANSWERS = {}        # run id -> future the answer resolves
SB_LOGS = {}           # run id -> log lines
SB_IDS = itertools.count(1)
SB_BUILD_IDS = itertools.count(7)
DEV_PKG = "com.ryderdavid.hermes_you.compose.dev"; MAIN_PKG = "com.ryderdavid.hermes_you.compose"

def sb_apk_facts():
    if SB_APK and os.path.exists(SB_APK):
        data = open(SB_APK, "rb").read()
        return hashlib.sha256(data).hexdigest(), len(data)
    return "0" * 64, 14_200_000

def sb_build(target, channel, version, n, notes, bead="hc-m00", attempt=1, age=0):
    b = {"id": f"{target}-{'dev' if channel == 'dev' else 'main'}-{n:04d}", "target": target, "channel": channel, "version": version,
         "tag": f"dev/{bead}-{attempt}" if channel == "dev" else f"v{version}", "commit": hashlib.sha1(f"{target}{n}".encode()).hexdigest(),
         "notes": notes, "created_at": time.time() - age, "apk": None, "gateway": None}
    if target == "app":
        sha, size = sb_apk_facts()
        b["apk"] = {"sha256": sha, "size": size, "package": DEV_PKG if channel == "dev" else MAIN_PKG}
    else:
        b["gateway"] = {"url": "http://10.0.2.2:9121" if channel == "dev" else "http://10.0.2.2:18778", "api_port": 8652 if channel == "dev" else 8642, "healthy": True}
    return b

SB_CHANNELS = {
    "app": {"dev": {"current": sb_build("app", "dev", "3.0.0-compose.16-dev.6", 6, "- The chat list keeps its place after a refresh.", "hc-k2p", age=86400), "previous": None},
            "stable": {"current": sb_build("app", "stable", "3.0.0-compose.16", 16, "- Home shows running chats.", age=3 * 86400),
                       "previous": sb_build("app", "stable", "3.0.0-compose.15", 15, "- Faster reconnect.", age=9 * 86400)}},
    "gateway": {"dev": {"current": None, "previous": None},
                "stable": {"current": sb_build("gateway", "stable", "0.14.2", 142, "- Sessions resume after a restart.", age=2 * 86400),
                           "previous": sb_build("gateway", "stable", "0.14.1", 141, "- Cron jobs keep their history.", age=12 * 86400)}},
}

def sb_tag(text):
    """(target hint, body) when text is tagged as the protocol defines it, else None."""
    t = (text or "").strip()
    if t.startswith("```") or t.startswith("~~~"): return None
    m = _re.match(r"@hermes(?=$|[\s,:])[,:]?\s*", t, _re.I)
    if not m: return None
    rest = t[m.end():]
    w = _re.match(r"(\w+)(?=$|[\s,:])[,:]?\s*", rest)
    word = w.group(1).lower() if w else ""
    if word in ("app", "android", "compose"): return "app", rest[w.end():].strip()
    if word in ("gateway", "server", "agent", "dashboard"): return "gateway", rest[w.end():].strip()
    return None, rest.strip()

SB_ACTIONS = {"filing": ["abandon"], "working": ["abandon"], "checking": ["abandon"], "building": ["abandon"], "needs_input": ["answer", "abandon"],
              "ready": ["promote", "rollback", "abandon"], "promoting": [], "promoted": ["rollback"], "failed": ["retry"], "abandoned": ["retry"], "rolled_back": ["retry"]}

async def sb_tell(run):
    run["updated_at"] = time.time(); run["actions"] = list(SB_ACTIONS.get(run["state"], []))
    sid = (run.get("origin") or {}).get("session_id")
    params = {"type": "selfbuild.run", "payload": {"run": run, "channels": SB_CHANNELS}}
    if sid: params["session_id"] = sid
    for send in list(SB_CLIENTS):
        try: await send({"jsonrpc": "2.0", "method": "event", "params": params})
        except Exception: SB_CLIENTS.discard(send)

async def sb_step(run, state, phase, seconds, log=None):
    run["state"] = state; run["phase_text"] = phase
    SB_LOGS[run["id"]].append(f"[{hms(time.time())}] {state}: {log or phase}")
    await sb_tell(run); await asyncio.sleep(seconds / SB_SPEED[0])

def sb_title(body):
    line = body.split("\n")[0].strip().rstrip(".") or "An improvement to Hermes"
    line = line[0].upper() + line[1:]
    return line if len(line) <= 60 else line[:57].rstrip() + "…"

async def sb_walk(run, fresh=True):
    """One attempt, from filing (or from working, on a retry) to ready, failed, or a question."""
    rid = run["id"]; low = run["request"].lower(); app = None
    try:
        if fresh:
            await sb_step(run, "filing", "Writing up the issue", 1.5)
            hint, body = sb_tag(run["request"]) or (None, run["request"])
            run["title"] = sb_title(body); run["kind"] = "feature" if any(w in low for w in ("add ", "feature", "could you", "want")) else "bug"
            run["bead_id"] = "hc-m%02d" % int(rid.rsplit("_", 1)[1])
            run["target"] = run["target"] or hint
            if _re.search(r"\bask\b", low) and run["target"] is None:
                run["question"] = {"text": "Is this about the app or the gateway?", "options": [{"id": "app", "label": "The app"}, {"id": "gateway", "label": "The gateway"}]}
                fut = asyncio.get_running_loop().create_future(); SB_ANSWERS[rid] = fut
                run["state"] = "needs_input"; run["phase_text"] = "Waiting for your answer"; await sb_tell(run)
                answer = await fut; SB_ANSWERS.pop(rid, None); run["question"] = None
                run["target"] = answer if answer in ("app", "gateway") else "app"
                SB_LOGS[rid].append(f"[{hms(time.time())}] answered: {answer}")
            run["target"] = run["target"] or ("gateway" if any(w in low for w in ("gateway", "server", "cron")) else "app")
            sid = (run.get("origin") or {}).get("session_id")
            if sid: record(sid, "assistant", f"Filed {run['bead_id']} ({run['target']}). I'll tell you when a dev build is ready.")
        app = run["target"] == "app"
        await sb_step(run, "working", "Reading the code around it", 1.5)
        await sb_step(run, "working", "Editing Composer.kt" if app else "Editing tui_gateway/server.py", 2)
        await sb_step(run, "checking", "Running unit tests", 1.5)
        if _re.search(r"\bfail", low) and run["attempt"] == 1:
            run["error"] = {"phase": "checking", "summary": "2 unit tests failed in ComposerTest." if app else "2 tests failed in test_gateway.py.",
                            "log_tail": "ComposerTest > send button stays aligned FAILED\n    expected:<48> but was:<44>\nComposerTest > folded pill keeps its height FAILED\n\n412 tests completed, 2 failed"}
            run["state"] = "failed"; run["phase_text"] = None
            SB_LOGS[rid].append(f"[{hms(time.time())}] failed: {run['error']['summary']}")
            if (run.get("origin") or {}).get("session_id"): record(run["origin"]["session_id"], "assistant", f"Improvement failed for {run['bead_id']}: {run['error']['summary']}")
            await sb_tell(run); return
        await sb_step(run, "checking", "Running lint", 1.5)
        await sb_step(run, "building", "Building the dev APK" if app else "Starting the dev gateway", 2.5)
        n = next(SB_BUILD_IDS)
        version = (SB_APK_VERSION if SB_APK else f"3.0.0-compose.16-dev.{n}") if app else f"0.14.3-dev.{n}"
        build = sb_build(run["target"], "dev", version, n, "- " + run["title"] + ".\n- Covered by a new test.", run["bead_id"], run["attempt"])
        ch = SB_CHANNELS[run["target"]]["dev"]; ch["previous"], ch["current"] = ch["current"], build
        run["build"] = build; run["error"] = None; run["state"] = "ready"; run["phase_text"] = None
        SB_LOGS[rid].append(f"[{hms(time.time())}] ready: published {build['id']} ({build['version']}), tag {build['tag']}")
        if (run.get("origin") or {}).get("session_id"): record(run["origin"]["session_id"], "assistant", f"Dev build ready for {run['bead_id']}: {build['version']}.")
        await sb_tell(run)
    except asyncio.CancelledError:
        pass

def sb_new(text, session_id=None, target=None):
    rid = "sb_%04d" % next(SB_IDS); sid = stored(session_id) if session_id else None
    rows = TRANSCRIPTS.get(sid) or []
    run = {"id": rid, "created_at": time.time(), "updated_at": time.time(), "state": "filing", "target": target, "kind": "bug",
           "title": "", "request": text, "bead_id": None,
           "origin": {"session_id": sid, "session_title": BRANCH_TITLES.get(sid) or (rows[0]["content"][:40] if rows else None), "platform": "app", "project_name": None} if sid else None,
           "phase_text": "Writing up the issue", "attempt": 1, "build": None, "error": None, "question": None, "actions": ["abandon"]}
    SB_RUNS[rid] = run; SB_LOGS[rid] = [f"[{hms(time.time())}] request: {text}"]
    SB_TASKS[rid] = asyncio.create_task(sb_walk(run))
    return run

async def sb_promote(run):
    target = run["target"]; rid = run["id"]
    await sb_step(run, "promoting", "Building the signed release" if target == "app" else "Deploying to the live gateway", 2.5)
    await sb_step(run, "promoting", "Publishing the release" if target == "app" else "Restarting the gateway", 2)
    n = next(SB_BUILD_IDS)
    version = "3.0.0-compose.17" if target == "app" else "0.14.3"
    build = sb_build(target, "stable", version, n, run["build"]["notes"], run["bead_id"], run["attempt"])
    ch = SB_CHANNELS[target]["stable"]; ch["previous"], ch["current"] = ch["current"], build
    run["build"] = build; run["state"] = "promoted"; run["phase_text"] = None
    SB_LOGS[rid].append(f"[{hms(time.time())}] promoted: {build['version']} is on main")
    if (run.get("origin") or {}).get("session_id"): record(run["origin"]["session_id"], "assistant", f"Promoted {run['bead_id']} to main: {build['version']}.")
    await sb_tell(run)

def sb_list(limit=50, include_closed=True):
    runs = sorted(SB_RUNS.values(), key=lambda r: -r["created_at"])
    if not include_closed: runs = [r for r in runs if r["state"] not in ("promoted", "failed", "abandoned", "rolled_back")]
    return {"runs": runs[:int(limit or 50)], "channels": SB_CHANNELS}

async def sb_rpc(method, params):
    """(result, error) for a selfbuild.* call."""
    if not SB_ON: return None, {"code": -32601, "message": "Method not found"}
    if method == "selfbuild.list": return sb_list(params.get("limit", 50), params.get("include_closed", True)), None
    if method == "selfbuild.start":
        if not (params.get("text") or "").strip(): return None, {"code": -32602, "message": "text is required"}
        return {"run": sb_new(params["text"], params.get("session_id"), params.get("target"))}, None
    if method == "selfbuild.rollback":
        target, channel = params.get("target"), params.get("channel")
        ch = (SB_CHANNELS.get(target) or {}).get(channel)
        if ch is None or ch["previous"] is None: return None, {"code": -32602, "message": "nothing to roll back to"}
        gone = ch["current"]; ch["current"], ch["previous"] = ch["previous"], None
        run = next((r for r in SB_RUNS.values() if r.get("build") and gone and r["build"]["id"] == gone["id"]), None)
        if run is not None:
            run["state"] = "rolled_back"; run["phase_text"] = None
            SB_LOGS[run["id"]].append(f"[{hms(time.time())}] rolled back: {channel} returns to {ch['current']['version']}")
            await sb_tell(run)
        return {"channels": SB_CHANNELS, "run": run}, None
    run = SB_RUNS.get(params.get("id"))
    if run is None: return None, {"code": -32004, "message": "unknown self-build run"}
    rid = run["id"]; state = run["state"]
    if method == "selfbuild.get": return {"run": run}, None
    if method == "selfbuild.log":
        return {"text": "\n".join(SB_LOGS.get(rid, [])[-int(params.get("tail") or 200):])}, None
    action = method.split(".", 1)[1]
    if action not in SB_ACTIONS.get(state, []): return None, {"code": -32602, "message": f"cannot {action} a run that is {state}"}
    if action == "answer":
        fut = SB_ANSWERS.get(rid)
        if fut and not fut.done(): fut.set_result(params.get("option_id") or params.get("text") or "")
        run["question"] = None; run["state"] = "filing"; run["phase_text"] = "Thanks. Carrying on"; await sb_tell(run)
    elif action == "abandon":
        t = SB_TASKS.pop(rid, None)
        if t: t.cancel()
        SB_ANSWERS.pop(rid, None); run["question"] = None; run["state"] = "abandoned"; run["phase_text"] = None
        SB_LOGS[rid].append(f"[{hms(time.time())}] abandoned by the owner"); await sb_tell(run)
    elif action == "retry":
        run["attempt"] += 1; run["error"] = None; run["build"] = None; run["state"] = "working"; run["phase_text"] = "Starting again"
        SB_LOGS[rid].append(f"[{hms(time.time())}] retry: attempt {run['attempt']}")
        await sb_tell(run); SB_TASKS[rid] = asyncio.create_task(sb_walk(run, fresh=False))
    elif action == "promote":
        run["state"] = "promoting"; run["phase_text"] = "Starting"; await sb_tell(run)
        SB_TASKS[rid] = asyncio.create_task(sb_promote(run))
    return {"run": run}, None

def sb_route(method, p, q):
    """REST: the list for polling, the APK, and the mock's own speed switch. None when not ours."""
    if not p.startswith("/api/selfbuild/"): return None
    if not SB_ON: return Raw(b'{"detail": "not found"}', "application/json", 404)
    if p == "/api/selfbuild/runs": return sb_list(q.get("limit", 50))
    if p == "/api/selfbuild/mock":
        if "speed" in q: SB_SPEED[0] = max(0.1, float(q["speed"]))
        return {"speed": SB_SPEED[0], "apk": SB_APK}
    m = _re.match(r"/api/selfbuild/builds/([^/]+)/apk$", p)
    if m and m.group(1).startswith("app-") and SB_APK and os.path.exists(SB_APK):
        return Raw(open(SB_APK, "rb").read(), "application/vnd.android.package-archive")
    return Raw(b'{"detail": "this build has no APK"}', "application/json", 404)
