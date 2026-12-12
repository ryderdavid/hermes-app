"""Self-build ("Improvements", docs/self-build-protocol.md) for mock_dashboard.py: scripted runs, channels, an APK."""
import asyncio, hashlib, itertools, sys, time

def init(host):
    """Borrows the dashboard mock's transcript store and helpers."""
    globals().update({k: host[k] for k in ("record", "stored", "TRANSCRIPTS", "BRANCH_TITLES", "hms", "Raw")})
    if os.environ.get("MOCK_SELFBUILD_SEED", "").isdigit() and not SB_RUNS: sb_seed(int(os.environ["MOCK_SELFBUILD_SEED"]))

def handles(method, params):
    if (method or "").startswith("selfbuild."): return True
    # With the feature switch off (protocol §8) a tagged message is an ordinary message.
    return method == "prompt.submit" and SB_ON and SB_ENABLED[0] and sb_tag(params.get("text")) is not None

async def rpc(method, params):
    """(result, error) for a tagged prompt.submit or a selfbuild.* call."""
    if method == "prompt.submit":
        # A tagged message files a run: stored, acknowledged later by the run, and no turn starts.
        if sb_main_down(params.get("text")): return None, SB_DOWN   # nothing is stored: the text stays with the sender
        record(params["session_id"], "user", params.get("text", ""))
        # "lost": the message is stored but no run is filed, as if the gateway dropped it.
        if not _re.search(r"\blost\b", params.get("text", "").lower()): sb_new(params.get("text", ""), params["session_id"])
        return {"ok": True}, None
    return await sb_rpc(method, params)

# A message that starts with @Hermes files a run instead of starting a turn. The run walks
# filing -> working -> checking -> building -> ready in about 12 s. Words in the request steer it:
# "fail" fails the checks, "ask" stops at a question until it is answered, "interrupt" ends as a run
# cut off by a restart, "nopromote" fails the first promote, "lost" files nothing. Environment:
#   MOCK_SELFBUILD_ENABLED=0    the feature switch is off: lists answer, start and retry are refused (5081),
#                               a tagged message is an ordinary one; also GET /api/selfbuild/mock?enabled=0|1
#   MOCK_SELFBUILD=0            answer as a gateway without self-build (method not found, REST 404)
#   MOCK_SELFBUILD_APK=<path>   the APK every app dev build serves (else its download is a 404)
#   MOCK_SELFBUILD_SCREENSHOT=<png>  the test device's screenshot served for a build that was opened on it
#                               (else a small generated picture). A request with the word "locked" is "not tried".
#   MOCK_SELFBUILD_VERSION=<v>  that APK's versionName (default 3.0.0-compose.16-dev.2)
#   MOCK_SELFBUILD_SEED=<n>     start with runs at every stage, for a phone whose release app is 3.0.0-compose.<n>:
#                               one fix released before that, one after it, a live gateway fix, three ready on dev
#                               (one not tried on the device, one that does not merge with the others)
#   MOCK_SELFBUILD_EPIC=1       with the seed: work that goes through the gate (protocol §16). An epic run being worked
#                               with a bead in every state, an epic run that is ready, a submitted branch that is
#                               ready, a fix that is stuck and asks "Keep trying / Stop", and a submitted branch held
#                               because it removes tests ("Allow / Send back"). The answers are taken.
#   MOCK_SELFBUILD_PROMOTE_ALL=0  answer as a gateway that cannot release fixes together: the list
#                               has no `actions`, and selfbuild.promote_all is "method not found"
#   MOCK_SELFBUILD_ROLE=dev     answer as a dev gateway (protocol §10): the list says so; promote, release together, roll back
#                               and the release actions are refused and named in a run's `main_actions`; a request with the
#                               word "down" is refused (5081) as if the main gateway did not answer, and nothing is filed
#   MOCK_SELFBUILD_DEV_GATEWAY=<url>  what selfbuild.dev_gateway answers (§15), e.g. http://10.0.2.2:18779 for a second mock
#                               started with MOCK_SELFBUILD_ROLE=dev; "<url> down" says it does not answer; "old" answers
#                               "method not found"; unset is the refusal of a gateway whose dev gateway is not on the tailnet
#                               Its sign-in is user "dev" with MOCK_DEV_PASSWORD below: made-up values, good for nothing else.
#   Words: "onto" builds the fix on the newest fix that is ready on dev (§12); so does a request about the app after a dev
#   app said which fix it was built for (selfbuild.client). Such a fix waits (§13); stop the one under it and it asks (§13).
#   MOCK_PUSH=0                 answer as a gateway without /api/push (404)
#   MOCK_PUSH_FCM=1             /api/push says Firebase is available; else registering is a 409
#   MOCK_PUSH_PROJECT=<id>      the Firebase project the mock gateway claims (default mock-project)
#   MOCK_PUSH_TOKEN_FILE=<path> write the last registered token to this file (it is never logged)
#   MOCK_SELFBUILD_SPEED=<n>    run n times faster; also GET /api/selfbuild/mock?speed=<n>, or --fast (4x)
import os, re as _re
SB_ON = os.environ.get("MOCK_SELFBUILD", "1") != "0"
SB_ENABLED = [os.environ.get("MOCK_SELFBUILD_ENABLED", "1") != "0"]
SB_OFF = {"code": 5081, "message": "Self-build is turned off (selfbuild.enabled in config.yaml)."}
SB_PROMOTES = {}       # run id -> promotes tried
SB_ALL = os.environ.get("MOCK_SELFBUILD_PROMOTE_ALL", "1") != "0"
SB_CLASH = set()       # run ids that do not merge with other fixes: a combined release leaves them out
CLASH = "Does not merge with the other fixes in this release"
def refused(message): return None, {"code": 5081, "message": message}
SB_ROLE = os.environ.get("MOCK_SELFBUILD_ROLE", "main")
SB_DEV_GATEWAY = os.environ.get("MOCK_SELFBUILD_DEV_GATEWAY", "")
MOCK_DEV_KEY, MOCK_DEV_PASSWORD = "mock-dev-key", "mock-dev-password"
SB_DOWN = {"code": 5081, "message": "The main gateway is not answering, so this was not filed. Try again in a moment."}
SB_MAIN_ONLY = ("promote", "rollback")
SB_CLIENT = {}         # what the app last said about its build (selfbuild.client); the mock keeps one for all sockets
SB_ASKS = {}           # run id -> the run it was built on that went away (the rebuild question, §13)
SB_SEEDED_ASKS = {}    # run id -> "loop" (a stuck fix) or "tests" (removed tests): a seeded question and how it is answered
def sb_main_down(text): return SB_ROLE == "dev" and _re.search(r"\bdown\b", (text or "").lower()) is not None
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

