#!/usr/bin/env python3
"""Contract check: does the Android app speak the wire of the INSTALLED (stock) Hermes gateway?

1. Reads the app's Kotlin sources and lists every JSON-RPC method it can send over the gateway
   socket, with the parameter keys each call site puts on it (plus keys added on the way: the
   chat's ``session_id``, the socket's ``profile``).
2. Imports the installed gateway's own contract modules (never copies them) and decides, per
   call site: is the method served on the socket, which keys the dispatcher would refuse, which
   required keys are missing.
3. Lists the app's REST calls and checks each path with a GET against the live gateway
   (dashboard :9120, API server :8642). GETs only.
4. Optionally (``--probe``, on by default) confirms "unknown method" verdicts of READ-ONLY methods
   with a live socket call.

Writes ``report.md`` and ``report.json`` beside this file. Exit status: 0 all clear; 1 a call not
listed in ``gated.txt`` would be refused; 2 no refusals, but some call site could not be analysed.

Run with any python3: the script re-executes itself under the stock install's interpreter.
Nothing under the Hermes install is written (bytecode writing is off).
"""

from __future__ import annotations

import argparse
import json
import os
import re
import subprocess
import sys
from dataclasses import dataclass, field
from pathlib import Path

HERE = Path(__file__).resolve().parent
APP_ROOT = HERE.parent.parent  # apps/android
SRC_ROOT = APP_ROOT / "app/src/main/java/com/ryderdavid/hermes"
HERMES_ROOT = Path(os.environ.get("HERMES_AGENT_ROOT", Path.home() / ".hermes/hermes-agent"))
ENV_FILE = Path.home() / ".hermes/.env"
DASHBOARD = os.environ.get("CONTRACT_CHECK_DASHBOARD", "http://127.0.0.1:9120")
API_SERVER = os.environ.get("CONTRACT_CHECK_API_SERVER", "http://127.0.0.1:8642")
WS_URL = DASHBOARD.replace("http://", "ws://").replace("https://", "wss://") + "/api/ws"


# ───────────────────────────────────────────── interpreter ─────────────────────────────────────

def _stock_interpreter() -> str | None:
    """The python the installed `hermes` launcher execs (its first `exec <path>` line)."""
    for cand in (HERMES_ROOT / ".hermes/bin/hermes",):
        try:
            text = cand.read_text(errors="replace")
        except OSError:
            continue
        m = re.search(r"^exec\s+(\S+python\S*)", text, re.M)
        if m and Path(m.group(1)).is_file():
            return m.group(1)
    return None


def _ensure_stock_runtime() -> None:
    sys.dont_write_bytecode = True
    if os.environ.get("CONTRACT_CHECK_REEXEC") != "1":
        interp = _stock_interpreter()
        if interp and Path(sys.executable).resolve() != Path(interp).resolve():
            env = dict(os.environ, CONTRACT_CHECK_REEXEC="1")
            env.pop("PYTHONPATH", None)
            env.pop("PYTHONHOME", None)
            os.execve(interp, [interp, "-I", "-B", str(Path(__file__).resolve()), *sys.argv[1:]], env)
    sys.path.insert(0, str(HERMES_ROOT))
    sys._hermes_pin_default_home = True  # what the stock launcher sets
    import hermes_bootstrap  # noqa: F401  (puts the install's dependency environment on sys.path)


# ───────────────────────────────────────────── Kotlin scanning ─────────────────────────────────

def strip_comments(s: str) -> str:
    """Comments blanked to spaces (newlines kept), strings kept, so offsets and lines stay valid."""
    out = list(s)
    i, n = 0, len(s)
    while i < n:
        c = s[i]
        if c == '"':
            i = skip_string(s, i)
            continue
        if c == "'":
            j = i + 1
            while j < n and j < i + 8 and s[j] != "'":
                j += 2 if s[j] == "\\" else 1
            i = j + 1
            continue
        if s.startswith("//", i):
            j = s.find("\n", i)
            j = n if j < 0 else j
            for k in range(i, j):
                out[k] = " "
            i = j
            continue
        if s.startswith("/*", i):
            depth, j = 1, i + 2
            while j < n and depth:
                if s.startswith("/*", j):
                    depth += 1; j += 2
                elif s.startswith("*/", j):
                    depth -= 1; j += 2
                else:
                    j += 1
            for k in range(i, j):
                if out[k] != "\n":
                    out[k] = " "
            i = j
            continue
        i += 1
    return "".join(out)


def skip_string(s: str, i: int) -> int:
    n = len(s)
    if s.startswith('"""', i):
        j = s.find('"""', i + 3)
        return n if j < 0 else j + 3
    j = i + 1
    while j < n:
        c = s[j]
        if c == "\\":
            j += 2
            continue
        if c == '"':
            return j + 1
        if c == "$" and j + 1 < n and s[j + 1] == "{":
            j = skip_balanced(s, j + 1)
            continue
        if c == "\n":
            return j
        j += 1
    return n


def skip_balanced(s: str, i: int) -> int:
    """``s[i]`` is ( [ or {; returns the index just past its partner."""
    pairs = {"(": ")", "[": "]", "{": "}"}
    stack = [pairs[s[i]]]
    j, n = i + 1, len(s)
    while j < n and stack:
        c = s[j]
        if c == '"':
            j = skip_string(s, j)
            continue
        if c == "'":
            k = j + 1
            while k < n and k < j + 8 and s[k] != "'":
                k += 2 if s[k] == "\\" else 1
            j = k + 1
            continue
        if c in pairs:
            stack.append(pairs[c])
        elif stack and c == stack[-1]:
            stack.pop()
        j += 1
    return j


def split_top(s: str, sep: str = ",") -> list[str]:
    parts, depth, start, i, n = [], 0, 0, 0, len(s)
    while i < n:
        c = s[i]
        if c == '"':
            i = skip_string(s, i)
            continue
        if c in "([{":
            depth += 1
        elif c in ")]}":
            depth -= 1
        elif c == sep and depth == 0:
            parts.append(s[start:i])
            start = i + 1
        i += 1
    parts.append(s[start:])
    return [p.strip() for p in parts if p.strip()]


@dataclass
class KFile:
    path: Path
    rel: str
    text: str
    code: str
    line_starts: list[int]
    classes: list[tuple[int, int, str]] = field(default_factory=list)   # (start, end, name)
    funs: list[tuple[int, int, int, str, str]] = field(default_factory=list)  # (decl, body_start, end, name, paramtext)

    def line(self, pos: int) -> int:
        lo, hi = 0, len(self.line_starts) - 1
        while lo < hi:
            mid = (lo + hi + 1) // 2
            if self.line_starts[mid] <= pos:
                lo = mid
            else:
                hi = mid - 1
        return lo + 1

    def enclosing_class(self, pos: int) -> str | None:
        best = None
        for start, end, name in self.classes:
            if start <= pos < end and (best is None or start > best[0]):
                best = (start, name)
        return best[1] if best else None

    def enclosing_fun(self, pos: int):
        best = None
        for f in self.funs:
            if f[0] <= pos < f[2] and (best is None or f[0] > best[0]):
                best = f
        return best


def load_kotlin(root: Path) -> list[KFile]:
    files = []
    for p in sorted(root.rglob("*.kt")):
        text = p.read_text(errors="replace")
        code = strip_comments(text)
        starts = [0] + [m.end() for m in re.finditer("\n", text)]
        kf = KFile(p, str(p.relative_to(root)), text, code, starts)
        for m in re.finditer(r"\b(?:class|object|interface)\s+(\w+)", code):
            brace = code.find("{", m.end())
            nxt_decl = re.compile(r"\b(?:class|object|interface|fun)\s").search(code, m.end())
            if brace < 0 or (nxt_decl and nxt_decl.start() < brace and "(" not in code[m.end():brace]):
                continue
            kf.classes.append((m.start(), skip_balanced(code, brace), m.group(1)))
        for m in re.finditer(r"\bfun\s+(?:<[^>]*>\s*)?(?:[\w.]+\.)?(\w+)\s*\(", code):
            par_open = m.end() - 1
            par_close = skip_balanced(code, par_open)
            params = code[par_open + 1:par_close - 1]
            k = par_close
            # return type, then '=' or '{'
            mm = re.compile(r"\s*(?::\s*[\w.<>?, ()\->*]+?)?\s*(=|\{)").match(code, k)
            if not mm:
                continue
            body_start = mm.end() - 1
            if mm.group(1) == "{":
                end = skip_balanced(code, body_start)
            else:
                end = expr_end(code, mm.end())
            kf.funs.append((m.start(), body_start, end, m.group(1), params))
        files.append(kf)
    return files


