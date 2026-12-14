package com.ryderdavid.hermes.data.usage

import com.ryderdavid.hermes.core.network.HttpException
import com.ryderdavid.hermes.data.kanban.DashboardRequester
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class SubscriptionUsageTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `threshold classification matches boundaries`() {
        assertEquals(UsageThreshold.Healthy, UsageThreshold.fromUsedPercent(0.0))
        assertEquals(UsageThreshold.Healthy, UsageThreshold.fromUsedPercent(74.9))
        assertEquals(UsageThreshold.Watch, UsageThreshold.fromUsedPercent(75.0))
        assertEquals(UsageThreshold.Watch, UsageThreshold.fromUsedPercent(89.9))
        assertEquals(UsageThreshold.NearCap, UsageThreshold.fromUsedPercent(90.0))
        assertEquals(UsageThreshold.NearCap, UsageThreshold.fromUsedPercent(99.9))
        assertEquals(UsageThreshold.Exhausted, UsageThreshold.fromUsedPercent(100.0))
        assertFalse(UsageThreshold.Healthy.isNearOrAtCap)
        assertFalse(UsageThreshold.Watch.isNearOrAtCap)
        assertTrue(UsageThreshold.NearCap.isNearOrAtCap)
        assertTrue(UsageThreshold.Exhausted.isNearOrAtCap)
    }

    @Test
    fun `tightest window picks higher used percent between 5h and weekly`() {
        val fiveHour = UsageWindow("five_hour", "5-hour", 42.0, 58.0, "2026-12-14T15:00:00Z", UsageThreshold.Healthy)
        val weekly = UsageWindow("weekly", "Weekly", 84.0, 16.0, "2026-12-18T00:00:00Z", UsageThreshold.Watch)
        val provider = ProviderUsage(
            id = "claude-code",
            name = "Claude Code",
            aliases = listOf("claude", "anthropic", "claude-code"),
            fiveHour = fiveHour,
            weekly = weekly,
        )
        assertEquals("weekly", provider.tightestWindow?.key)
        assertEquals(84.0, provider.effectiveUsedPercent, 0.01)
        assertEquals(UsageThreshold.Watch, provider.effectiveStatus)
        assertFalse(provider.isNearOrAtCap)
    }

    @Test
    fun `pill cap label appears only when near or at cap`() {
        val now = Instant.parse("2026-12-14T12:00:00Z").toEpochMilli()
        val resetIn42m = "2026-12-14T12:42:00Z"

        val watch = ProviderUsage(
            id = "openai-codex",
            name = "ChatGPT / Codex",
            fiveHour = UsageWindow("five_hour", "5-hour", 82.0, 18.0, resetIn42m, UsageThreshold.Watch),
        )
        assertNull(formatPillCapLabel(watch, now))

        val nearCap = ProviderUsage(
            id = "claude-code",
            name = "Claude Code",
            fiveHour = UsageWindow("five_hour", "5-hour", 94.0, 6.0, resetIn42m, UsageThreshold.NearCap),
        )
        assertEquals("6% · 42m", formatPillCapLabel(nearCap, now))

        val exhausted = ProviderUsage(
            id = "claude-code",
            name = "Claude Code",
            fiveHour = UsageWindow("five_hour", "5-hour", 100.0, 0.0, resetIn42m, UsageThreshold.Exhausted),
        )
        assertEquals("0% · 42m", formatPillCapLabel(exhausted, now))
    }

    @Test
    fun `countdown and cached age formatting`() {
        val now = Instant.parse("2026-12-14T12:00:00Z").toEpochMilli()
        assertEquals("42m", formatResetCountdown("2026-12-14T12:42:00Z", now))
        assertEquals("3h 15m", formatResetCountdown("2026-12-14T15:15:00Z", now))
        assertEquals("2d 4h", formatResetCountdown("2026-12-16T16:00:00Z", now))
        assertEquals("now", formatResetCountdown("2026-12-14T11:55:00Z", now))
        assertNull(formatResetCountdown(null, now))

        assertEquals("Cached <1m ago", formatCachedAge("2026-12-14T11:59:30Z", now))
        assertEquals("Cached 14m ago", formatCachedAge("2026-12-14T11:46:00Z", now))
        assertEquals("Cached 2h ago", formatCachedAge("2026-12-14T09:50:00Z", now))
    }

    @Test
    fun `parses normalized plugin payload and hides pay-as-you-go providers`() {
        val payload = """
            {
              "schema_version": 1,
              "providers": [
                {
                  "id": "claude-code",
                  "name": "Claude Code",
                  "aliases": ["claude", "anthropic", "claude-code"],
                  "plan": "max",
                  "status": "near_cap",
                  "cached_at": "2026-12-14T11:45:00Z",
                  "stale": true,
                  "stale_reason": "HTTP 429",
                  "tightest_window": "five_hour",
                  "used_percent": 94.0,
                  "remaining_percent": 6.0,
                  "reset_at": "2026-12-14T12:42:00Z",
                  "windows": {
                    "five_hour": {
                      "label": "5-hour",
                      "used_percent": 94.0,
                      "remaining_percent": 6.0,
                      "reset_at": "2026-12-14T12:42:00Z",
                      "status": "near_cap"
                    },
                    "weekly": {
                      "label": "Weekly",
                      "used_percent": 52.0,
                      "remaining_percent": 48.0,
                      "reset_at": "2026-12-19T00:00:00Z",
                      "status": "healthy"
                    }
                  }
                }
              ],
              "omitted": []
            }
        """.trimIndent()
        val obj = json.parseToJsonElement(payload) as JsonObject
        val snap = SubscriptionUsageSnapshot.parse(obj)

        assertEquals(1, snap.schemaVersion)
        val claude = snap.forProvider("anthropic")
        assertNotNull(claude)
        assertTrue(claude!!.stale)
        assertEquals("HTTP 429", claude.staleReason)
        assertEquals(UsageThreshold.NearCap, claude.effectiveStatus)
        assertEquals(6, claude.effectiveRemainingInt)
        assertEquals(48, claude.weekly?.remainingInt)

        // Pay-as-you-go provider gets null -> no hairline / no quota cards.
        assertNull(snap.forProvider("openrouter"))
        assertNull(snap.forProvider(null))
    }

    @Test
    fun `client degrades gracefully on 404 or network error`() = runBlocking {
        val missing = SubscriptionUsageClient(
            DashboardRequester { _, _, _, _ -> throw HttpException(404, "Plugin not found") },
        )
        assertNull(missing.fetch())

        val broken = SubscriptionUsageClient(
            DashboardRequester { _, _, _, _ -> throw IllegalStateException("offline") },
        )
        assertNull(broken.fetch())
    }
}
