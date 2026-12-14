"""Core subscription usage fetching, normalization, and caching.

Supports:
- ChatGPT / Codex (openai-codex)
- Claude Code (claude-code)
- Gemini Ultra (google-ai-ultra)

Never includes tokens, Authorization headers, or credential payloads in outputs,
cache files, or error messages.
"""
from __future__ import annotations

import base64
from datetime import datetime, timezone
import json
import os
from pathlib import Path
import time
from typing import Any, Callable, Optional
from urllib import error as urllib_error
from urllib import request as urllib_request

VERSION = "0.1.0"
SCHEMA_VERSION = 1

DEFAULT_TTL_SECONDS = {
    "openai-codex": 120,
    "claude-code": 600,  # 10 min aggressive cache to avoid Anthropic 429s
    "google-ai-ultra": 180,
}

PROVIDER_META = {
    "openai-codex": {
        "name": "ChatGPT / Codex",
        "aliases": ["chatgpt", "codex", "openai-codex"],
    },
    "claude-code": {
        "name": "Claude Code",
        "aliases": ["claude", "anthropic", "claude-code"],
    },
    "google-ai-ultra": {
        "name": "Google AI Ultra",
        "aliases": ["gemini", "gemini-ultra", "google", "google-ai-ultra"],
    },
}

PROVIDER_ORDER = ("google-ai-ultra", "claude-code", "openai-codex")


class HttpError(Exception):
    """Structured HTTP error without leaking auth headers."""

    def __init__(self, status: int, message: str = ""):
        super().__init__(f"HTTP {status}: {message}" if message else f"HTTP {status}")
        self.status = status
        self.message = message


def _now_dt() -> datetime:
    return datetime.now(timezone.utc)


def _iso_from_ts(ts: float) -> str:
    return datetime.fromtimestamp(ts, tz=timezone.utc).isoformat()


def _parse_reset_at(value: Any, reset_after_seconds: Any = None, now_ts: Optional[float] = None) -> Optional[str]:
    """Normalize unix timestamp, ISO string, or relative seconds into UTC ISO-8601."""
    if value is not None:
        if isinstance(value, (int, float)):
            if value > 1e12:  # milliseconds
                value = value / 1000.0
            return _iso_from_ts(float(value))
        if isinstance(value, str) and value.strip():
            raw = value.strip()
            try:
                num = float(raw)
                if num > 1e12:
                    num = num / 1000.0
                return _iso_from_ts(num)
            except ValueError:
                pass
            try:
                dt = datetime.fromisoformat(raw.replace("Z", "+00:00"))
                if dt.tzinfo is None:
                    dt = dt.replace(tzinfo=timezone.utc)
                return dt.astimezone(timezone.utc).isoformat()
            except ValueError:
                return raw
    if reset_after_seconds is not None:
        try:
            base = now_ts if now_ts is not None else time.time()
            return _iso_from_ts(base + float(reset_after_seconds))
        except (TypeError, ValueError):
            return None
    return None


def classify_status(used_percent: float) -> str:
    """Classify usage percentage into healthy / watch / near_cap / exhausted."""
    if used_percent >= 100.0:
        return "exhausted"
    if used_percent >= 90.0:
        return "near_cap"
    if used_percent >= 75.0:
        return "watch"
    return "healthy"


def _clamp_percent(value: float) -> float:
    return round(max(0.0, min(100.0, float(value))), 1)


def _build_window(label: str, used_percent: Optional[float], reset_at: Optional[str]) -> Optional[dict[str, Any]]:
    if used_percent is None:
        return None
    used = _clamp_percent(used_percent)
    remaining = _clamp_percent(100.0 - used)
    return {
        "label": label,
        "used_percent": used,
        "remaining_percent": remaining,
        "reset_at": reset_at,
        "status": classify_status(used),
    }