def expr_end(code: str, i: int) -> int:
    """End of an expression starting at ``i``: the first newline at depth 0 that does not continue it."""
    n, depth, j = len(code), 0, i
    while j < n:
        c = code[j]
        if c == '"':
            j = skip_string(code, j)
            continue
        if c in "([{":
            j = skip_balanced(code, j)
            continue
        if c in ")]}":
            return j
        if c == ";" and depth == 0:
            return j
        if c == "\n":
            rest = code[j:].lstrip()
            prev = code[i:j].rstrip()
            if prev and (prev[-1] in "=+-*/.,(&|?:" or prev.endswith("->")):
                j += 1
                continue
            if rest.startswith((".", "?.", "?:", "+", "&&", "||", "else", ")")):
                j += 1
                continue
            if prev:
                return j
        j += 1
    return n


# ───────────────────────────────────────────── constants ───────────────────────────────────────

def collect_constants(files: list[KFile]) -> dict[str, str]:
    consts: dict[str, str] = {}
    for kf in files:
        for m in re.finditer(r'\bconst\s+val\s+(\w+)\s*(?::\s*String)?\s*=\s*"([^"$\\]*)"', kf.code):
            owner = kf.enclosing_class(m.start())
            consts[f"{owner}.{m.group(1)}" if owner else m.group(1)] = m.group(2)
            consts.setdefault(f"{kf.rel}::{m.group(1)}", m.group(2))
    return consts


METHOD_RE = re.compile(r"^[a-z][a-z0-9_]*(\.[a-z0-9_]+)+$")
HTTP_VERBS = {"GET", "POST", "PUT", "PATCH", "DELETE", "HEAD"}


def resolve_method(arg: str, kf: KFile, consts: dict[str, str]) -> tuple[str | None, str]:
    """(method, how). method None: not statically a method name (how says why)."""
    a = arg.strip()
    m = re.fullmatch(r'"([^"$\\]*)"', a)
    if m:
        return (m.group(1), "literal") if METHOD_RE.match(m.group(1)) else (None, "not-a-method-literal")
    m = re.fullmatch(r"(?:[a-z][\w]*\.)*([A-Z]\w*)\.([A-Z][A-Z0-9_]*)", a)
    if m:
        key = f"{m.group(1)}.{m.group(2)}"
        if key in consts:
            return consts[key], f"constant {key}"
        return None, f"unresolved constant {key}"
    m = re.fullmatch(r"[A-Z][A-Z0-9_]*", a)
    if m:
        owner = kf.enclosing_class(0)
        for key in (f"{kf.rel}::{a}",):
            if key in consts:
                return consts[key], f"constant {a}"
        return None, f"unresolved constant {a}"
    if re.fullmatch(r"[a-z]\w*", a):
        return None, f"dynamic:{a}"
    return None, f"expr:{a[:60]}"


# ───────────────────────────────────────────── routing ─────────────────────────────────────────
#
# How each wrapper reaches GatewaySocket.call. Read from the sources (see the `chain` text); a call
# site whose (file, class, receiver, callee) matches no rule is reported as an analysis gap, so a
# new wrapper never slips through silently.

ROUTE_SOCKET = {"scoped": True, "adds": [], "chain": "GatewaySocket.call"}
ROUTE_SESSION = {"scoped": True, "adds": ["session_id"],
                 "chain": "SocketChatTransport.rpc -> GatewaySocket.call (adds session_id)"}
ROUTE_ASSIST = {"scoped": True, "adds": [],
                "chain": "AssistService rpc = Workspace lambda -> GatewaySocket.call"}
ROUTE_SELFBUILD = {"scoped": False, "adds": [],
                   "chain": "SelfBuildBackend.rpc -> GatewaySocket.call(scoped = false)"}

ROUTES = [
    # (file regex, class or None, receiver regex or None, callee) -> route
    (r"^core/network/GatewaySocket\.kt$", None, r"^$", "call", dict(ROUTE_SOCKET, chain="GatewaySocket.call (connect)")),
    (r"^data/chat/SocketChatTransport\.kt$", None, r"^socket$", "call", ROUTE_SOCKET),
    (r"^data/chat/ChatController\.kt$", None, r"^transport$", "rpc", ROUTE_SESSION),
    (r"^data/chat/ChatController\.kt$", None, r"^$", "surfaceRpc",
     dict(ROUTE_SESSION, chain="ChatController.surfaceRpc -> SocketChatTransport.rpc -> GatewaySocket.call (adds session_id)")),
    (r"^data/assist/AssistClient\.kt$", "AssistService", r"^$", "rpc", ROUTE_ASSIST),
    (r"^data/assist/AssistClient\.kt$", "ChatAssist", r"^$", "rpc",
     dict(ROUTE_SESSION, chain="ChatAssist rpc = ChatController lambda -> SocketChatTransport.rpc -> GatewaySocket.call (adds session_id)")),
    (r"^data/mindmap/GatewayMindMaps\.kt$", "GatewayMindMapStore", r"^$", "call",
     dict(ROUTE_ASSIST, chain="GatewayMindMapStore.call -> AppContainer.mindMapRpc -> AssistService.call -> GatewaySocket.call")),
    (r"^data/mindmap/GatewayMindMaps\.kt$", "GatewayMindMapAssist", r"^$", "rpc",
     dict(ROUTE_ASSIST, chain="AppContainer.mindMapRpc -> AssistService.call -> GatewaySocket.call")),
    (r"^data/threads/ThreadsGateway\.kt$", "SocketThreadsGateway", r"^$", "call",
     dict(ROUTE_SOCKET, chain="SocketThreadsGateway.call -> GatewaySocket.call")),
    (r"^data/boards/ProjectBoardClient\.kt$", None, r"^$", "request",
     dict(ROUTE_SOCKET, chain="ProjectBoardClient.request -> GatewaySocket.call")),
    (r"^data/selfbuild/SelfBuildRepository\.kt$", None, r"^(backend)?$", "rpc", ROUTE_SELFBUILD),
    (r"^data/selfbuild/SelfBuildRepository\.kt$", None, r"^$", "call", ROUTE_SELFBUILD),
    (r"^data/selfbuild/SelfBuildRepository\.kt$", None, r"^$", "runResult", ROUTE_SELFBUILD),
    (r"^data/surfaces/SurfaceActions\.kt$", None, r"^$", "rpc",
     dict(ROUTE_SESSION, chain="SurfaceActions.rpc = ChatController::surfaceRpc -> SocketChatTransport.rpc (adds session_id)")),
    (r"^ui/", None, r"^env$", "rpc",
     dict(ROUTE_SESSION, chain="SurfaceEnv.rpc = ChatController::surfaceRpc -> SocketChatTransport.rpc (adds session_id)")),
    (r"^data/workspace/Workspace\.kt$", None, r"^(s|socket)$", "call", ROUTE_SOCKET),
    (r"^data/files/ProjectFolders\.kt$", None, r"^s$", "call", ROUTE_SOCKET),
    (r"^ui/spaces/SpacesScreen\.kt$", None, r"^socket$", "call", ROUTE_SOCKET),
]

# Places that pass a method name through (not call sites themselves); any other is a gap.
KNOWN_FORWARDERS = {
    ("AppContainer.kt", "call"), ("data/workspace/Workspace.kt", "call"), ("data/chat/ChatController.kt", "rpc"),
    ("data/chat/SocketChatTransport.kt", "rpc"), ("data/chat/SocketChatTransport.kt", "call"),
    ("data/assist/AssistClient.kt", "rpc"), ("data/mindmap/GatewayMindMaps.kt", "rpc"),
    ("data/threads/ThreadsGateway.kt", "call"), ("data/boards/ProjectBoardClient.kt", "call"),
    ("data/selfbuild/SelfBuildWorkspace.kt", "call"), ("data/selfbuild/SelfBuildRepository.kt", "rpc"),
    ("data/selfbuild/SelfBuildRepository.kt", "call"), ("core/network/GatewaySocket.kt", "call"),
    ("data/chat/ChatController.kt", "surfaceRpc"),
    ("data/chat/ChatEvent.kt", "rpc"),  # ChatTransport's default rpc(method, params, timeout) -> rpc(method, params)
    # REST helpers (their first argument is an HTTP verb or a path; listed under REST)
    ("core/network/DashboardApi.kt", "call"), ("core/network/GatewayApi.kt", "request"),
    ("data/kanban/KanbanClient.kt", "request"),
}