SB_SHOT = os.environ.get("MOCK_SELFBUILD_SCREENSHOT")

def sb_device(state="passed", seen="connected", reason="", fix=""):
    """build.device_check (protocol §2): what the test device said about the build."""
    return {"state": state, "seen": seen if state == "passed" else "", "device": "KFONWI", "android": "9", "serial_hint": "…6300WL",
            "screenshot": "device.png" if state == "passed" else "", "reason": reason, "fix": fix, "at": time.time(), "seconds": 28}

SB_LOCKED = ("not_tried", "", "the device is locked", "Unlock it; self-build types nothing on a device.")

def sb_shot():
    if SB_SHOT and os.path.exists(SB_SHOT): return open(SB_SHOT, "rb").read()
    import struct, zlib   # a 90x160 two-tone picture, so the dialog has something with a shape to show
    rows = b"".join(b"\x00" + (bytes((0x2e, 0x7d, 0x6b)) if y < 24 else bytes((0xf4, 0xf1, 0xea))) * 90 for y in range(160))
    def chunk(kind, data): return struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data))
    return b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", 90, 160, 8, 2, 0, 0, 0)) + chunk(b"IDAT", zlib.compress(rows)) + chunk(b"IEND", b"")

def sb_release_number(version):
    m = _re.search(r"-compose\.(\d+)$", version or "")
    return int(m.group(1)) if m else None

def sb_build(target, channel, version, n, notes, bead="hc-m00", attempt=1, age=0, device=None):
    b = {"id": f"{target}-{'dev' if channel == 'dev' else 'main'}-{n:04d}", "target": target, "channel": channel, "version": version,
         "tag": f"dev/{bead}-{attempt}" if channel == "dev" else f"v{version}", "commit": hashlib.sha1(f"{target}{n}".encode()).hexdigest(),
         "notes": notes, "created_at": time.time() - age, "apk": None, "gateway": None}
    if device is not None: b["device_check"] = sb_device(*device)   # absent on the older builds, as from an older gateway
    if target == "app":
        sha, size = sb_apk_facts()
        b["apk"] = {"sha256": sha, "size": size, "package": DEV_PKG if channel == "dev" else MAIN_PKG,
                    "version_code": 30000000 if channel == "dev" else sb_release_number(version)}
    else:
        b["gateway"] = {"url": "http://10.0.2.2:9121" if channel == "dev" else "http://10.0.2.2:18778", "api_port": 8652 if channel == "dev" else 8642, "healthy": True}
    return b

SB_CHANNELS = {
    "app": {"dev": {"current": sb_build("app", "dev", "3.0.0-compose.16-dev.6", 6, "- The chat list keeps its place after a refresh.", "hc-k2p", age=86400, device=("passed", "connected")), "previous": None},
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
              "ready": ["abandon"], "promoting": [], "promoted": [], "failed": ["retry"], "abandoned": ["retry"], "rolled_back": ["retry"]}

def sb_actions(run):
    """What the server accepts now, as the gateway decides it (service.actions_for)."""
    state, build = run["state"], run.get("build"); actions = list(SB_ACTIONS.get(state, []))
    promote_failed = state == "failed" and (run.get("error") or {}).get("phase") == "promoting"
    # A fix built on others has no promote of its own while one of them is not on main (§13).
    if build and build["channel"] == "dev" and (state == "ready" or promote_failed) and not sb_waits(run): actions.append("promote")
    if state in ("ready", "promoted") and build:
        slot = SB_CHANNELS[build["target"]][build["channel"]]
        if slot["current"] and slot["current"]["id"] == build["id"] and (slot["previous"] is not None or (build["target"], build["channel"]) == ("app", "stable")):
            actions.append("rollback")
    return actions

SB_DEV = {}            # run id -> the dev build a promote replaced (the gateway's `_dev_build`)
SB_WITH = {}           # run id -> how many fixes its release carried

def sb_progress(run):
    """`progress` (protocol §2): the latest device check that was tried, and whether the fix is on main."""
    if run["state"] in ("abandoned", "rolled_back"): return None
    build = run.get("build"); device = None
    if build:
        released = build["channel"] == "stable"
        sources = ([("release", build)] if released else []) + [("dev", SB_DEV.get(run["id"]) if released else build)]
        checks = [(s, b["device_check"]) for s, b in sources if b and b.get("device_check")]
        tried = next(((s, c) for s, c in checks if c["state"] in ("passed", "failed")), None) or (checks[-1] if checks else None)
        source, check = tried or ("dev", {"state": "not_tried", "reason": "no result was recorded for this build"})
        device = {**{k: check.get(k) or "" for k in ("state", "seen", "device", "android", "reason")}, "from": source}
    if run["state"] == "promoted" and build and build["channel"] == "stable":
        main = {"state": "done", "version": build["version"], "version_code": (build.get("apk") or {}).get("version_code"),
                "tag": build["tag"], "at": build["created_at"], "with": SB_WITH.get(run["id"], 1)}
    elif run["state"] == "promoting": main = {"state": "doing"}
    elif run["state"] == "failed" and (run.get("error") or {}).get("phase") == "promoting": main = {"state": "failed"}
    else: main = {"state": "todo"}
    return {"device": device, "main": main}

def sb_ref(run): return {"run_id": run["id"], "bead_id": run.get("bead_id"), "title": run.get("title") or ""}

def sb_waits(run):
    """The fixes `run` was built on that are not on main now (§13)."""
    return [ref for ref in run.get("built_on") or [] if (SB_RUNS.get(ref["run_id"]) or {}).get("state") != "promoted"]

def sb_base(run):
    """What a new fix is built on (§12): the fix the sending dev app was built for, or with "onto"
    the newest fix that is ready on dev; and what that one still waits for."""
    client = (run.get("source") or {}).get("app") or {}
    ready = [r for r in SB_RUNS.values() if r["state"] == "ready" and r["target"] == run["target"] and r is not run]
    base = next((r for r in ready if run["target"] == "app" and client.get("channel") == "dev" and r.get("bead_id") == client.get("dev_bead")), None)
    if base is None and _re.search(r"\bonto\b", run["request"].lower()) and ready: base = max(ready, key=lambda r: r["created_at"])
    return (sb_waits(base) + [sb_ref(base)]) if base else []

def sb_seen(run):
    """The run as a client sees it now."""
    run["actions"] = sb_actions(run); run["progress"] = sb_progress(run)
    if "built_on" in run: run["waits_for"] = sb_waits(run)   # on every run that has built_on; [] when it waits for nothing
    if SB_ROLE == "dev":
        # A dev gateway does none of these; the run names them so the app can say where they are done (§10).
        run["main_actions"] = [a for a in run["actions"] if a in SB_MAIN_ONLY]
        run["actions"] = [a for a in run["actions"] if a not in SB_MAIN_ONLY]
    return run

async def sb_ask_rebuild(dropped, why="stopped"):
    """Every waiting fix built on `dropped` asks: rebuild without it, or stop too (§13)."""
    for run in list(SB_RUNS.values()):
        if run["state"] != "ready" or not any(ref["run_id"] == dropped["id"] for ref in sb_waits(run)): continue
        name = (dropped.get("title") or "that fix") + (f" ({dropped['bead_id']})" if dropped.get("bead_id") else "")
        run["question"] = {"text": f"This was built on {name}, which was {why}. Rebuild it without that, or stop it too?",
                           "options": [{"id": "rebuild", "label": "Rebuild without it"}, {"id": "abandon", "label": "Stop it too"}]}
        run["state"] = "needs_input"; run["phase_text"] = "Waiting for your answer"; SB_ASKS[run["id"]] = dropped["id"]
        SB_LOGS[run["id"]].append(f"[{hms(time.time())}] built on {dropped.get('bead_id')}, which was {why}: asking the owner")
        await sb_tell(run); await sb_ask_rebuild(run, "changed")

async def sb_tell(run):
    run["updated_at"] = time.time(); sb_seen(run)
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
            on = sb_base(run)
            if on:
                run["built_on"] = on
                SB_LOGS[rid].append(f"[{hms(time.time())}] built on: " + ", ".join(ref["bead_id"] or ref["run_id"] for ref in on))
        app = run["target"] == "app"
        await sb_step(run, "working", "Reading the code around it", 1.5)
        if _re.search(r"\binterrupt", low) and run["attempt"] == 1:
            run["error"] = {"phase": "interrupted", "summary": "The gateway restarted while this was running.", "log_tail": None}
            run["state"] = "failed"; run["phase_text"] = None; await sb_tell(run); return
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
        build = sb_build(run["target"], "dev", version, n, "- " + run["title"] + ".\n- Covered by a new test.", run["bead_id"], run["attempt"],
                         device=SB_LOCKED if "locked" in low else ("passed", "connected"))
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
           "phase_text": "Writing up the issue", "attempt": 1, "build": None, "error": None, "question": None, "actions": ["abandon"],
           # Where the request came from (§11): this gateway, and the app build that sent it when it said.
           "source": {"gateway": SB_ROLE, "app": dict(SB_CLIENT) if SB_CLIENT and sid else None}}
    SB_RUNS[rid] = run; SB_LOGS[rid] = [f"[{hms(time.time())}] request: {text}"]
    SB_TASKS[rid] = asyncio.create_task(sb_walk(run))
    return run