def _normalize_provider_entry(
    provider_id: str,
    *,
    plan: Optional[str],
    five_hour: Optional[dict[str, Any]],
    weekly: Optional[dict[str, Any]],
    cached_at: str,
    stale: bool = False,
    stale_reason: Optional[str] = None,
) -> dict[str, Any]:
    meta = PROVIDER_META[provider_id]
    windows: dict[str, Any] = {}
    if five_hour is not None:
        windows["five_hour"] = five_hour
    if weekly is not None:
        windows["weekly"] = weekly

    tightest_key: Optional[str] = None
    tightest: Optional[dict[str, Any]] = None
    for key in ("five_hour", "weekly"):
        w = windows.get(key)
        if w is None:
            continue
        if tightest is None or w["used_percent"] > tightest["used_percent"]:
            tightest = w
            tightest_key = key

    used_pct = tightest["used_percent"] if tightest else 0.0
    rem_pct = tightest["remaining_percent"] if tightest else 100.0
    reset_at = tightest["reset_at"] if tightest else None
    status = tightest["status"] if tightest else "healthy"

    entry: dict[str, Any] = {
        "id": provider_id,
        "name": meta["name"],
        "aliases": list(meta["aliases"]),
        "plan": plan,
        "status": status,
        "cached_at": cached_at,
        "stale": bool(stale),
        "windows": windows,
        "tightest_window": tightest_key,
        "used_percent": used_pct,
        "remaining_percent": rem_pct,
        "reset_at": reset_at,
    }
    if stale and stale_reason:
        entry["stale_reason"] = stale_reason
    return entry


def _default_cache_file() -> Path:
    override = os.environ.get("HERMES_SUBSCRIPTION_USAGE_CACHE_FILE")
    if override:
        return Path(override)
    state_dir = os.environ.get("HERMES_SUBSCRIPTION_USAGE_STATE_DIR")
    base = Path(state_dir) if state_dir else Path.home() / ".hermes" / "state" / "subscription-usage"
    return base / "cache.json"


def _read_cache(cache_path: Path) -> dict[str, Any]:
    if not cache_path.exists():
        return {}
    try:
        data = json.loads(cache_path.read_text(encoding="utf-8"))
        return data if isinstance(data, dict) else {}
    except (OSError, json.JSONDecodeError, ValueError):
        return {}


def _write_cache(cache_path: Path, data: dict[str, Any]) -> None:
    try:
        cache_path.parent.mkdir(parents=True, exist_ok=True)
        cache_path.write_text(json.dumps(data, indent=2), encoding="utf-8")
    except OSError:
        pass


def _ttl_for(provider_id: str) -> int:
    if provider_id == "claude-code":
        raw = os.environ.get("HERMES_SUBSCRIPTION_USAGE_CLAUDE_TTL_S")
        if raw:
            try:
                return max(60, int(raw))
            except ValueError:
                pass
    return DEFAULT_TTL_SECONDS.get(provider_id, 180)


def _default_http_json(
    method: str,
    url: str,
    headers: dict[str, str],
    body: Optional[dict[str, Any]] = None,
    timeout: float = 12.0,
) -> dict[str, Any]:
    payload = json.dumps(body).encode("utf-8") if body is not None else None
    req_headers = dict(headers)
    if payload is not None:
        req_headers.setdefault("Content-Type", "application/json")
    req = urllib_request.Request(url, data=payload, headers=req_headers, method=method)
    try:
        with urllib_request.urlopen(req, timeout=timeout) as resp:
            raw = resp.read().decode("utf-8", errors="replace")
            return json.loads(raw) if raw.strip() else {}
    except urllib_error.HTTPError as exc:
        raise HttpError(exc.code, exc.reason or "") from None
    except urllib_error.URLError as exc:
        raise HttpError(0, str(exc.reason)) from None
    except (TimeoutError, OSError, json.JSONDecodeError) as exc:
        raise HttpError(0, type(exc).__name__) from None


def _read_json_file(path: Path) -> Optional[dict[str, Any]]:
    if not path.exists():
        return None
    try:
        data = json.loads(path.read_text(encoding="utf-8"))
        return data if isinstance(data, dict) else None
    except (OSError, json.JSONDecodeError, ValueError):
        return None


