"""Hermes plugin: subscription-usage.

Exposes the `subscription_usage` tool returning normalized quota usage for
ChatGPT (Codex), Claude Code, and Gemini Ultra without modifying stock Hermes.
"""
from __future__ import annotations

import hashlib
import importlib.util
import json
from pathlib import Path
import sys

_PLUGIN_ROOT = Path(__file__).resolve().parent
_USAGE_MODULE = "_hermes_subscription_usage_core_" + hashlib.sha256(
    str(_PLUGIN_ROOT / "usage.py").encode("utf-8")
).hexdigest()[:16]


def _usage():
    module = sys.modules.get(_USAGE_MODULE)
    if module is not None:
        return module
    spec = importlib.util.spec_from_file_location(_USAGE_MODULE, _PLUGIN_ROOT / "usage.py")
    if spec is None or spec.loader is None:
        raise ImportError(f"cannot load usage module from {_PLUGIN_ROOT}")
    module = importlib.util.module_from_spec(spec)
    sys.modules[_USAGE_MODULE] = module
    try:
        spec.loader.exec_module(module)
    except Exception:
        sys.modules.pop(_USAGE_MODULE, None)
        raise
    return module


def handle_subscription_usage(args, **kw):
    args = args if isinstance(args, dict) else {}
    provider = args.get("provider")
    force_refresh = bool(args.get("force_refresh", False))
    result = _usage().get_subscription_usage(
        provider=provider if isinstance(provider, str) and provider.strip() else None,
        force_refresh=force_refresh,
    )
    return json.dumps(result)


SCHEMA = {
    "description": (
        "Query normalized subscription limit usage (5-hour and weekly windows, "
        "remaining_percent, reset_at, plan/tier, cached_at, stale) for configured "
        "providers: ChatGPT/Codex, Claude Code, and Google AI Ultra (Gemini)."
    ),
    "parameters": {
        "type": "object",
        "properties": {
            "provider": {
                "type": "string",
                "description": "Optional provider filter: openai-codex, claude-code, or google-ai-ultra.",
            },
            "force_refresh": {
                "type": "boolean",
                "description": "Bypass cache TTL and re-query upstream (still falls back to cache on HTTP 429).",
            },
        },
        "required": [],
    },
}


def register(ctx):
    ctx.register_tool(
        name="subscription_usage",
        toolset="subscription-usage",
        schema=SCHEMA,
        handler=handle_subscription_usage,
        description=SCHEMA["description"],
    )
