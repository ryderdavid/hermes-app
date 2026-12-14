import importlib.util
import json
import os
from pathlib import Path
import tempfile
import unittest
from unittest import mock

PLUGIN_ROOT = Path(__file__).resolve().parent.parent


def _load_module(name: str, path: Path):
    spec = importlib.util.spec_from_file_location(name, path)
    assert spec is not None and spec.loader is not None
    mod = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(mod)
    return mod


plugin_mod = _load_module("subscription_usage_plugin", PLUGIN_ROOT / "__init__.py")
usage_mod = _load_module("subscription_usage_core", PLUGIN_ROOT / "usage.py")
api_mod = _load_module("subscription_usage_api", PLUGIN_ROOT / "dashboard" / "plugin_api.py")


class FakeCtx:
    def __init__(self):
        self.tools = []

    def register_tool(self, **kwargs):
        self.tools.append(kwargs)


class TestSubscriptionUsage(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.home = Path(self.tmp.name) / "home"
        self.home.mkdir()
        self.cache_path = Path(self.tmp.name) / "cache.json"

    def tearDown(self):
        self.tmp.cleanup()

    def _write_creds(self, *, codex=False, claude=False, gemini=False):
        if codex:
            p = self.home / ".codex" / "auth.json"
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_text(
                json.dumps({"tokens": {"access_token": "SECRET_CODEX_TOK", "account_id": "acct_SECRET_123"}}),
                encoding="utf-8",
            )
        if claude:
            p = self.home / ".claude" / ".credentials.json"
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_text(
                json.dumps({"claudeAiOauth": {"accessToken": "SECRET_CLAUDE_TOK"}}),
                encoding="utf-8",
            )
        if gemini:
            p = self.home / ".gemini" / "oauth_creds.json"
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_text(
                json.dumps({"access_token": "SECRET_GEMINI_TOK"}),
                encoding="utf-8",
            )

    def test_threshold_classifications(self):
        self.assertEqual(usage_mod.classify_status(0.0), "healthy")
        self.assertEqual(usage_mod.classify_status(74.9), "healthy")
        self.assertEqual(usage_mod.classify_status(75.0), "watch")
        self.assertEqual(usage_mod.classify_status(89.9), "watch")
        self.assertEqual(usage_mod.classify_status(90.0), "near_cap")
        self.assertEqual(usage_mod.classify_status(99.9), "near_cap")
        self.assertEqual(usage_mod.classify_status(100.0), "exhausted")

    def test_all_providers_normalized_and_no_secrets_leaked(self):
        self._write_creds(codex=True, claude=True, gemini=True)
        seen_headers = {}

        def fake_http(method, url, headers, body=None, timeout=12.0):
            seen_headers[url] = dict(headers)
            if "chatgpt.com/backend-api/wham/usage" in url:
                return {
                    "plan_type": "pro",
                    "rate_limit": {
                        "primary_window": {"used_percent": 32.0, "reset_at": 1797280000},
                        "secondary_window": {"used_percent": 80.0, "reset_at": 1797600000},
                    },
                }
            if "api.anthropic.com/api/oauth/usage" in url:
                return {
                    "five_hour": {"utilization": 94.0, "resets_at": "2026-12-14T20:00:00Z"},
                    "seven_day": {"utilization": 45.0, "resets_at": "2026-12-20T00:00:00Z"},
                }
            if "v1internal:loadCodeAssist" in url:
                return {
                    "cloudaicompanionProject": "proj-ultra-1",
                    "currentTier": {"id": "ultra", "name": "Google AI Ultra"},
                }
            if "v1internal:retrieveUserQuota" in url:
                return {
                    "buckets": [
                        {"modelId": "gemini-pro", "remainingFraction": 0.0, "resetTime": "2026-12-14T21:00:00Z"},
                        {"modelId": "gemini-flash", "remainingFraction": 0.85, "resetTime": "2026-12-14T22:00:00Z"},
                    ]
                }
            raise AssertionError(f"Unexpected URL: {url}")

        with mock.patch.dict(os.environ, {}, clear=False):
            for k in ("CODEX_OAUTH_TOKEN", "OPENAI_CODEX_ACCESS_TOKEN", "CLAUDE_CODE_OAUTH_TOKEN", "GOOGLE_AI_ULTRA_OAUTH_TOKEN", "GEMINI_OAUTH_TOKEN"):
                os.environ.pop(k, None)
            snap = usage_mod.get_subscription_usage(
                cache_path=self.cache_path,
                home=self.home,
                http_json=fake_http,
                now_fn=lambda: 1797274200.0,
            )

        self.assertEqual(snap["schema_version"], 1)
        self.assertEqual(snap["omitted"], [])
        by_id = {p["id"]: p for p in snap["providers"]}
        self.assertEqual(set(by_id.keys()), {"openai-codex", "claude-code", "google-ai-ultra"})

        # Codex: weekly (80%, watch) is tighter than 5h (32%, healthy)
        codex = by_id["openai-codex"]
        self.assertEqual(codex["plan"], "pro")
        self.assertEqual(codex["tightest_window"], "weekly")
        self.assertEqual(codex["status"], "watch")
        self.assertEqual(codex["remaining_percent"], 20.0)
        self.assertFalse(codex["stale"])
        self.assertEqual(seen_headers["https://chatgpt.com/backend-api/wham/usage"]["ChatGPT-Account-Id"], "acct_SECRET_123")

        # Claude: 5h (94%, near_cap) is tighter than weekly (45%)
        claude = by_id["claude-code"]
        self.assertEqual(claude["tightest_window"], "five_hour")
        self.assertEqual(claude["status"], "near_cap")
        self.assertEqual(claude["remaining_percent"], 6.0)
        self.assertEqual(seen_headers["https://api.anthropic.com/api/oauth/usage"]["anthropic-beta"], "oauth-2025-04-20")
        self.assertTrue(seen_headers["https://api.anthropic.com/api/oauth/usage"]["User-Agent"].startswith("claude-code/"))

        # Gemini: tightest bucket has 0.0 remaining -> exhausted
        gemini = by_id["google-ai-ultra"]
        self.assertEqual(gemini["plan"], "Google AI Ultra")
        self.assertEqual(gemini["status"], "exhausted")
        self.assertEqual(gemini["remaining_percent"], 0.0)

        # Ensure no secret leaked into JSON output or cache file
        dumped = json.dumps(snap)
        cache_text = self.cache_path.read_text(encoding="utf-8")
        for secret in ("SECRET_CODEX_TOK", "acct_SECRET_123", "SECRET_CLAUDE_TOK", "SECRET_GEMINI_TOK"):
            self.assertNotIn(secret, dumped)
            self.assertNotIn(secret, cache_text)

    def test_claude_cache_hit_and_429_fallback(self):
        self._write_creds(claude=True)
        calls = {"count": 0}

        def http_ok(method, url, headers, body=None, timeout=12.0):
            calls["count"] += 1
            return {
                "five_hour": {"utilization": 40.0, "resets_at": "2026-12-14T20:00:00Z"},
                "seven_day": {"utilization": 25.0, "resets_at": "2026-12-20T00:00:00Z"},
            }

        t0 = 1797274200.0
        snap1 = usage_mod.get_subscription_usage(
            provider="claude-code",
            cache_path=self.cache_path,
            home=self.home,
            http_json=http_ok,
            now_fn=lambda: t0,
        )
        self.assertEqual(calls["count"], 1)
        self.assertFalse(snap1["providers"][0]["stale"])
        first_cached_at = snap1["providers"][0]["cached_at"]

        # Within 10-minute TTL -> served from cache without HTTP call
        snap2 = usage_mod.get_subscription_usage(
            provider="claude-code",
            cache_path=self.cache_path,
            home=self.home,
            http_json=http_ok,
            now_fn=lambda: t0 + 120.0,
        )
        self.assertEqual(calls["count"], 1)
        self.assertFalse(snap2["providers"][0]["stale"])
        self.assertEqual(snap2["providers"][0]["cached_at"], first_cached_at)

        # After TTL expires, upstream returns HTTP 429 -> falls back to cached snapshot with stale=True
        def http_429(method, url, headers, body=None, timeout=12.0):
            raise usage_mod.HttpError(429, "Too Many Requests")

        snap3 = usage_mod.get_subscription_usage(
            provider="claude-code",
            cache_path=self.cache_path,
            home=self.home,
            http_json=http_429,
            now_fn=lambda: t0 + 900.0,
        )
        self.assertEqual(len(snap3["providers"]), 1)
        entry = snap3["providers"][0]
        self.assertTrue(entry["stale"])
        self.assertEqual(entry["stale_reason"], "rate_limited")
        self.assertEqual(entry["cached_at"], first_cached_at)
        self.assertEqual(entry["remaining_percent"], 60.0)

    def test_missing_credentials_gracefully_omitted(self):
        with mock.patch.dict(os.environ, {}, clear=False):
            for k in ("CODEX_OAUTH_TOKEN", "OPENAI_CODEX_ACCESS_TOKEN", "CLAUDE_CODE_OAUTH_TOKEN", "GOOGLE_AI_ULTRA_OAUTH_TOKEN", "GEMINI_OAUTH_TOKEN"):
                os.environ.pop(k, None)
            snap = usage_mod.get_subscription_usage(
                cache_path=self.cache_path,
                home=self.home,
                now_fn=lambda: 1797274200.0,
            )
        self.assertEqual(snap["providers"], [])
        self.assertEqual(len(snap["omitted"]), 3)
        self.assertTrue(all(o["reason"] == "missing_credentials" for o in snap["omitted"]))

    def test_plugin_register_and_handler_and_api_views(self):
        ctx = FakeCtx()
        plugin_mod.register(ctx)
        self.assertEqual(len(ctx.tools), 1)
        self.assertEqual(ctx.tools[0]["name"], "subscription_usage")
        self.assertEqual(ctx.tools[0]["toolset"], "subscription-usage")

        with mock.patch.object(plugin_mod._usage(), "get_subscription_usage", return_value={"schema_version": 1, "providers": [], "omitted": []}):
            raw = plugin_mod.handle_subscription_usage({})
            parsed = json.loads(raw)
            self.assertEqual(parsed["schema_version"], 1)

        health = api_mod.health_view()
        self.assertTrue(health["ok"])
        self.assertEqual(health["plugin"], "subscription-usage")

        with mock.patch.object(api_mod._usage(), "get_subscription_usage", return_value={"schema_version": 1, "providers": [], "omitted": []}):
            res = api_mod.usage_view()
            self.assertEqual(res["schema_version"], 1)


if __name__ == "__main__":
    unittest.main()