CALLEES = ("call", "rpc", "request", "surfaceRpc", "runResult")
CALL_RE = re.compile(r"(?<![\w])(" + "|".join(CALLEES) + r")\s*\(")


def route_for(kf: KFile, cls: str | None, recv: str, callee: str):
    for frx, fcls, rrx, fcallee, route in ROUTES:
        if callee == fcallee and re.search(frx, kf.rel) and (fcls is None or fcls == cls) and re.search(rrx, recv):
            return route
    return None


def receiver_of(code: str, pos: int) -> str:
    """Receiver before ``callee`` at pos: 'socket' for socket.call / socket?.call, '' for none,
    '(expr)' for a parenthesised receiver."""
    j = pos - 1
    while j >= 0 and code[j] in " \t":
        j -= 1
    if j < 0 or code[j] != ".":
        return ""
    j -= 1
    if j >= 0 and code[j] in "?!":
        j -= 1
        if j >= 0 and code[j] == "!":
            j -= 1
    while j >= 0 and code[j] in " \t\n":
        j -= 1
    if j >= 0 and code[j] == ")":
        return "(expr)"
    k = j
    while k >= 0 and (code[k].isalnum() or code[k] == "_"):
        k -= 1
    return code[k + 1:j + 1]


# ───────────────────────────────────────────── params analysis ─────────────────────────────────

@dataclass
class Keys:
    keys: dict[str, str] = field(default_factory=dict)   # key -> "always" | "conditional"
    unknown: list[str] = field(default_factory=list)     # parts whose keys cannot be read statically
    notes: list[str] = field(default_factory=list)
    values: dict[str, str] = field(default_factory=dict)  # key -> string literal the app puts

    def add(self, k: str, mode: str):
        if self.keys.get(k) == "always":
            return
        self.keys[k] = mode

    def merge(self, other: "Keys", conditional: bool = False):
        for k, m in other.keys.items():
            self.add(k, "conditional" if conditional else m)
        self.unknown += other.unknown
        self.notes += other.notes
        self.values.update(other.values)


NESTED_BUILDER = re.compile(r"\b(buildJsonObject|buildJsonArray|putJsonObject\s*\([^()]*\)|putJsonArray\s*\([^()]*\))\s*\{")


def extract_puts(body: str, ctx) -> Keys:
    """Keys put at the top level of a ``buildJsonObject { body }`` lambda."""
    out = Keys()
    excluded: list[tuple[int, int]] = []
    for m in NESTED_BUILDER.finditer(body):
        brace = body.find("{", m.end() - 1)
        excluded.append((brace, skip_balanced(body, brace)))
    # depth map of braces in body (outside strings)
    depth_at = []
    d, i, n = 0, 0, len(body)
    depth = [0] * (n + 1)
    while i < n:
        c = body[i]
        if c == '"':
            e = skip_string(body, i)
            for k in range(i, min(e, n)):
                depth[k] = d
            i = e
            continue
        if c == "{":
            d += 1
        elif c == "}":
            d -= 1
        depth[i] = d
        i += 1
    seen_branches: dict[str, set[str]] = {}
    for m in re.finditer(r"(?<![\w.])(put|putJsonObject|putJsonArray)\s*\(\s*", body):
        p = m.start()
        if any(a < p < b for a, b in excluded):
            continue
        arg_start = m.end()
        if body.startswith('"', arg_start):
            e = skip_string(body, arg_start)
            key = body[arg_start + 1:e - 1]
            if "$" in key:
                out.unknown.append(f"templated key {key!r}")
                continue
        else:
            open_p = body.rfind("(", 0, m.end())
            close = skip_balanced(body, open_p)
            first = split_top(body[open_p + 1:close - 1])
            key_expr = first[0] if first else "?"
            out.unknown.append(f"dynamic key put({key_expr}, …)")
            continue
        # statement prefix: from the last separator at this nesting level
        k = p - 1
        while k >= 0 and body[k] not in ";\n{}":
            k -= 1
        prefix = body[k + 1:p]
        nested = depth[p] > 0
        branch = "else" if re.search(r"\belse\b", prefix) else ("if" if re.search(r"\bif\s*\(", prefix) else "")
        cond = nested or bool(branch) or "?." in prefix
        if branch:
            seen_branches.setdefault(key, set()).add(branch)
        out.add(key, "conditional" if cond else "always")
        vm = re.match(r'\s*,\s*"([^"$\\]*)"\s*\)', body[e:])
        if vm:
            out.values[key] = vm.group(1)
    for key, branches in seen_branches.items():
        if branches == {"if", "else"}:
            out.keys[key] = "always"
            out.notes.append(f"{key}: put on both branches of an if/else")
    return out


def analyze_params(expr: str | None, kf: KFile, pos: int, ctx, depth: int = 0, trailing: str | None = None) -> Keys:
    out = Keys()
    if expr is None:
        return out  # no params argument: GatewaySocket.call's default empty object
    e = expr.strip()
    e = re.sub(r"\bkotlinx\.serialization\.json\.", "", e)
    if depth > 6:
        out.unknown.append(f"too deep: {e[:60]}")
        return out
    if re.fullmatch(r"JsonObject\s*\(\s*(emptyMap\s*\(\s*\))?\s*\)", e) or re.fullmatch(r"buildJsonObject\s*\{\s*\}", e):
        return out
    m = re.match(r"buildJsonObject\s*\{", e)
    if m and skip_balanced(e, m.end() - 1) == len(e):
        return extract_puts(e[m.end():-1], ctx)
    m = re.fullmatch(r"JsonObject\s*\((.*)\)", e, re.S)
    if m:
        inner = m.group(1).strip()
        parts = split_top(inner, "+")
        if len(parts) > 1:
            out.merge(analyze_params(parts[0], kf, pos, ctx, depth + 1))
            for part in parts[1:]:
                mm = re.fullmatch(r'\(\s*"([^"$]+)"\s+to\s+.*\)', part, re.S)
                if mm:
                    out.add(mm.group(1), "always")
                else:
                    out.unknown.append(f"map term {part[:50]}")
            return out
        mm = re.fullmatch(r"mapOf\s*\((.*)\)", inner, re.S)
        if mm:
            for pair in split_top(mm.group(1)):
                km = re.match(r'"([^"$]+)"\s+to\b', pair)
                (out.add(km.group(1), "always") if km else out.unknown.append(f"map pair {pair[:40]}"))
            return out
    m = re.fullmatch(r"if\s*\((.*?)\)\s*(.+?)\s+else\s+(.+)", e, re.S)
    if m and e.startswith("if"):
        cond_close = skip_balanced(e, e.find("("))
        rest = e[cond_close:].strip()
        then, _, other = _split_else(rest)
        a = analyze_params(then, kf, pos, ctx, depth + 1)
        b = analyze_params(other, kf, pos, ctx, depth + 1)
        for k in set(a.keys) | set(b.keys):
            both = k in a.keys and k in b.keys and a.keys[k] == b.keys[k] == "always"
            out.add(k, "always" if both else "conditional")
        out.unknown += a.unknown + b.unknown
        return out
    # a call to a params-building function: name(args) [{ lambda }] or Obj.name(args)
    m = re.fullmatch(r"(?:([A-Z]\w*)\.)?([a-z]\w*)\s*(\((.*)\))?\s*(\{.*\})?", e, re.S)
    if m and (m.group(3) is not None or m.group(5) is not None):
        owner, name, lam = m.group(1), m.group(2), m.group(5)
        fdef = ctx.find_fun(name, owner, kf)
        if fdef is None:
            out.unknown.append(f"params from {e[:60]} (function not found)")
            return out
        fkf, f = fdef
        body = fkf.code[f[1]:f[2]].strip()
        if body.startswith("="):
            body = body[1:].strip()
        if body.startswith("{"):
            rm = list(re.finditer(r"\breturn\s+", body))
            if rm:
                body = body[rm[-1].end():expr_end(body, rm[-1].end())]
            else:
                body = body[1:-1].strip()
        sub = analyze_params(body, fkf, f[1], ctx, depth + 1)
        if lam is not None:
            extra = analyze_params("buildJsonObject " + lam, kf, pos, ctx, depth + 1)
            sub.merge(extra)
        sub.notes.append(f"params built by {owner + '.' if owner else ''}{name}() at {fkf.rel}:{fkf.line(f[0])}")
        return sub
    m = re.fullmatch(r"[a-z]\w*", e)
    if m:
        return resolve_identifier(e, kf, pos, ctx, depth)
    out.unknown.append(f"expression {e[:80]}")
    return out