async def sb_promote(run):
    target = run["target"]; rid = run["id"]
    await sb_step(run, "promoting", "Building the signed release" if target == "app" else "Deploying to the live gateway", 2.5)
    await sb_step(run, "promoting", "Publishing the release" if target == "app" else "Restarting the gateway", 2)
    SB_PROMOTES[rid] = SB_PROMOTES.get(rid, 0) + 1
    if _re.search(r"\bnopromote\b", run["request"].lower()) and SB_PROMOTES[rid] == 1:
        # A failed promote (§8): the dev build stays, and it can be promoted again.
        run["error"] = {"phase": "promoting", "summary": "The release build could not be signed." if target == "app" else "The live gateway did not come back healthy.",
                        "log_tail": "hermes apk sign: the signing request was declined"}
        run["state"] = "failed"; run["phase_text"] = None; await sb_tell(run); return
    n = next(SB_BUILD_IDS)
    # The next release after what main runs: release numbers only go up.
    version = "3.0.0-compose.%d" % ((sb_release_number(SB_CHANNELS["app"]["stable"]["current"]["version"]) or 16) + 1) if target == "app" else "0.14.3"
    SB_DEV[rid] = run["build"]
    build = sb_build(target, "stable", version, n, run["build"]["notes"], run["bead_id"], run["attempt"],
                     device=("passed", "first_run") if target == "app" else None)
    ch = SB_CHANNELS[target]["stable"]; ch["previous"], ch["current"] = ch["current"], build
    run["build"] = build; run["error"] = None; run["state"] = "promoted"; run["phase_text"] = None
    SB_LOGS[rid].append(f"[{hms(time.time())}] promoted: {build['version']} is on main")
    if (run.get("origin") or {}).get("session_id"): record(run["origin"]["session_id"], "assistant", f"Promoted {run['bead_id']} to main: {build['version']}.")
    await sb_tell(run)

async def sb_promote_all(ids):
    """selfbuild.promote_all (§4): the ready runs `ids` (all of them when absent) as one release."""
    ready = {r["id"]: r for r in SB_RUNS.values() if r["state"] == "ready" and ("promote" in sb_actions(r) or sb_waits(r))}
    for rid in ids or []:
        if rid not in SB_RUNS: return None, {"code": -32004, "message": "unknown self-build run"}
    not_ready = [rid for rid in ids or [] if rid not in ready]
    if not_ready: return refused("Only runs with a ready dev build can be released together. Not ready: " + ", ".join(not_ready) + ".")
    runs = sorted((r for r in ready.values() if not ids or r["id"] in ids), key=lambda r: r["created_at"])
    # A fix goes with everything it waits for (§13): named ids must hold them; without ids it is left where it is.
    while True:
        chosen = {r["id"] for r in runs}
        alone = [(r, ref) for r in runs for ref in sb_waits(r) if ref["run_id"] not in chosen]
        if not alone: break
        if ids:
            run, ref = alone[0]
            return None, {"code": 5080, "message": f"{run['title']} was built on {ref['title']} ({ref['bead_id']}), which is not in this release. Release them together."}
        runs = [r for r in runs if all(r is not a for a, _ in alone)]
    if not runs: return refused("No fix is ready to promote.")
    if len(runs) == 1:
        run = runs[0]; run["state"] = "promoting"; run["phase_text"] = "Promoting to main"; run["error"] = None; await sb_tell(run)
        SB_TASKS[run["id"]] = asyncio.create_task(sb_promote(run))
        return {"runs": [run], "left_out": []}, None
    leader = runs[0]
    for run in runs:
        run["state"] = "promoting"; run["error"] = None
        run["phase_text"] = "Promoting to main" if run is leader else f"Releasing with {leader['title']}"
        await sb_tell(run)
    SB_TASKS[leader["id"]] = asyncio.create_task(sb_release_set(runs))
    return {"runs": runs, "left_out": []}, None