def _jwt_chatgpt_account_id(token: str) -> Optional[str]:
    parts = token.split(".")
    if len(parts) < 2:
        return None
    try:
        padded = parts[1] + "=" * (-len(parts[1]) % 4)
        claims = json.loads(base64.urlsafe_b64decode(padded.encode("ascii")).decode("utf-8"))
        auth_claim = claims.get("https://api.openai.com/auth")
        if isinstance(auth_claim, dict):
            acct = auth_claim.get("chatgpt_account_id")
            if isinstance(acct, str) and acct.strip():
                return acct.strip()
    except Exception:
        return None
    return None


def _resolve_codex_credentials(home: Optional[Path] = None) -> Optional[tuple[str, Optional[str]]]:
    """Return (access_token, account_id) for ChatGPT / Codex, or None."""
    env_token = os.environ.get("CODEX_OAUTH_TOKEN") or os.environ.get("OPENAI_CODEX_ACCESS_TOKEN")
    if env_token and env_token.strip():
        tok = env_token.strip()
        acct = os.environ.get("CHATGPT_ACCOUNT_ID") or _jwt_chatgpt_account_id(tok)
        return tok, acct

    # Try Hermes auth helper if available (only when using real home)
    if home is None:
        try:
            from hermes_cli.auth import resolve_codex_runtime_credentials  # type: ignore

            creds = resolve_codex_runtime_credentials(read_only=True)
            if isinstance(creds, dict):
                tok = creds.get("api_key") or creds.get("access_token")
                if isinstance(tok, str) and tok.strip():
                    acct = creds.get("account_id") or creds.get("chatgpt_account_id") or _jwt_chatgpt_account_id(tok)
                    return tok.strip(), acct
        except Exception:
            pass

    base = home if home is not None else Path.home()
    for path in (base / ".codex" / "auth.json", base / ".hermes" / "auth.json"):
        data = _read_json_file(path)
        if not data:
            continue
        if path.parent.name == ".hermes":
            providers = data.get("providers")
            if isinstance(providers, dict):
                data = providers.get("openai-codex") or {}
        tokens = data.get("tokens") if isinstance(data.get("tokens"), dict) else data
        if isinstance(tokens, dict):
            tok = tokens.get("access_token") or tokens.get("token")
            if isinstance(tok, str) and tok.strip():
                acct = (
                    tokens.get("account_id")
                    or tokens.get("chatgpt_account_id")
                    or data.get("account_id")
                    or _jwt_chatgpt_account_id(tok)
                )
                return tok.strip(), acct
    return None


def _resolve_claude_credentials(home: Optional[Path] = None) -> Optional[str]:
    """Return OAuth access token for Claude Code, or None."""
    env_token = os.environ.get("CLAUDE_CODE_OAUTH_TOKEN")
    if env_token and env_token.strip():
        return env_token.strip()

    base = home if home is not None else Path.home()
    creds_data = _read_json_file(base / ".claude" / ".credentials.json")
    if creds_data:
        oauth = creds_data.get("claudeAiOauth")
        if isinstance(oauth, dict):
            tok = oauth.get("accessToken") or oauth.get("access_token")
            if isinstance(tok, str) and tok.strip():
                return tok.strip()
        tok = creds_data.get("accessToken") or creds_data.get("access_token")
        if isinstance(tok, str) and tok.strip():
            return tok.strip()

    hermes_auth = _read_json_file(base / ".hermes" / "auth.json")
    if hermes_auth and isinstance(hermes_auth.get("providers"), dict):
        anth = hermes_auth["providers"].get("anthropic")
        if isinstance(anth, dict):
            tokens = anth.get("tokens") if isinstance(anth.get("tokens"), dict) else anth
            tok = tokens.get("access_token")
            if isinstance(tok, str) and tok.strip():
                return tok.strip()
    return None