def _split_else(rest: str) -> tuple[str, str, str]:
    i, n = 0, len(rest)
    while i < n:
        c = rest[i]
        if c == '"':
            i = skip_string(rest, i); continue
        if c in "([{":
            i = skip_balanced(rest, i); continue
        if rest.startswith("else", i) and (i == 0 or not rest[i - 1].isalnum()):
            return rest[:i].strip(), "else", rest[i + 4:].strip()
        i += 1
    return rest, "", ""


def resolve_identifier(name: str, kf: KFile, pos: int, ctx, depth: int) -> Keys:
    out = Keys()
    fun = kf.enclosing_fun(pos)
    lo = fun[0] if fun else max(0, pos - 6000)
    region = kf.code[lo:pos]
    vals = list(re.finditer(r"\bva[lr]\s+" + re.escape(name) + r"\s*(?::\s*[\w.<>?]+)?\s*=\s*", region))
    if vals:
        v = vals[-1]
        start = lo + v.end()
        end = expr_end(kf.code, start)
        sub = analyze_params(kf.code[start:end], kf, start, ctx, depth + 1)
        sub.notes.append(f"`{name}` is the local value at line {kf.line(lo + v.start())}")
        return sub
    if fun and re.search(r"\b" + re.escape(name) + r"\s*:", fun[4]):
        # a parameter of the enclosing function: read what its callers pass
        idx = next((i for i, p in enumerate(split_top(fun[4])) if re.match(r"(?:\w+\s+)*" + re.escape(name) + r"\s*:", p)), None)
        callers = ctx.callers_of(fun[3], kf)
        if idx is None or not callers:
            out.unknown.append(f"`{name}` is a parameter of {fun[3]}() and no caller was found")
            return out
        for ckf, cpos, args in callers:
            if idx < len(args):
                sub = analyze_params(args[idx], ckf, cpos, ctx, depth + 1)
                out.merge(sub, conditional=len(callers) > 1)
        out.notes.append(f"`{name}` is a parameter of {fun[3]}(); keys from its {len(callers)} caller(s): "
                         + ", ".join(f"{c[0].rel}:{c[0].line(c[1])}" for c in callers))
        return out
    out.unknown.append(f"`{name}` (not resolvable)")
    return out


class Ctx:
    def __init__(self, files: list[KFile]):
        self.files = files

    def find_fun(self, name: str, owner: str | None, here: KFile):
        cands = [(kf, f) for kf in self.files for f in kf.funs if f[3] == name]
        if owner:
            owned = [(kf, f) for kf, f in cands if kf.enclosing_class(f[0]) == owner]
            cands = owned or cands
        same = [(kf, f) for kf, f in cands if kf is here]
        cands = same or cands
        return cands[0] if len(cands) >= 1 else None

    def callers_of(self, name: str, here: KFile):
        out = []
        rx = re.compile(r"(?<![\w])" + re.escape(name) + r"\s*\(")
        for kf in self.files:
            for m in rx.finditer(kf.code):
                if re.search(r"\bfun\s+(?:[\w.]+\.)?$", kf.code[max(0, m.start() - 40):m.start()]):
                    continue
                close = skip_balanced(kf.code, m.end() - 1)
                out.append((kf, m.start(), split_top(kf.code[m.end():close - 1])))
        same = [c for c in out if c[0] is here]
        return same or out


# ───────────────────────────────────────────── call-site extraction ────────────────────────────

@dataclass
class Site:
    file: str
    line: int
    method: str | None
    method_how: str
    route: dict | None
    keys: dict[str, str]
    unknown: list[str]
    notes: list[str]
    callee: str
    receiver: str
    snippet: str
    values: dict[str, str] = field(default_factory=dict)


def extract_sites(files: list[KFile], consts: dict[str, str]):
    ctx = Ctx(files)
    sites: list[Site] = []
    forwarders: list[dict] = []
    for kf in files:
        code = kf.code
        for m in CALL_RE.finditer(code):
            callee = m.group(1)
            pre = code[max(0, m.start() - 40):m.start()]
            if re.search(r"\bfun\s+(?:<[^>]*>\s*)?(?:[\w.]+\.)?$", pre):
                continue
            open_par = m.end() - 1
            close = skip_balanced(code, open_par)
            args = split_top(code[open_par + 1:close - 1])
            if not args:
                continue
            first = args[0]
            if re.fullmatch(r'"(GET|POST|PUT|PATCH|DELETE|HEAD)"', first):
                continue  # REST (DashboardApi/GatewayApi), listed separately
            method, how = resolve_method(first, kf, consts)
            recv = receiver_of(code, m.start())
            cls = kf.enclosing_class(m.start())
            if method is None:
                if how.startswith("dynamic:") and how != "dynamic:it":
                    forwarders.append({"file": kf.rel, "line": kf.line(m.start()), "callee": callee,
                                       "receiver": recv, "arg": how[8:],
                                       "known": (kf.rel, callee) in KNOWN_FORWARDERS})
                continue
            route = route_for(kf, cls, recv, callee)
            positional = [a for a in args[1:] if not re.match(r"^\w+\s*=(?!=)", a)]
            named = {a.split("=", 1)[0].strip(): a.split("=", 1)[1].strip() for a in args[1:] if re.match(r"^\w+\s*=(?!=)", a)}
            pexpr = named.get("params", positional[0] if positional else None)
            keys = analyze_params(pexpr, kf, m.start(), ctx)
            if route is not None:
                route = dict(route)
                if callee == "call" and route["chain"].startswith("GatewaySocket.call") and named.get("scoped") == "false":
                    route["scoped"] = False
                    route["chain"] += " (scoped = false)"
            sites.append(Site(kf.rel, kf.line(m.start()), method, how, route, keys.keys, keys.unknown, keys.notes,
                              callee, recv, " ".join(kf.text[m.start():min(close, m.start() + 160)].split()), keys.values))
        # ConnectCalls.register(METHOD) { params } — sent on every connect, scoped = false
        for m in re.finditer(r"\bConnectCalls\.register\s*\(", code):
            close = skip_balanced(code, m.end() - 1)
            args = split_top(code[m.end():close - 1])
            if not args:
                continue
            method, how = resolve_method(args[0], kf, consts)
            lam_m = re.match(r"\s*\{", code[close:])
            keys = Keys()
            if lam_m:
                lb = close + lam_m.end() - 1
                body = code[lb + 1:skip_balanced(code, lb) - 1].strip()
                keys = analyze_params(body, kf, lb, ctx)
            sites.append(Site(kf.rel, kf.line(m.start()), method, how,
                              {"scoped": False, "adds": [], "chain": "ConnectCalls (sent by GatewaySocket after each connect, scoped = false)"},
                              keys.keys, keys.unknown, keys.notes, "ConnectCalls.register", "",
                              " ".join(kf.text[m.start():close + 40].split())))
        # raw frames written straight to the OkHttp socket: ws.send("""{"jsonrpc":…,"method":"x","params":{…}}""")
        for m in re.finditer(r'\.send\(\s*"""(.*?)"""', code, re.S):
            frame = m.group(1)
            mm = re.search(r'"method"\s*:\s*"([^"$]+)"', frame)
            if not mm:
                continue
            pm = re.search(r'"params"\s*:\s*\{(.*?)\}', frame)
            keys = {k: "always" for k in re.findall(r'"([^"$]+)"\s*:', pm.group(1))} if pm else {}
            sites.append(Site(kf.rel, kf.line(m.start()), mm.group(1), "raw frame literal",
                              {"scoped": False, "adds": [], "chain": "raw ws.send (no profile; any answering frame counts as alive)"},
                              keys, [], [], "ws.send", "ws", " ".join(kf.text[m.start():m.end()].split())[:160]))
    # client.capabilities: its `extras.forEach { put(k, v) }` keys are ClientCapabilities.register keys
    reg_keys = []
    for kf in files:
        for m in re.finditer(r'\bClientCapabilities\.register\s*\(\s*"([^"]+)"', kf.code):
            reg_keys.append((m.group(1), f"{kf.rel}:{kf.line(m.start())}"))
    for s in sites:
        if s.method == "client.capabilities" and any("dynamic key" in u for u in s.unknown):
            s.unknown = [u for u in s.unknown if "dynamic key" not in u]
            for k, where in reg_keys:
                s.keys.setdefault(k, "conditional")
                s.notes.append(f"`{k}` from ClientCapabilities.register at {where}")
    return sites, forwarders