async def sb_release_set(runs):
    """One release of several runs: each fix merged on its own, one build, one tag. A fix that does
    not merge is left out and is ready again, with the reason."""
    await asyncio.sleep(1.5 / SB_SPEED[0])
    left = [r for r in runs if r["id"] in SB_CLASH and len(runs) > 1]
    for run in left:
        run["state"] = "ready"; run["phase_text"] = CLASH
        run["error"] = {"phase": "promoting", "summary": CLASH, "log_tail": "CONFLICT (content): Merge conflict in app/src/main/res/values/strings.xml",
                        "held": True, "next": "Promote it on its own to see why."}
        SB_LOGS[run["id"]].append(f"[{hms(time.time())}] left out: {CLASH}"); await sb_tell(run)
    # What was built on a fix that is left out is left out too (§13).
    for run in runs:
        under = next((ref for ref in run.get("built_on") or [] if any(ref["run_id"] == gone["id"] for gone in left)), None)
        if run in left or under is None: continue
        why = f"Built on {under['title']} ({under['bead_id']}), which is not in this release"
        run["state"] = "ready"; run["phase_text"] = why; run["error"] = {"phase": "promoting", "summary": why, "log_tail": None, "held": True, "next": "Release it once that fix is in."}
        SB_LOGS[run["id"]].append(f"[{hms(time.time())}] left out: {why}"); left.append(run); await sb_tell(run)
    merged = [r for r in runs if r not in left]
    for target, phases in (("gateway", ("Deploying to the live gateway", "Restarting the gateway")), ("app", ("Building the signed release", "Publishing the release"))):
        group = [r for r in merged if r["target"] == target]
        if not group: continue
        for phase in phases:
            for run in group:
                run["phase_text"] = phase; await sb_tell(run)
            await asyncio.sleep(2.5 / SB_SPEED[0])
        n = next(SB_BUILD_IDS)
        version = "3.0.0-compose.%d" % ((sb_release_number(SB_CHANNELS["app"]["stable"]["current"]["version"]) or 16) + 1) if target == "app" else "0.14.3"
        notes = "\n".join(r["build"]["notes"] for r in group)
        build = sb_build(target, "stable", version, n, notes, group[0]["bead_id"], device=("passed", "first_run") if target == "app" else None)
        ch = SB_CHANNELS[target]["stable"]; ch["previous"], ch["current"] = ch["current"], build
        for run in group:
            SB_DEV[run["id"]] = run["build"]; SB_WITH[run["id"]] = len(group)
            run["build"] = build; run["error"] = None; run["state"] = "promoted"; run["phase_text"] = None
            SB_LOGS[run["id"]].append(f"[{hms(time.time())}] promoted: {build['version']} is on main, with {len(group)} fixes")
            await sb_tell(run)

