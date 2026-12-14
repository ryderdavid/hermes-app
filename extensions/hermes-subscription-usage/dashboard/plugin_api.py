"""Dashboard/Gateway REST API for subscription-usage.

Mounted by Hermes at /api/plugins/subscription-usage/ so clients such as
hermes-app can fetch the cached normalized subscription usage snapshot.
"""
from __future__ import annotations

import hashlib
import importlib.util
from pathlib import Path
import sys
from typing import Optional

_PLUGIN_ROOT = Path(__file__).resolve().parent.parent
_USAGE_MODULE = "_hermes_subscription_usage_core_" + hashlib.sha256(
    str(_PLUGIN_ROOT / "usage.py").encode("utf-8")
).hexdigest()[:16]
VERSION = "0.1.0"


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


try:
    from fastapi import APIRouter
    router = APIRouter()
except ImportError:
    router = None


def health_view():
    return {"ok": True, "plugin": "subscription-usage", "version": VERSION}


def usage_view(provider: Optional[str] = None, force_refresh: bool = False):
    return _usage().get_subscription_usage(
        provider=provider if isinstance(provider, str) and provider.strip() else None,
        force_refresh=bool(force_refresh),
    )


if router is not None:
    @router.get("/health")
    async def health():
        return health_view()

    @router.get("/usage")
    async def get_usage(provider: Optional[str] = None, force_refresh: bool = False):
        return usage_view(provider=provider, force_refresh=force_refresh)