def effective_keys(site: Site) -> dict[str, str]:
    keys = dict(site.keys)
    if site.route:
        for k in site.route["adds"]:
            keys[k] = "always"
        if site.route["scoped"] and "profile" not in keys:
            keys["profile"] = "conditional"  # GatewaySocket.call adds it when a profile is selected
    return keys


# Value-level refusals a key check cannot see. Each is active only while its pattern is still in the
# installed source, so a Hermes update that drops the refusal drops the rule.
VALUE_RULES = [
    {"method": "config.set", "key": "key", "value": "model", "file": "gateway/session_busy_controls.py",
     "pattern": r"params\.get\('key'\) == 'model'[\s\S]{0,400}?raise AuthorityRefusal\('use_session_mutation_model'\)",
     "answer": "4001 use_session_mutation_model (a model pick is session.mutate operation=model)"},
]


# ───────────────────────────────────────────── gateway contract ────────────────────────────────

class Gateway:
    """The installed gateway's socket, read from its own modules.

    ``/api/ws`` -> ``tui_gateway/ws.py::_dispatch_request``: the request goes to
    ``gateway/session_controls.py::AuthorityConnection.dispatch`` (handlers(), GROUP_METHODS,
    canonical key check = 4001). When that answers -32601 and the legacy sidecar registers the
    method (``tui_gateway.server._methods``; one entry per ``contracts.registry.METHODS`` name) and
    ``tui_gateway/ws_legacy_fallback.py::legacy_fallback_allowed`` admits it, the legacy dispatcher
    runs it (``tui_gateway/rpc_dispatch.py``: unknown keys = 4000)."""

    def __init__(self):
        from types import SimpleNamespace
        from unittest.mock import MagicMock

        import tui_gateway.contracts  # noqa: F401  (fills the registries)
        from gateway.runtime_bootstrap import _PURPOSE_CAPABILITIES
        from gateway.session_connections import METHODS as CONNECTION_METHODS
        from gateway.session_controls import _PROFILE_IMPLICIT, AuthorityConnection
        from gateway.session_group_controls import GROUP_METHODS
        from tui_gateway.contracts import registry as reg
        from tui_gateway.ws_legacy_fallback import legacy_fallback_allowed

        self.reg = reg
        self.handler_map = AuthorityConnection.handlers(MagicMock())
        self.handlers = set(self.handler_map)
        self._conn_cls = AuthorityConnection
        self._handler_keys: dict[str, dict | None] = {}
        self.group = set(GROUP_METHODS) | {"profiles.list"}
        self.connection_methods = set(CONNECTION_METHODS)
        self.profile_implicit = set(_PROFILE_IMPLICIT)
        self.legacy = set(reg.METHODS)
        actor = SimpleNamespace(capabilities=frozenset(_PURPOSE_CAPABILITIES["interactive"]))
        self.fallback_ok = lambda m: legacy_fallback_allowed(actor, m)
        # methods the /api/ws read loop answers itself, before any dispatcher (e.g. the heartbeat)
        ws_src = (HERMES_ROOT / "tui_gateway/ws.py").read_text(errors="replace")
        self.ws_local = set(re.findall(r'get\("method"\)\s*==\s*"([^"]+)"', ws_src))
        self.served = self.handlers | self.group | self.ws_local | {m for m in self.legacy if self.fallback_ok(m)}
        try:
            from hermes_cli.plugin_events import PLUGIN_EVENT_PREFIX
            self.plugin_prefix = PLUGIN_EVENT_PREFIX
        except Exception:  # noqa: BLE001
            self.plugin_prefix = "plugin."

    def contract(self, method: str):
        c = self.reg.CANONICAL_METHODS.get(method)
        if c is not None:
            return c, "canonical"
        c = self.reg.METHODS.get(method)
        return (c, "shared") if c is not None else (None, None)

    @staticmethod
    def fields(model) -> dict[str, dict]:
        out = {}
        for name, f in model.model_fields.items():
            key = f.alias or name
            out[key] = {"required": f.is_required(), "name": name, "annotation": str(f.annotation)}
        return out

    def sample(self, ann, depth=0):
        import enum
        import typing

        from pydantic import BaseModel
        if depth > 4:
            return None
        origin = typing.get_origin(ann)
        args = typing.get_args(ann)
        if origin in (typing.Union, getattr(__import__("types"), "UnionType", None)):
            non_none = [a for a in args if a is not type(None)]
            return self.sample(non_none[0], depth + 1) if non_none else None
        if origin is typing.Literal:
            return args[0]
        if getattr(origin, "__name__", "") == "Annotated" or str(origin).endswith("Annotated"):
            return self.sample(args[0], depth + 1)
        if origin in (list, tuple, set, frozenset):
            return []
        if origin is dict:
            return {}
        if isinstance(ann, type):
            if issubclass(ann, enum.Enum):
                return next(iter(ann)).value
            if issubclass(ann, BaseModel):
                return {(f.alias or n): self.sample(f.annotation, depth + 1)
                        for n, f in ann.model_fields.items() if f.is_required()}
            if ann is bool:
                return True
            if ann is int:
                return 1
            if ann is float:
                return 1.0
            if ann is str:
                return "x"
            if ann in (list, tuple):
                return []
            if ann is dict:
                return {}
        return "x"

    def synth(self, model, keys) -> dict:
        fields = {(f.alias or n): f for n, f in model.model_fields.items()}
        return {k: (self.sample(fields[k].annotation) if k in fields else "x") for k in keys}

    def handler_key_rule(self, method: str) -> dict | None:
        """Key checks an authority handler performs itself, read from its source:
        ``set(params) != {…}`` (exact set) or ``set(params) - <set expr>`` (allowed set)."""
        if method in self._handler_keys:
            return self._handler_keys[method]
        import functools
        import inspect
        rule = None
        try:
            fn = self.handler_map.get(method)
            while isinstance(fn, functools.partial):
                fn = fn.func
            if fn is None or not (inspect.isfunction(fn) or inspect.ismethod(fn)):
                src = inspect.getsource(self._conn_cls.handlers)
                m = re.search(r"'" + re.escape(method) + r"'\s*:\s*self\.(\w+)", src)
                fn = getattr(self._conn_cls, m.group(1)) if m else None
            if fn is not None:
                src = inspect.getsource(fn)
                ns = dict(getattr(inspect.getmodule(fn), "__dict__", {}))
                for am in re.finditer(r"^\s*(\w+)\s*=\s*(.+)$", src, re.M):
                    try:
                        val = eval(am.group(2), ns)  # noqa: S307  (set literals / module constants only)
                        if isinstance(val, (set, frozenset)):
                            ns[am.group(1)] = val
                    except Exception:  # noqa: BLE001
                        pass
                exact = re.search(r"set\(params\)\s*!=\s*(\{[^}]*\})", src)
                allowed = []
                for am in re.finditer(r"set\(params\)\s*-\s*", src):
                    j, depth, start = am.end(), 0, am.end()
                    while j < len(src):
                        c = src[j]
                        if c in "([{":
                            depth += 1
                        elif c in ")]}":
                            if depth == 0:
                                break
                            depth -= 1
                        elif depth == 0 and (src.startswith(" or ", j) or src.startswith(" and ", j) or c in ":\n"):
                            break
                        j += 1
                    try:
                        val = eval(src[start:j].strip(), ns)  # noqa: S307
                        if isinstance(val, (set, frozenset)):
                            allowed.append(set(val))
                    except Exception:  # noqa: BLE001
                        pass
                if exact:
                    rule = {"exact": sorted(eval(exact.group(1), {})), "where": inspect.getsourcefile(fn)}
                elif allowed:
                    rule = {"allowed": sorted(set().union(*allowed)), "where": inspect.getsourcefile(fn),
                            "several_checks": len(allowed) > 1}
        except Exception:  # noqa: BLE001
            rule = None
        self._handler_keys[method] = rule
        return rule

    def path_for(self, method: str, keys: dict[str, str]) -> str | None:
        if method in self.ws_local:
            return "ws-loop"
        if method in self.group:
            return "authority"
        if method in self.connection_methods and "owner" not in keys:
            pass  # the authority answers -32601 unless params.owner.type == 'session'
        elif method in self.handlers:
            return "authority"
        if method in self.legacy and self.fallback_ok(method):
            return "legacy"
        return None

    def check(self, method: str, keys: dict[str, str], has_unknown: bool, values: dict[str, str] | None = None) -> dict:
        r = {"method": method, "served_by": None, "contract": None, "rejected": [], "missing": [],
             "maybe_missing": [], "undeclared_not_refused": [], "handler_checked_missing": [],
             "verdict": None, "detail": []}
        path = self.path_for(method, keys)
        r["served_by"] = path
        if path is None:
            if method.startswith(self.plugin_prefix):
                r["verdict"] = "plugin namespace (served only if a plugin registers it)"
                return r
            r["verdict"] = "unknown method"
            if method in self.legacy:
                r["detail"].append("the legacy sidecar has it, but ws_legacy_fallback refuses the fallback "
                                   "(session-owned namespace or process-global verb): -32601")
            else:
                r["detail"].append("neither the session authority nor the legacy sidecar registers it: -32601")
            return r
        if path == "ws-loop":
            r["verdict"] = "ok"
            r["detail"].append("answered by the /api/ws read loop itself (tui_gateway/ws.py), params ignored")
            return r
        if path == "legacy":
            c, kind = self.reg.METHODS[method], "shared"
            r["detail"].append("served by the legacy sidecar fallback (authority answers -32601 first)")
        else:
            c, kind = self.contract(method)
        r["contract"] = kind
        if c is None:
            r["verdict"] = "ok"
            r["detail"].append("served, but no declared contract (keys unchecked)")
            return r
        send = dict(keys)
        if path == "authority" and "profile" in send and method in self.profile_implicit:
            send.pop("profile")
            r["detail"].append("`profile` is stripped by dispatch for this method")
        model = c.params
        fields = self.fields(model)
        always = [k for k, m in send.items() if m == "always"]
        allk = list(send)
        if path == "authority" and kind == "canonical":
            probs_max = self.reg.canonical_param_problems(c, self.synth(model, allk))
            probs_min = self.reg.canonical_param_problems(c, self.synth(model, always))
            r["rejected"] = sorted({p.split(".")[0] for p in probs_max if p.split(".")[0] in send and p.split(".")[0] not in fields})
            other_max = sorted({p for p in probs_max if p.split(".")[0] not in r["rejected"]})
            missing_min = sorted({p for p in probs_min if p.split(".")[0] not in send or p.split(".")[0] in fields} - set(r["rejected"]))
            r["missing"] = sorted(set(m for m in missing_min if m.split(".")[0] not in allk))
            r["maybe_missing"] = sorted(set(m for m in missing_min if m.split(".")[0] in allk and send.get(m.split(".")[0]) == "conditional"))
            leftovers = sorted(set(other_max) - set(r["missing"]) - set(r["maybe_missing"]))
            if leftovers:
                r["detail"].append("dispatcher also flags: " + ", ".join(leftovers) + " (value/validator checks on synthesized values)")
                r["missing"] += [p for p in leftovers if p not in r["missing"]]
            if method in self.reg.METHODS:
                req_missing = [k for k, f in fields.items() if f["required"] and k not in allk and k != "profile"]
                if req_missing:
                    r["missing"] = sorted(set(r["missing"]) | set(req_missing))
                    r["detail"].append("canonical override of a shared name: the canonical contract marks "
                                       + ", ".join(req_missing) + " required; dispatch leaves that refusal to the handler "
                                       "(e.g. session.interrupt without execution_generation answers 4001 stale_generation)")
            r["detail"].append("canonical contract: unknown/missing keys answer 4001 invalid_params before the handler")
        elif path == "authority":
            r["undeclared_not_refused"] = [k for k in allk if k not in fields] if model.model_config.get("extra") == "forbid" else []
            r["handler_checked_missing"] = [k for k, f in fields.items() if f["required"] and k not in allk]
            r["detail"].append("authority handler with a shared (TUI) contract: dispatch does not refuse keys; the handler owns its checks")
        else:  # legacy sidecar: validate_params refuses unknown keys with 4000
            if model.model_config.get("extra") == "forbid":
                _, problem = self.reg.validate_params(c, self.synth(model, allk))
                r["rejected"] = [k for k in allk if k not in fields] if problem else []
            r["handler_checked_missing"] = [k for k, f in fields.items() if f["required"] and k not in allk]
            r["detail"].append("legacy dispatcher: unknown keys answer 4000; missing keys are the handler's to refuse")
        if path == "authority" and (rule := self.handler_key_rule(method)):
            where = rule["where"].replace(str(HERMES_ROOT) + "/", "")
            hsend = dict(send)
            if method in self.profile_implicit:
                hsend.pop("profile", None)
            if "exact" in rule:
                extra = [k for k in hsend if k not in rule["exact"]]
                lack = [k for k in rule["exact"] if k not in hsend]
                r["detail"].append(f"handler requires exactly {{{', '.join(rule['exact'])}}} ({where}); else 4001 invalid_params")
                r["rejected"] = sorted(set(r["rejected"]) | set(extra))
                r["missing"] = sorted(set(r["missing"]) | set(lack))
                r["handler_checked_missing"] = [k for k in r["handler_checked_missing"] if k not in lack]
            else:
                extra = [k for k in hsend if k not in rule["allowed"]]
                r["detail"].append(f"handler refuses keys outside {{{', '.join(rule['allowed'])}}} ({where})"
                                   + (" [several key checks in the handler: union used]" if rule.get("several_checks") else ""))
                r["rejected"] = sorted(set(r["rejected"]) | set(extra))
            r["undeclared_not_refused"] = [k for k in r["undeclared_not_refused"] if k not in r["rejected"]]
        r["value_refusals"] = []
        for rule in VALUE_RULES:
            if rule["method"] == method and (values or {}).get(rule["key"]) == rule["value"]:
                try:
                    active = re.search(rule["pattern"], (HERMES_ROOT / rule["file"]).read_text())
                except OSError:
                    active = None
                if active:
                    r["value_refusals"].append(f'{rule["key"]}="{rule["value"]}" -> {rule["answer"]} ({rule["file"]})')
        cond_rej = [k for k in r["rejected"] if send.get(k) == "conditional"]
        if r["value_refusals"] and not r["rejected"] and not r["missing"]:
            r["verdict"] = "refused value"
            r["detail"] += r["value_refusals"]
        elif r["rejected"]:
            r["verdict"] = "rejected keys"
            if cond_rej:
                r["detail"].append("refused only when the app includes these conditional keys: " + ", ".join(cond_rej))
        elif r["missing"]:
            r["verdict"] = "missing required keys"
        elif r["maybe_missing"]:
            r["verdict"] = "missing required keys"
            r["detail"].append("required keys sent only conditionally: " + ", ".join(r["maybe_missing"]))
        else:
            r["verdict"] = "ok"
        r["declared_keys"] = sorted(fields)
        r["required_keys"] = sorted(k for k, f in fields.items() if f["required"])
        return r