def sb_seed(has):
    """MOCK_SELFBUILD_SEED=<n>: runs at every stage for a phone whose release app is 3.0.0-compose.<n>.
    One fix released before that (done on that phone), one after it (on main, not on the phone), a
    gateway fix that is live, and three that are ready on dev: one of them not tried on the device,
    and one that does not merge with the others, so a combined release leaves it out."""
    def version(n): return "3.0.0-compose.%d" % n
    stable = SB_CHANNELS["app"]["stable"]
    def add(i, state, target, title, build, dev=None, age=0):
        rid = "sb_s%02d" % i
        SB_RUNS[rid] = {"id": rid, "created_at": time.time() - age, "updated_at": time.time() - age, "state": state, "target": target, "kind": "bug",
                        "title": title, "request": "@Hermes " + title[0].lower() + title[1:], "bead_id": "hc-s%02d" % i, "origin": None,
                        "phase_text": None, "attempt": 1, "build": build, "error": None, "question": None, "actions": []}
        SB_LOGS[rid] = [f"[{hms(time.time() - age)}] seeded: {state}"]
        if dev: SB_DEV[rid] = dev
    def dev(i, target, title, device=("passed", "connected")):
        return sb_build(target, "dev", "%s-dev.%d" % (version(has + 1), i) if target == "app" else "0.14.3-dev.%d" % i, 100 + i, "- " + title + ".", "hc-s%02d" % i, device=device)
    def released(i, n, title, age):
        return sb_build("app", "stable", version(n), 200 + i, "- " + title + ".", "hc-s%02d" % i, age=age, device=("passed", "first_run"))
    older, newer = released(1, has - 1, "Archived projects folded by default", 5 * 86400), released(2, has + 1, "Model picker no longer flickers", 3600)
    add(1, "promoted", "app", "Archived projects folded by default", older, dev(1, "app", "Archived projects folded by default"), age=5 * 86400)
    add(2, "promoted", "app", "Model picker no longer flickers", newer, dev(2, "app", "Model picker no longer flickers"), age=3600)
    live = sb_build("gateway", "stable", "0.14.2", 203, "- Sessions resume after a restart.", "hc-s03", age=2 * 86400)
    add(3, "promoted", "gateway", "Sessions resume after a restart", live, dev(3, "gateway", "Sessions resume after a restart"), age=2 * 86400)
    add(4, "ready", "app", "Promote button on the project page", dev(4, "app", "Promote button on the project page"), age=900)
    add(5, "ready", "app", "Shorter titles in the chat list",
        dev(5, "app", "Shorter titles in the chat list", ("not_tried", "", "the test device is away", "Plug it in, or leave it: the build is still offered.")), age=600)
    add(6, "ready", "app", "Unread dot clears when a chat is opened", dev(6, "app", "Unread dot clears when a chat is opened"), age=300)
    SB_CLASH.add("sb_s06")
    # A request sent from the dev app that carried fix 4, on the dev gateway: built on fix 4, so it waits for it (§11 to §13).
    add(7, "ready", "app", "Promote button on the chat page too", dev(7, "app", "Promote button on the chat page too"), age=120)
    SB_RUNS["sb_s07"]["built_on"] = [sb_ref(SB_RUNS["sb_s04"])]
    SB_RUNS["sb_s07"]["source"] = {"gateway": "dev", "app": {"channel": "dev", "version": "%s-dev.4" % version(has + 1), "dev_build": 4, "dev_bead": "hc-s04", "dev_commit": "%040x" % 4}}
    SB_RUNS["sb_s04"]["source"] = {"gateway": "main", "app": {"channel": "main", "version": version(has), "dev_build": None, "dev_bead": None, "dev_commit": None}}
    if os.environ.get("MOCK_SELFBUILD_EPIC", "") == "1":
        # An epic worked as one run (OpenSpec selfbuild-all-work, mock): one still being worked, one ready.
        def beads(prefix, rows): return [{"id": "%s.%d" % (prefix, n + 1), "title": title, "state": state} for n, (title, state) in enumerate(rows)]
        add(8, "working", "app", "Drafts, pins and projects on the chat list", None, age=3 * 3600)
        working = beads("hermes-agent-q2f", [("Drafts are kept per chat", "done"), ("A draft shows in the chat list", "done"), ("Pin a chat to the top", "done"),
                                              ("Pinned chats keep their order", "working"), ("Projects fold in the list", "waiting"),
                                              ("Move a chat between projects", "asked"), ("Search covers drafts", "waiting"),
                                              ("Drafts sync between devices", "left_out")])
        SB_RUNS["sb_s08"].update({"bead_id": "hermes-agent-q2f", "kind": "epic", "entry": "epic", "beads": working,
                                  "origin": {"session_id": "s1", "session_title": "Refactor the build script", "platform": "app", "project_name": None},
                                  "epic": {"id": "hermes-agent-q2f", "title": "Drafts, pins and projects on the chat list", "done": 3, "total": 8},
                                  "phase_text": "Working on hermes-agent-q2f.4: Pinned chats keep their order",
                                  "request": "/epic start hermes-agent-q2f"})
        add(9, "ready", "app", "Voice input everywhere a message is typed", dev(9, "app", "Voice input in the composer, the search field and the improvement form"), age=1800)
        ready = beads("hermes-agent-v7c", [("Voice input in the composer", "done"), ("Voice input in search", "done"), ("Voice input in New improvement", "done"),
                                            ("Hold to talk", "done"), ("Voice input on the lock screen", "left_out")])
        SB_RUNS["sb_s09"].update({"bead_id": "hermes-agent-v7c", "kind": "epic", "entry": "epic", "beads": ready,
                                  "epic": {"id": "hermes-agent-v7c", "title": "Voice input everywhere a message is typed", "done": 4, "total": 5},
                                  "request": "/epic start hermes-agent-v7c"})
        # A chat's finished branch, handed to the gate: ready on dev like any fix.
        add(10, "ready", "app", "The composer keeps a draft", dev(10, "app", "The composer keeps a draft"), age=240)
        SB_RUNS["sb_s10"].update({"entry": "submit", "kind": "feature", "request": "hermes selfbuild submit hermes/chat-1"})
        # A fix whose last round changed nothing and failed the same way: it asks.
        add(11, "needs_input", "app", "Send button stays aligned when folded", None, age=5400)
        SB_RUNS["sb_s11"].update({"phase_text": "Waiting for your answer", "question": {
            "text": "Round 4 changed nothing and ended the same way as the round before: A check failed (exit 1): "
                    "./gradlew :app:testDebugUnitTest. Keep trying, or stop?",
            "options": [{"id": "keep", "label": "Keep trying"}, {"id": "stop", "label": "Stop"}]}})
        SB_SEEDED_ASKS["sb_s11"] = "loop"
        # A submitted branch that removes existing tests: held before any check or build.
        add(12, "needs_input", "gateway", "Faster session search", None, age=700)
        SB_RUNS["sb_s12"].update({"entry": "submit", "kind": "feature", "request": "hermes selfbuild submit hermes/chat-2",
                                  "phase_text": "Waiting for your answer", "question": {
            "text": "This change removes or switches off 3 existing tests:\n"
                    "- tests/gateway/test_search.py::test_search_is_case_insensitive is gone\n"
                    "- tests/gateway/test_search.py::test_search_skips_archived_sessions has a skip or expected-failure marker added\n"
                    "- tests/gateway/test_search_ranking.py: the file is deleted (1 test)\n"
                    "Nothing was built yet. Allow it, or send it back?",
            "options": [{"id": "allow", "label": "Allow"}, {"id": "send_back", "label": "Send back"}]}})
        SB_SEEDED_ASKS["sb_s12"] = "tests"
    stable["current"], stable["previous"] = newer, sb_build("app", "stable", version(has), 199, "- Home shows running chats.", age=86400)
    SB_CHANNELS["gateway"]["stable"]["current"] = live
    SB_CHANNELS["app"]["dev"]["current"] = SB_RUNS["sb_s07"]["build"]

def sb_list(limit=50, include_closed=True):
    runs = sorted(SB_RUNS.values(), key=lambda r: -r["created_at"])
    if not include_closed: runs = [r for r in runs if r["state"] not in ("promoted", "failed", "abandoned", "rolled_back")]
    for r in runs: sb_seen(r)
    body = {"runs": runs[:int(limit or 50)], "channels": SB_CHANNELS, "enabled": SB_ENABLED[0]}
    # What the owner can do with the list as a whole (§4). An older gateway sends no such list.
    if SB_ALL: body["actions"] = ["promote_all"] if SB_ENABLED[0] and SB_ROLE != "dev" else []
    if SB_ROLE == "dev": body["gateway"] = {"role": "dev"}
    # The dev gateway can be opened from here (§4, §15): said only when selfbuild.dev_gateway has an address to give.
    elif SB_DEV_GATEWAY.split()[:1] not in ([], ["old"]): body["actions"] = body.get("actions", []) + ["dev_gateway"]
    return body

def sb_dev_gateway():
    """selfbuild.dev_gateway (§15): where the dev gateway is and its own sign-in. Made-up values."""
    if SB_ROLE == "dev": return refused("The dev gateway's address and sign-in are given out by the main gateway only.")
    words = SB_DEV_GATEWAY.split()
    if words[:1] == ["old"]: return None, {"code": -32601, "message": "Method not found"}
    if not words: return refused("The dev gateway is not on the tailnet. Run: hermes selfbuild dev-gateway install --tailnet")
    from urllib.parse import urlparse
    u = urlparse(words[0]); https = u.scheme == "https"; port = u.port or (443 if https else 80); down = "down" in words[1:]
    # The mock serves the API and the dashboard on one port.
    return {"url": words[0], "host": u.hostname, "https": https, "api_port": port, "dashboard_port": port, "api_key": MOCK_DEV_KEY,
            "dashboard_username": "dev", "dashboard_password": MOCK_DEV_PASSWORD, "healthy": not down,
            "problem": f"{words[0]}: not answering yet (still starting, or stopped)" if down else None}, None