def _resolve_gemini_credentials(home: Optional[Path] = None) -> Optional[str]:
    """Return Google OAuth bearer token for Gemini Ultra / Gemini CLI, or None."""
    for env_key in ("GOOGLE_AI_ULTRA_OAUTH_TOKEN", "GEMINI_OAUTH_TOKEN"):
        val = os.environ.get(env_key)
        if val and val.strip():
            return val.strip()

    base = home if home is not None else Path.home()
    hermes_auth = _read_json_file(base / ".hermes" / "auth.json")
    if hermes_auth and isinstance(hermes_auth.get("providers"), dict):
        for key in ("google-ai-ultra", "google", "gemini"):
            entry = hermes_auth["providers"].get(key)
            if isinstance(entry, dict):
                tokens = entry.get("tokens") if isinstance(entry.get("tokens"), dict) else entry
                tok = tokens.get("access_token")
                if isinstance(tok, str) and tok.strip():
                    return tok.strip()

    gemini_creds = _read_json_file(base / ".gemini" / "oauth_creds.json")
    if gemini_creds:
        tok = gemini_creds.get("access_token") or gemini_creds.get("accessToken")
        if isinstance(tok, str) and tok.strip():
            return tok.strip()
    return None


def parse_codex_payload(payload: dict[str, Any], cached_at: str, now_ts: Optional[float] = None) -> dict[str, Any]:
    rl = payload.get("rate_limit")
    rate_limit: dict[str, Any] = rl if isinstance(rl, dict) else payload
    pw = rate_limit.get("primary_window")
    primary = pw if isinstance(pw, dict) else None
    sw = rate_limit.get("secondary_window")
    secondary = sw if isinstance(sw, dict) else None

    def _window_from_codex(w: Optional[dict[str, Any]], label: str) -> Optional[dict[str, Any]]:
        if not w:
            return None
        used = w.get("used_percent")
        if used is None and w.get("remaining_percent") is not None:
            used = 100.0 - float(w["remaining_percent"])
        if used is None:
            return None
        reset_at = _parse_reset_at(w.get("reset_at"), w.get("reset_after_seconds"), now_ts=now_ts)
        return _build_window(label, float(used), reset_at)

    plan = payload.get("plan_type") or payload.get("plan")
    return _normalize_provider_entry(
        "openai-codex",
        plan=str(plan) if plan else None,
        five_hour=_window_from_codex(primary, "5-hour"),
        weekly=_window_from_codex(secondary, "Weekly"),
        cached_at=cached_at,
    )


def _normalize_utilization(raw: Any) -> Optional[float]:
    if raw is None:
        return None
    val = float(raw)
    # Anthropic sometimes returns 0-100 percentages; handle 0-1 fractions defensively
    if 0.0 < val <= 1.0:
        # Only treat as fraction if it has decimals and is <= 1.0? Note: 1% is 1.0,
        # Anthropic /api/oauth/usage returns 0..100 (e.g. 42.0). Keep as-is unless explicitly < 1.0 and non-zero.
        pass
    return val


def parse_claude_payload(payload: dict[str, Any], cached_at: str, now_ts: Optional[float] = None) -> dict[str, Any]:
    def _window_from_claude(w: Any, label: str) -> Optional[dict[str, Any]]:
        if not isinstance(w, dict):
            return None
        util = _normalize_utilization(w.get("utilization"))
        if util is None:
            return None
        reset_at = _parse_reset_at(w.get("resets_at") or w.get("reset_at"), now_ts=now_ts)
        return _build_window(label, util, reset_at)

    five_hour = _window_from_claude(payload.get("five_hour"), "5-hour")
    weekly = _window_from_claude(payload.get("seven_day"), "Weekly")
    plan = payload.get("plan") or payload.get("tier") or "Claude Code"
    return _normalize_provider_entry(
        "claude-code",
        plan=str(plan) if plan else None,
        five_hour=five_hour,
        weekly=weekly,
        cached_at=cached_at,
    )