# ───────────────────────────────────────────── REST ────────────────────────────────────────────

REST_PATTERNS = [
    # (file regex, regex, host, prefix)
    (r"^core/network/DashboardApi\.kt$", r'\bcall\(\s*"(GET|POST|PUT|PATCH|DELETE)"\s*,\s*"([^"]+)"', "dashboard", "/api/"),
    (r"^core/network/DashboardApi\.kt$", r'url\(\s*"\$base/(auth/[^"]+)"\s*\)\s*\.json\(\s*"(POST)"', "dashboard-raw", "/"),
    (r"^core/network/GatewaySocket\.kt$", r'url\(\s*"\$base/(api/[^"]+)"\s*\)[\s\S]{0,200}?\.json\(\s*"(POST)"', "dashboard-raw", "/"),
    (r"^core/network/GatewayApi\.kt$", r'\bcall\(\s*"(GET|POST|PUT|PATCH|DELETE)"\s*,\s*"([^"]+)"', "api", "/"),
    (r"^core/network/GatewayApi\.kt$", r'\brequest\(\s*"([^"]+)"[^)]*\)\s*\)?\s*\.(get)\(', "api", "/"),
    (r"^data/chat/SseChatTransport\.kt$", r'\bapi\.request\(\s*"([^"]+)"\)[\s\S]{0,300}?\.(post)\(', "api", "/"),
    (r".*", r'\b(?:dashboard|api|DashboardApi\([^)]*\))\.request\(\s*"(GET|POST|PUT|PATCH|DELETE)"\s*,\s*"([^"]+)"', "dashboard", "/api/"),
    (r".*", r'\bdashboard\.(get|post)\(\s*"([^"]+)"', "dashboard", "/api/"),
    (r".*", r'\bdashboard\.(bytes|download)\(\s*"([^"]+)"', "dashboard", "/api/"),
    (r"^data/surfaces/SurfaceDashboard\.kt$", r'\b(get)\(\s*"([^"]+)"\s*,', "dashboard", "/api/"),
]