async def sb_finish_stable_rollback(target, run):
    """A stable rollback ends later (§8): the app rolls forward to a new release, the gateway swaps back."""
    await asyncio.sleep(6 / SB_SPEED[0])
    ch = SB_CHANNELS[target]["stable"]; gone = ch["current"]
    if target == "app":
        n = next(SB_BUILD_IDS)
        ch["current"] = sb_build("app", "stable", "3.0.0-compose.%d" % (int(gone["version"].rsplit(".", 1)[1]) + 1), n, "- Takes back: " + run["title"] + ".", run["bead_id"])
        ch["previous"] = gone
    else:
        ch["current"], ch["previous"] = ch["previous"], gone
    run["state"] = "rolled_back"; run["phase_text"] = None
    SB_LOGS[run["id"]].append(f"[{hms(time.time())}] rolled back: main is now {ch['current']['version']}")
    await sb_tell(run)

# Release status (protocol §9): the Release section of the project whose folder is REL_REPO.
# A command runs for about 6 s, then what waited is live. Words in MOCK_RELEASE steer it:
# "held" makes a deploy without "when idle" stop as held; "cutoff" lists a chat cut off by a restart;
# "down" reports the dashboard as not answering; "paused" pauses self-build.
REL_REPO = "/Users/mock/Code/hermes-agent"
REL_MODE = os.environ.get("MOCK_RELEASE", "held cutoff")
REL_ACTIONS = []       # newest first
REL_IDS = itertools.count(1)
def _commit(i, subject, age): return {"commit": f"{i:040x}", "short": f"{i:010x}", "at": int(time.time() - age), "subject": subject}
REL = {
    "gateway_live": {"commit": "02fcaf34ca" + "0" * 30, "short": "02fcaf34ca", "tags": ["live/20261210-2112"], "subject": "Merge feat/release-control", "deployed_at": int(time.time() - 5400)},
    "gateway_waiting": [_commit(0xa1, "feat(release): deploy, release, land and roll back as one command each", 1500),
                        _commit(0xa2, "feat(release): the status call clients read", 2600),
                        _commit(0xa3, "fix(selfbuild): a failed commit gets a repair round", 4000)],
    "app_version": "3.0.0-compose.25",
    "app_waiting": [_commit(0xb1, "feat(compose): Release section on the project page", 900),
                    _commit(0xb2, "feat(compose): a dev build opens connected", 1200)],
    "branches": [
        {"branch": "fix/kanban-worker-cwd-shadow", "commit": "5416711cae" + "0" * 30, "short": "5416711cae", "at": int(time.time() - 20000),
         "subject": "fix(kanban): start workers with python -P so a workspace can't shadow the install", "ahead": 1, "halves": ["gateway"], "pushed": "yes", "worktree": None, "run": None},
        {"branch": "feat/compose-voice-notes", "commit": "77aa11bb22" + "0" * 30, "short": "77aa11bb22", "at": int(time.time() - 90000),
         "subject": "feat(compose): hold to record a voice note", "ahead": 4, "halves": ["app"], "pushed": "no", "worktree": None, "run": None}],
}
def rel_status():
    running = any(a["state"] == "running" for a in REL_ACTIONS)
    status = {
        "generated_at": time.time(), "enabled": SB_ENABLED[0],
        "gateway": {"branch": "local/epic-runner", "live": REL["gateway_live"], "waiting": REL["gateway_waiting"], "waiting_count": len(REL["gateway_waiting"]), "problem": None},
        "app": {"branch": "local/epic-runner", "latest_release": {"version": REL["app_version"], "tag": "v" + REL["app_version"], "short": "ec32d0108e", "at": int(time.time() - 7000)},
                "waiting": REL["app_waiting"], "waiting_count": len(REL["app_waiting"]), "devices": [], "dev_build": None, "runner_knows": True, "problem": None},
        "not_merged": {"count": len(REL["branches"]), "shown": len(REL["branches"]), "branches": REL["branches"]},
        "runs": {"working": [], "needs_input": [], "ready": [], "failed": []},
        "health": {"gateway": "ok", "dashboard": "not answering on port 9119" if "down" in REL_MODE else "ok", "dev_gateway": "not running", "build_ready": "ok"},
        "main_checkout": {"path": REL_REPO, "branch": "local/epic-runner", "expected": "local/epic-runner", "dirty": 0, "ok": True},
        "cut_off": [{"session_id": "s1", "at": time.time() - 1800, "reason": "shutdown"}] if "cutoff" in REL_MODE and not running else [],
        "deploy_waiting": None, "paused": {"since": time.time() - 60, "reason": "Paused by Ryder"} if "paused" in REL_MODE else None,
        "actions": REL_ACTIONS[:5],
    }
    status["headline"] = f"Gateway: {len(REL['gateway_waiting'])} change(s) waiting. App: {len(REL['app_waiting'])} change(s) waiting."
    status["text"] = status["headline"]
    return status

async def rel_run(action, params):
    kind = action["kind"]
    steps = {"deploy_gateway": ["Pushing local/epic-runner", "Running the deploy", "Waiting for the gateway to answer"],
             "release_app": ["Running the checks", "Building and signing 3.0.0-compose.26", "Publishing"],
             "land": ["Running the checks on the merge", "Merging " + str(params.get("branch")), "Pushing"]}.get(kind, ["Working"])
    for text in steps:
        action["text"] = text
        await asyncio.sleep(2 / SB_SPEED[0])
    if kind == "deploy_gateway":
        if REL["gateway_waiting"]:
            REL["gateway_live"] = {**REL["gateway_waiting"][0], "tags": ["live/mock"], "deployed_at": int(time.time())}
        REL["gateway_waiting"] = []; action["text"] = "Deployed. The gateway answers."
    elif kind == "release_app":
        REL["app_version"] = "3.0.0-compose.26"; REL["app_waiting"] = []; action["text"] = "Released 3.0.0-compose.26."
    elif kind == "land":
        REL["branches"] = [b for b in REL["branches"] if b["branch"] != params.get("branch")]; action["text"] = "Merged " + str(params.get("branch")) + "."
    else:
        action["text"] = "Done."
    action["state"] = "done"

def rel_action(params):
    kind = params.get("kind")
    if kind not in ("deploy_gateway", "rollback_gateway", "release_app", "rollback_app", "land", "record", "restart_dashboard", "start_dev_gateway"):
        return refused("Unknown release command.")
    if any(a["state"] == "running" for a in REL_ACTIONS): return refused("Another release command is running. Wait for it to finish.")
    action = {"id": f"act_{next(REL_IDS)}", "kind": kind, "state": "running", "text": "", "started_at": time.time(), "when_idle": bool(params.get("when_idle"))}
    REL_ACTIONS.insert(0, action)
    if kind == "deploy_gateway" and "held" in REL_MODE and not params.get("when_idle") and not params.get("force"):
        action.update(state="held", text="Not deployed: 1 chat is working (“Fold layout”). Nothing was changed.")
    else:
        asyncio.ensure_future(rel_run(action, params))
    return {"action": action}, None