def parse_gemini_payload(
    quota_payload: dict[str, Any],
    *,
    tier_name: Optional[str],
    cached_at: str,
    now_ts: Optional[float] = None,
) -> dict[str, Any]:
    buckets = quota_payload.get("buckets")
    five_hour: Optional[dict[str, Any]] = None
    weekly: Optional[dict[str, Any]] = None

    if isinstance(buckets, list) and buckets:
        # Pick the tightest remainingFraction across model buckets
        tightest_bucket: Optional[dict[str, Any]] = None
        tightest_rem: Optional[float] = None
        for b in buckets:
            if not isinstance(b, dict):
                continue
            frac = b.get("remainingFraction")
            if frac is None:
                continue
            rem_pct = float(frac) * 100.0
            if tightest_rem is None or rem_pct < tightest_rem:
                tightest_rem = rem_pct
                tightest_bucket = b
        if tightest_bucket is not None and tightest_rem is not None:
            used_pct = 100.0 - tightest_rem
            reset_at = _parse_reset_at(tightest_bucket.get("resetTime"), now_ts=now_ts)
            five_hour = _build_window("5-hour", used_pct, reset_at)
    else:
        # Fallback for summary-style payloads with explicit windows
        if isinstance(quota_payload.get("five_hour"), dict):
            w = quota_payload["five_hour"]
            used = w.get("used_percent")
            if used is None and w.get("remaining_percent") is not None:
                used = 100.0 - float(w["remaining_percent"])
            if used is not None:
                five_hour = _build_window("5-hour", float(used), _parse_reset_at(w.get("reset_at"), now_ts=now_ts))
        if isinstance(quota_payload.get("weekly"), dict):
            w = quota_payload["weekly"]
            used = w.get("used_percent")
            if used is None and w.get("remaining_percent") is not None:
                used = 100.0 - float(w["remaining_percent"])
            if used is not None:
                weekly = _build_window("Weekly", float(used), _parse_reset_at(w.get("reset_at"), now_ts=now_ts))

    return _normalize_provider_entry(
        "google-ai-ultra",
        plan=tier_name or "Google AI Ultra",
        five_hour=five_hour,
        weekly=weekly,
        cached_at=cached_at,
    )


def _fetch_codex(
    http_json: Callable[..., dict[str, Any]],
    creds: tuple[str, Optional[str]],
    cached_at: str,
    now_ts: float,
) -> dict[str, Any]:
    token, account_id = creds
    headers = {
        "Authorization": f"Bearer {token}",
        "Accept": "application/json",
        "User-Agent": f"hermes-subscription-usage/{VERSION}",
    }
    if account_id:
        headers["ChatGPT-Account-Id"] = account_id
    payload = http_json("GET", "https://chatgpt.com/backend-api/wham/usage", headers)
    return parse_codex_payload(payload, cached_at=cached_at, now_ts=now_ts)


def _fetch_claude(
    http_json: Callable[..., dict[str, Any]],
    token: str,
    cached_at: str,
    now_ts: float,
) -> dict[str, Any]:
    cc_version = os.environ.get("CLAUDE_CODE_VERSION", "2.1.0")
    headers = {
        "Authorization": f"Bearer {token}",
        "anthropic-beta": "oauth-2025-04-20",
        "User-Agent": f"claude-code/{cc_version}",
        "Accept": "application/json",
    }
    payload = http_json("GET", "https://api.anthropic.com/api/oauth/usage", headers)
    return parse_claude_payload(payload, cached_at=cached_at, now_ts=now_ts)


def _fetch_gemini(
    http_json: Callable[..., dict[str, Any]],
    token: str,
    cached_at: str,
    now_ts: float,
) -> dict[str, Any]:
    headers = {
        "Authorization": f"Bearer {token}",
        "Accept": "application/json",
        "Content-Type": "application/json",
        "User-Agent": f"hermes-subscription-usage/{VERSION}",
    }
    project_id: Optional[str] = None
    tier_name: Optional[str] = None
    try:
        assist = http_json(
            "POST",
            "https://cloudcode-pa.googleapis.com/v1internal:loadCodeAssist",
            headers,
            body={"metadata": {"ideType": "GEMINI_CLI", "platform": "PLATFORM_UNSPECIFIED", "pluginType": "GEMINI"}},
        )
        if isinstance(assist, dict):
            proj = assist.get("cloudaicompanionProject")
            if isinstance(proj, str) and proj.strip():
                project_id = proj.strip()
            tier = assist.get("currentTier")
            if isinstance(tier, dict):
                tier_name = tier.get("name") or tier.get("id")
    except HttpError:
        pass

    quota_body = {"project": project_id} if project_id else {}
    try:
        quota = http_json(
            "POST",
            "https://cloudcode-pa.googleapis.com/v1internal:retrieveUserQuota",
            headers,
            body=quota_body,
        )
    except HttpError as exc:
        if exc.status in (404, 501):
            quota = http_json(
                "POST",
                "https://daily-cloudcode-pa.googleapis.com/v1internal:retrieveUserQuotaSummary",
                headers,
                body=quota_body,
            )
        else:
            raise
    return parse_gemini_payload(quota, tier_name=tier_name, cached_at=cached_at, now_ts=now_ts)