def extract_rest(files: list[KFile]) -> list[dict]:
    rows, seen = [], set()
    for kf in files:
        if kf.rel == "core/network/DashboardApi.kt":
            if re.search(r'"\$base/"\)\.get\(\)', kf.code):
                pos = kf.code.find('"$base/")')
                rows.append({"host": "dashboard", "method": "GET", "path": "/", "file": kf.rel, "line": kf.line(pos)})
        for frx, rx, host, prefix in REST_PATTERNS:
            if not re.search(frx, kf.rel):
                continue
            for m in re.finditer(rx, kf.code):
                a, b = m.group(1), m.group(2)
                verb, path = (a, b) if a.upper() in HTTP_VERBS or a in ("get", "post", "bytes", "download") else (b, a)
                verb = {"bytes": "GET", "download": "GET"}.get(verb, verb).upper()
                if host == "dashboard-raw":
                    full, h = "/" + path.lstrip("/"), "dashboard"
                else:
                    full, h = prefix + path.lstrip("/"), host
                key = (h, verb, full, kf.rel, kf.line(m.start()))
                if key in seen:
                    continue
                seen.add(key)
                rows.append({"host": h, "method": verb, "path": full, "file": kf.rel, "line": kf.line(m.start())})
    return rows


def _env_value(name: str) -> str | None:
    try:
        m = re.search(r"^" + re.escape(name) + r"=(.*)$", ENV_FILE.read_text(), re.M)
    except OSError:
        return None
    return m.group(1).strip().strip('"').strip("'") if m else None


def _http_get(url: str, headers: dict, limit: int | None = 400):
    import urllib.error
    import urllib.request
    req = urllib.request.Request(url, headers=headers, method="GET")
    try:
        with urllib.request.urlopen(req, timeout=15) as resp:
            return resp.status, resp.headers.get("Content-Type", ""), resp.read(limit).decode("utf-8", "replace")
    except urllib.error.HTTPError as e:
        return e.code, e.headers.get("Content-Type", ""), e.read(400).decode("utf-8", "replace")
    except Exception as e:  # noqa: BLE001
        return None, "", f"{type(e).__name__}: {e}"


def probe_rest(rows: list[dict]) -> dict:
    """Dashboard (:9120): the live route table from its own ``/openapi.json`` decides path + method
    (its catch-all answers 404 "No such API endpoint" to a GET on a POST-only route, so a GET alone
    cannot tell). GET rows are also fetched. API server (:8642): GET only; 405 means the path exists."""
    dash_tok, api_key = _env_value("HERMES_DASHBOARD_SESSION_TOKEN"), _env_value("API_SERVER_KEY")
    dash_h = {"Accept": "application/json"}
    if dash_tok:
        dash_h.update({"Authorization": f"Bearer {dash_tok}", "X-Hermes-Session-Token": dash_tok})
    api_h = {"Accept": "application/json"}
    if api_key:
        api_h["Authorization"] = f"Bearer {api_key}"
    routes: list[tuple[re.Pattern, set[str], str]] = []
    status, _, body = _http_get(DASHBOARD + "/openapi.json", dash_h, limit=None)
    meta = {"openapi_status": status}
    if status == 200:
        try:
            spec = json.loads(body)
            for path, ops in spec.get("paths", {}).items():
                rx = re.compile("^" + "[^/]+".join(re.escape(part) for part in re.split(r"\{[^}]+\}", path)) + "$")
                routes.append((rx, {m.upper() for m in ops}, path))
            meta["openapi_paths"] = len(routes)
        except ValueError:
            pass
    cache: dict[tuple[str, str], tuple] = {}
    for r in rows:
        path = re.sub(r"\$\{[^}]*\}|\$\w+", "contract-check-probe", r["path"])
        r["probe_path"] = path
        if r["host"] == "dashboard":
            hits = [(ops, tpl) for rx, ops, tpl in routes if rx.match(path)]
            # a literal path beats a template (FastAPI matches in order; close enough here)
            if hits:
                ops = set().union(*(h[0] for h in hits))
                r["openapi"] = ", ".join(sorted({h[1] for h in hits}))
                r["exists"] = f"yes ({r['method']})" if r["method"] in ops else f"path exists, but not for {r['method']} (has {', '.join(sorted(ops))})"
            else:
                r["exists"] = "no (not in the gateway's OpenAPI route table)" if routes else "unknown (no OpenAPI)"
            if r["method"] == "GET":
                ck = (DASHBOARD, path)
                cache.setdefault(ck, _http_get(DASHBOARD + path, dash_h))
                r["status"], ctype, b = cache[ck]
                if r["status"] == 404 and "No such API endpoint" in b:
                    r["exists"] = "no (404 No such API endpoint)"
                r["body"] = " ".join(b.split())[:120] if r["status"] != 200 else ""
        else:
            ck = (API_SERVER, path)
            cache.setdefault(ck, _http_get(API_SERVER + path, api_h))
            st, ctype, b = cache[ck]
            r["status"] = st
            if st is None:
                r["exists"] = "unreachable"
            elif st == 404 and ("404: Not Found" in b or '"Not Found"' in b):
                r["exists"] = "no (route not found)"
            elif st == 404:
                r["exists"] = "yes (404 from the handler: placeholder id unknown)"
            elif st == 405:
                r["exists"] = "yes (405: path exists, GET not allowed)"
            else:
                r["exists"] = "yes"
            r["body"] = " ".join(b.split())[:120] if st != 200 else ""
    return meta


# ───────────────────────────────────────────── live socket probe ───────────────────────────────

READ_ONLY = re.compile(r"^gateway\.ping$|\.(list|get|status|info|search|tail|transcript|live|beads|describe|release_status|threads|card|settings\.get|issue|log|project_sessions|hosts)$")


def probe_socket(methods: list[str]) -> dict[str, dict]:
    """Calls each READ-ONLY method once with {} on a fresh socket; reports the gateway's answer."""
    import asyncio
    try:
        import websockets
    except ImportError:
        return {m: {"error": "websockets not importable"} for m in methods}
    tok = _env_value("HERMES_DASHBOARD_SESSION_TOKEN")
    if not tok:
        return {m: {"error": "no session token"} for m in methods}

    async def run():
        out = {}
        async with websockets.connect(f"{WS_URL}?token={tok}", max_size=None) as ws:
            for i, m in enumerate(methods, 1):
                await ws.send(json.dumps({"jsonrpc": "2.0", "id": i, "method": m, "params": {}}))
                while True:
                    r = json.loads(await asyncio.wait_for(ws.recv(), 30))
                    if r.get("id") == i:
                        break
                if "error" in r:
                    out[m] = {"error_code": r["error"].get("code"), "message": str(r["error"].get("message"))[:160],
                              "reason": (r["error"].get("data") or {}).get("reason") if isinstance(r["error"].get("data"), dict) else None}
                else:
                    out[m] = {"ok": True}
        return out

    try:
        return asyncio.run(run())
    except Exception as e:  # noqa: BLE001
        return {m: {"error": f"{type(e).__name__}: {str(e)[:120]}"} for m in methods}