async def sb_rpc(method, params):
    """(result, error) for a selfbuild.* call."""
    if not SB_ON: return None, {"code": -32601, "message": "Method not found"}
    if method == "selfbuild.client":
        SB_CLIENT.clear(); SB_CLIENT.update({k: params.get(k) for k in ("channel", "version", "dev_build", "dev_bead", "dev_commit")})
        return {"client": dict(SB_CLIENT)}, None
    if method == "selfbuild.dev_gateway": return sb_dev_gateway()
    # From dev, nothing is released (§10).
    if SB_ROLE == "dev" and method in ("selfbuild.promote", "selfbuild.promote_all", "selfbuild.rollback", "selfbuild.release_action"):
        return refused("This is done on the main gateway.")
    if SB_ROLE == "dev" and method == "selfbuild.start" and sb_main_down(params.get("text")): return None, SB_DOWN
    if method == "selfbuild.release_status": return rel_status(), None
    if method == "selfbuild.release_action": return rel_action(params)
    if method == "selfbuild.list": return sb_list(params.get("limit", 50), params.get("include_closed", True)), None
    if method == "selfbuild.start":
        # The switch is checked before anything else, as on the gateway: the app probes with a bad target.
        if not SB_ENABLED[0]: return None, SB_OFF
        if params.get("target") not in (None, "app", "gateway"): return refused("target must be app or gateway")
        if not (params.get("text") or "").strip(): return refused("Say what to fix or build.")
        return {"run": sb_new(params["text"], params.get("session_id"), params.get("target"))}, None
    if method == "selfbuild.promote_all":
        if not SB_ALL: return None, {"code": -32601, "message": "Method not found"}
        return await sb_promote_all([str(i) for i in params.get("ids") or []])
    if method == "selfbuild.rollback":
        target, channel = params.get("target"), params.get("channel")
        ch = (SB_CHANNELS.get(target) or {}).get(channel)
        if ch is None: return refused("target must be app or gateway, channel dev or stable")
        gone = ch["current"]
        if gone is None: return refused(f"The {target} {channel} channel has no build to roll back.")
        run = next((r for r in SB_RUNS.values() if r.get("build") and r["build"]["id"] == gone["id"]), None)
        if channel == "stable":
            # Returns at once with the run still promoted; the channels change when the work has ended.
            if run is None: return refused("The current build was not made by self-build, so there is nothing to take back.")
            if target == "gateway" and ch["previous"] is None: return refused("The live gateway has no previous build recorded.")
            run["phase_text"] = "Rolling back: building a release without this change" if target == "app" else "Rolling the live gateway back"
            await sb_tell(run); SB_TASKS[run["id"]] = asyncio.create_task(sb_finish_stable_rollback(target, run))
            return {"channels": SB_CHANNELS, "run": run}, None
        if ch["previous"] is None: return refused(f"The {target} dev channel has no previous build to return to.")
        ch["current"], ch["previous"] = ch["previous"], gone
        back = next((r for r in SB_RUNS.values() if r.get("build") and r["build"]["id"] == ch["current"]["id"]), None)
        if run is not None:
            run["state"] = "rolled_back"; run["phase_text"] = "Rolled back by the owner"
            SB_LOGS[run["id"]].append(f"[{hms(time.time())}] rolled back: {channel} returns to {ch['current']['version']}")
            await sb_tell(run)
        if back is not None:
            if back["state"] == "rolled_back": back["state"] = "ready"; back["phase_text"] = None
            await sb_tell(back)
        return ({"channels": SB_CHANNELS, "run": run} if run is not None else {"channels": SB_CHANNELS}), None
    run = SB_RUNS.get(params.get("id"))
    if run is None: return None, {"code": -32004, "message": "unknown self-build run"}
    rid = run["id"]; state = run["state"]
    if method == "selfbuild.get": return {"run": run}, None
    if method == "selfbuild.log":
        return {"text": "\n".join(SB_LOGS.get(rid, [])[-int(params.get("tail") or 200):])}, None
    action = method.split(".", 1)[1]
    if action not in sb_actions(run):
        return refused("Only a run with a ready dev build can be promoted." if action == "promote" else "Only a failed or abandoned run can be retried." if action == "retry" else f"A run that is {state} cannot take that.")
    if action == "retry" and not SB_ENABLED[0]: return None, SB_OFF
    if action == "answer" and rid in SB_ASKS:
        # The rebuild question (§13): stop it too, or build it again without the fix that went away.
        dropped = SB_ASKS.pop(rid); choice = (params.get("option_id") or params.get("text") or "").strip().lower()
        run["question"] = None
        if choice in ("abandon", "stop"):
            run["state"] = "abandoned"; run["phase_text"] = None
            SB_LOGS[rid].append(f"[{hms(time.time())}] stopped with the fix it was built on"); await sb_tell(run); await sb_ask_rebuild(run)
        else:
            run["built_on"] = [ref for ref in sb_waits(run) if ref["run_id"] != dropped]
            run["build"] = None; run["state"] = "working"; run["phase_text"] = "Rebuilding without that fix"
            SB_LOGS[rid].append(f"[{hms(time.time())}] rebuilding without {dropped}")
            await sb_tell(run); SB_TASKS[rid] = asyncio.create_task(sb_walk(run, fresh=False))
    elif action == "answer" and rid in SB_SEEDED_ASKS:
        # A stuck fix ("Keep trying / Stop") and removed tests ("Allow / Send back"): go on, or fail with what was kept.
        kind = SB_SEEDED_ASKS.pop(rid); choice = (params.get("option_id") or params.get("text") or "").strip().lower().replace(" ", "_")
        question = (run.get("question") or {}).get("text") or ""; run["question"] = None
        if choice in ("stop", "send_back", "send_it_back"):
            run["state"] = "failed"; run["phase_text"] = None
            run["error"] = ({"phase": "checking", "summary": "A check failed (exit 1): ./gradlew :app:testDebugUnitTest",
                             "log_tail": "ComposerTest > send button stays aligned FAILED\n    expected:<48> but was:<44>\n\n412 tests completed, 1 failed"}
                            if kind == "loop" else
                            {"phase": "checking", "summary": "Existing tests were removed or switched off",
                             "log_tail": "\n".join(line[2:] for line in question.splitlines() if line.startswith("- "))})
        else:
            run["state"] = "working" if kind == "loop" else "checking"
            run["phase_text"] = "Round 5: 1 test still failing, as many as at the start" if kind == "loop" else "Running checks"
        SB_LOGS[rid].append(f"[{hms(time.time())}] answered: {choice}"); await sb_tell(run)
    elif action == "answer":
        fut = SB_ANSWERS.get(rid)
        if fut and not fut.done(): fut.set_result(params.get("option_id") or params.get("text") or "")
        run["question"] = None; run["state"] = "filing"; run["phase_text"] = "Thanks. Carrying on"; await sb_tell(run)
    elif action == "abandon":
        t = SB_TASKS.pop(rid, None)
        if t: t.cancel()
        SB_ANSWERS.pop(rid, None); run["question"] = None; run["state"] = "abandoned"; run["phase_text"] = None
        SB_ASKS.pop(rid, None)
        SB_LOGS[rid].append(f"[{hms(time.time())}] abandoned by the owner"); await sb_tell(run); await sb_ask_rebuild(run)
    elif action == "retry":
        run["attempt"] += 1; run["error"] = None; run["build"] = None; run["state"] = "working"; run["phase_text"] = "Starting again"
        SB_LOGS[rid].append(f"[{hms(time.time())}] retry: attempt {run['attempt']}")
        await sb_tell(run); SB_TASKS[rid] = asyncio.create_task(sb_walk(run, fresh=False))
    elif action == "promote":
        run["state"] = "promoting"; run["phase_text"] = "Promoting to main"; run["error"] = None; await sb_tell(run)
        SB_TASKS[rid] = asyncio.create_task(sb_promote(run))
    return {"run": run}, None