def _canonical_provider(name: Optional[str]) -> Optional[str]:
    if not name:
        return None
    low = name.strip().lower()
    for pid, meta in PROVIDER_META.items():
        if low == pid or low in meta["aliases"]:
            return pid
    return None


def get_subscription_usage(
    *,
    provider: Optional[str] = None,
    force_refresh: bool = False,
    cache_path: Optional[Path] = None,
    home: Optional[Path] = None,
    http_json: Callable[..., dict[str, Any]] = _default_http_json,
    now_fn: Callable[[], float] = time.time,
) -> dict[str, Any]:
    """Query and normalize subscription usage across configured providers."""
    now_ts = float(now_fn())
    now_iso = _iso_from_ts(now_ts)
    cpath = cache_path if cache_path is not None else _default_cache_file()
    cache = _read_cache(cpath)
    cache_dirty = False

    if provider:
        target = _canonical_provider(provider)
        targets = (target,) if target else ()
    else:
        targets = PROVIDER_ORDER

    providers_out: list[dict[str, Any]] = []
    omitted_out: list[dict[str, str]] = []

    resolvers: dict[str, Callable[[], Any]] = {
        "openai-codex": lambda: _resolve_codex_credentials(home=home),
        "claude-code": lambda: _resolve_claude_credentials(home=home),
        "google-ai-ultra": lambda: _resolve_gemini_credentials(home=home),
    }
    fetchers: dict[str, Callable[..., dict[str, Any]]] = {
        "openai-codex": _fetch_codex,
        "claude-code": _fetch_claude,
        "google-ai-ultra": _fetch_gemini,
    }

    for pid in targets:
        creds = resolvers[pid]()
        if not creds:
            omitted_out.append({"id": pid, "reason": "missing_credentials"})
            continue

        cached_rec = cache.get(pid) if isinstance(cache.get(pid), dict) else None
        ttl = _ttl_for(pid)
        if (
            not force_refresh
            and cached_rec is not None
            and isinstance(cached_rec.get("stored_at"), (int, float))
            and (now_ts - float(cached_rec["stored_at"])) < ttl
            and isinstance(cached_rec.get("entry"), dict)
        ):
            entry = dict(cached_rec["entry"])
            entry["stale"] = False
            providers_out.append(entry)
            continue

        try:
            entry = fetchers[pid](http_json, creds, now_iso, now_ts)
            cache[pid] = {"stored_at": now_ts, "entry": entry}
            cache_dirty = True
            providers_out.append(entry)
        except HttpError as exc:
            if cached_rec is not None and isinstance(cached_rec.get("entry"), dict):
                stale_entry = dict(cached_rec["entry"])
                stale_entry["stale"] = True
                stale_entry["stale_reason"] = "rate_limited" if exc.status == 429 else f"http_{exc.status}"
                providers_out.append(stale_entry)
            else:
                reason = "rate_limited" if exc.status == 429 else f"http_{exc.status}" if exc.status else "fetch_error"
                omitted_out.append({"id": pid, "reason": reason})

    if cache_dirty:
        _write_cache(cpath, cache)

    return {
        "schema_version": SCHEMA_VERSION,
        "fetched_at": now_iso,
        "providers": providers_out,
        "omitted": omitted_out,
    }