# ───────────────────────────────────────────── report ──────────────────────────────────────────

FAILING = {"unknown method", "rejected keys", "missing required keys", "refused value"}


def load_gated() -> set[str]:
    p = HERE / "gated.txt"
    if not p.exists():
        return set()
    return {ln.split("#", 1)[0].strip() for ln in p.read_text().splitlines() if ln.split("#", 1)[0].strip()}


def fmt_keys(keys: dict[str, str]) -> str:
    return ", ".join(f"{k}{'?' if m == 'conditional' else ''}" for k, m in sorted(keys.items())) or "(none)"


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__.split("\n\n")[0])
    ap.add_argument("--offline", action="store_true", help="no live checks (REST GETs, socket probes)")
    ap.add_argument("--no-probe", action="store_true", help="skip the live socket probes of read-only methods")
    ap.add_argument("--quiet", action="store_true", help="print only the summary")
    args = ap.parse_args()

    _ensure_stock_runtime()
    gw = Gateway()
    files = load_kotlin(SRC_ROOT)
    consts = collect_constants(files)
    sites, forwarders = extract_sites(files, consts)
    gated = load_gated()

    rows = []
    for s in sites:
        eff = effective_keys(s)
        row = {"file": f"app/src/main/java/com/ryderdavid/hermes/{s.file}", "line": s.line, "method": s.method,
               "method_source": s.method_how, "route": s.route["chain"] if s.route else None,
               "app_keys": s.keys, "sent_keys": eff, "undetermined": s.unknown, "notes": s.notes,
               "snippet": s.snippet}
        if s.method is None:
            row.update(verdict="undetermined method", detail=[s.method_how])
        elif s.route is None:
            row.update(verdict="unrouted", detail=[f"no ROUTES rule for receiver `{s.receiver}` / `{s.callee}` here: cannot tell if this reaches the socket"])
            row["check"] = gw.check(s.method, eff, bool(s.unknown))
        else:
            chk = gw.check(s.method, eff, bool(s.unknown), s.values)
            row["check"] = chk
            row["verdict"] = chk["verdict"]
            row["detail"] = list(chk["detail"])
            if s.unknown:
                row["detail"].append("keys not fully determined statically: " + "; ".join(s.unknown))
        row["gated"] = s.method in gated
        row["fails"] = row["verdict"] in FAILING and not row["gated"]
        rows.append(row)

    probes = {}
    if not args.offline and not args.no_probe:
        want = sorted({r["method"] for r in rows if r.get("verdict") == "unknown method" and READ_ONLY.search(r["method"] or "")})
        if want:
            probes = probe_socket(want)
            for r in rows:
                if r["method"] in probes:
                    r["live_probe"] = probes[r["method"]]

    rest = extract_rest(files)
    rest_meta = probe_rest(rest) if not args.offline else {}

    gaps = [r for r in rows if r["verdict"] in ("unrouted", "undetermined method")] + \
           [f for f in forwarders if not f["known"]]
    failing = [r for r in rows if r["fails"]]
    summary = {
        "call_sites": len(rows), "methods": len({r["method"] for r in rows}),
        "failing_call_sites": len(failing), "failing_methods": sorted({r["method"] for r in failing}),
        "analysis_gaps": len(gaps), "gated": sorted(gated),
        "gateway": str(HERMES_ROOT), "socket_methods_served": len(gw.served),
    }
    report = {"summary": summary, "socket_calls": rows, "forwarders": forwarders, "rest": rest, "rest_meta": rest_meta, "socket_probes": probes}
    (HERE / "report.json").write_text(json.dumps(report, indent=2, default=str) + "\n")
    md = render_md(report)
    (HERE / "report.md").write_text(md)
    if not args.quiet:
        print(md)
    else:
        print(json.dumps(summary, indent=2))
    print(f"\nWrote {HERE / 'report.md'} and {HERE / 'report.json'}", file=sys.stderr)
    return 1 if failing else (2 if gaps else 0)


def render_md(rep: dict) -> str:
    s = rep["summary"]
    out = ["# Android app vs installed Hermes gateway: contract check", "",
           f"Gateway source: `{s['gateway']}` ({s['socket_methods_served']} socket methods served). "
           f"App call sites: {s['call_sites']} ({s['methods']} methods). "
           f"Failing (not gated): {s['failing_call_sites']} call sites, methods: "
           f"{', '.join(s['failing_methods']) or 'none'}. Analysis gaps: {s['analysis_gaps']}.", "",
           "Key notation: `k?` = sent only under a condition (e.g. `profile?` when a profile is selected).", "",
           "## Socket calls", "",
           "| verdict | method | sent keys | problem keys | call site | route |", "|---|---|---|---|---|---|"]
    order = {"unknown method": 0, "rejected keys": 1, "missing required keys": 2, "refused value": 3, "unrouted": 4, "undetermined method": 5}
    for r in sorted(rep["socket_calls"], key=lambda r: (order.get(r["verdict"], 9), r["method"] or "", r["file"], r["line"])):
        chk = r.get("check") or {}
        probs = []
        if chk.get("rejected"):
            probs.append("rejects: " + ", ".join(chk["rejected"]))
        if chk.get("missing"):
            probs.append("missing: " + ", ".join(chk["missing"]))
        if chk.get("maybe_missing"):
            probs.append("maybe missing: " + ", ".join(chk["maybe_missing"]))
        if chk.get("undeclared_not_refused"):
            probs.append("undeclared (not refused): " + ", ".join(chk["undeclared_not_refused"]))
        if chk.get("handler_checked_missing"):
            probs.append("handler may require: " + ", ".join(chk["handler_checked_missing"]))
        if chk.get("value_refusals"):
            probs.append("refused: " + "; ".join(chk["value_refusals"]))
        if r.get("undetermined"):
            probs.append("UNDETERMINED: " + "; ".join(r["undetermined"]))
        if r.get("live_probe"):
            lp = r["live_probe"]
            probs.append("live: " + (f"{lp.get('error_code')} {lp.get('reason') or lp.get('message')}" if "error_code" in lp else ("ok" if lp.get("ok") else lp.get("error", ""))))
        verdict = r["verdict"] + (" (gated)" if r.get("gated") else "")
        short = r["file"].replace("app/src/main/java/com/ryderdavid/hermes/", "")
        out.append(f"| {verdict} | `{r['method']}` | {fmt_keys(r['sent_keys'])} | {'<br>'.join(probs)} | `{short}:{r['line']}` | {r['route'] or '?'} |")
    out += ["", "Call-site paths are relative to `apps/android/app/src/main/java/com/ryderdavid/hermes/`.", "",
            "### Details", ""]
    for r in sorted(rep["socket_calls"], key=lambda r: (r["method"] or "", r["file"], r["line"])):
        det = (r.get("detail") or []) + r.get("notes", [])
        if det:
            short = r["file"].replace("app/src/main/java/com/ryderdavid/hermes/", "")
            out.append(f"- `{r['method']}` at `{short}:{r['line']}`: " + "; ".join(det))
    out += ["", "## Method-name forwarders (method passed through a variable)", "",
            "| file:line | callee | known wrapper |", "|---|---|---|"]
    for f in rep["forwarders"]:
        out.append(f"| `{f['file']}:{f['line']}` | `{f['receiver'] + '.' if f['receiver'] else ''}{f['callee']}({f['arg']}, …)` | {'yes' if f['known'] else '**NO: add a ROUTES rule**'} |")
    out += ["", "## REST calls (live GET probe)", "",
            "| host | app method | path | exists? | status | call site |", "|---|---|---|---|---|---|"]
    for r in sorted(rep["rest"], key=lambda r: (r["host"], r["path"], r["method"])):
        host = "dashboard :9120" if r["host"] == "dashboard" else "API server :8642"
        out.append(f"| {host} | {r['method']} | `{r['path']}` | {r.get('exists', 'not probed')} | {r.get('status', '')} | `{r['file']}:{r['line']}` |")
    out.append("")
    return "\n".join(out)


if __name__ == "__main__":
    sys.exit(main())