def sb_route(method, p, q, data=None):
    """REST: the list for polling, the APK, and the mock's own speed switch. None when not ours."""
    if p == "/auth/password-login" and SB_ROLE == "dev":
        # A mock dev gateway has its own sign-in (§15): the made-up user and password, and no other.
        ok = (data or {}).get("username") == "dev" and (data or {}).get("password") == MOCK_DEV_PASSWORD
        return Raw(b'{"ok": true}', "application/json", 200, "Set-Cookie: hermes_session_at=mock-dev-session; Path=/\r\n") if ok else Raw(b'{"detail": "wrong"}', "application/json", 401)
    if not p.startswith("/api/selfbuild/"): return None
    if not SB_ON: return Raw(b'{"detail": "not found"}', "application/json", 404)
    if p == "/api/selfbuild/runs": return sb_list(q.get("limit", 50))
    if p == "/api/selfbuild/mock":
        if "speed" in q: SB_SPEED[0] = max(0.1, float(q["speed"]))
        if "enabled" in q: SB_ENABLED[0] = str(q["enabled"]) not in ("0", "false")
        # File a run from outside, as another device would: ?start=<request text>
        if "start" in q: sb_new(q["start"], None, q.get("target"))
        return {"speed": SB_SPEED[0], "apk": SB_APK, "enabled": SB_ENABLED[0]}
    m = _re.match(r"/api/selfbuild/builds/([^/]+)/apk$", p)
    if m and m.group(1).startswith("app-") and SB_APK and os.path.exists(SB_APK):
        return Raw(open(SB_APK, "rb").read(), "application/vnd.android.package-archive")
    shot = _re.match(r"/api/selfbuild/builds/([^/]+)/device\.png$", p)
    if shot:
        builds = [r.get("build") for r in SB_RUNS.values()] + [slot[k] for half in SB_CHANNELS.values() for slot in half.values() for k in ("current", "previous")]
        if any(b and b["id"] == shot.group(1) and (b.get("device_check") or {}).get("screenshot") for b in builds):
            return Raw(sb_shot(), "image/png")
        return Raw(b'{"detail": "This build has no screenshot from the test device"}', "application/json", 404)
    return Raw(b'{"detail": "this build has no APK"}', "application/json", 404)


# Push (docs/push-protocol.md): what the gateway can do, and the devices registered with it.
PUSH_ON = os.environ.get("MOCK_PUSH", "1") != "0"
PUSH_FCM = [os.environ.get("MOCK_PUSH_FCM", "0") == "1"]
PUSH_PROJECT = os.environ.get("MOCK_PUSH_PROJECT", "mock-project")
PUSH_TOKEN_FILE = os.environ.get("MOCK_PUSH_TOKEN_FILE")   # the last registered token is written here, never logged
PUSH_DEVICES = {}      # device id -> {id, provider, app, name, updated_at, token}

def push_route(method, p, q, data):
    """REST for /api/push. None when not ours."""
    if p != "/api/push" and not p.startswith("/api/push/"): return None
    def err(code, detail): return Raw(_json.dumps({"detail": detail}).encode(), "application/json", code)
    if not PUSH_ON: return err(404, "not found")
    public = lambda d: {k: d[k] for k in ("id", "provider", "app", "name", "updated_at")}
    if p == "/api/push":
        if "fcm" in q: PUSH_FCM[0] = str(q["fcm"]) not in ("0", "false")   # the mock's own switch
        return {"providers": {"fcm": {"available": PUSH_FCM[0], "project_id": PUSH_PROJECT if PUSH_FCM[0] else None}},
                "devices": [public(d) for d in PUSH_DEVICES.values()]}
    m = _re.match(r"/api/push/devices/([^/]+)$", p)
    if not m: return err(404, "not found")
    did = m.group(1)
    if method == "DELETE":
        PUSH_DEVICES.pop(did, None)
        return Raw(b"", "application/json", 204)
    if method != "PUT": return err(405, "method not allowed")
    if not _re.fullmatch(r"[A-Za-z0-9_-]{8,64}", did): return err(400, "bad device id")
    if data.get("provider") != "fcm": return err(400, "unknown provider")
    if not str(data.get("token") or "").strip(): return err(400, "empty token")
    if not PUSH_FCM[0]: return err(409, "Firebase is not set up on this gateway.")
    if data.get("project_id") and data["project_id"] != PUSH_PROJECT:
        return err(409, "The app was built for another Firebase project.")
    PUSH_DEVICES[did] = {"id": did, "provider": "fcm", "app": data.get("app"), "name": data.get("name"),
                         "updated_at": time.time(), "token": data["token"]}
    sys.stderr.write("push: registered %s provider=%s project_id=%s app=%s name=%s token_len=%d\n" % (
        did, data.get("provider"), data.get("project_id"), data.get("app"), data.get("name"), len(data["token"])))
    if PUSH_TOKEN_FILE: open(PUSH_TOKEN_FILE, "w").write(data["token"])
    return {"device": public(PUSH_DEVICES[did])}
import json as _json
