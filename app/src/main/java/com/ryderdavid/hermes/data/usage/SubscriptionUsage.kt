package com.ryderdavid.hermes.data.usage

import com.ryderdavid.hermes.core.json.arrAt
import com.ryderdavid.hermes.core.json.bool
import com.ryderdavid.hermes.core.json.double
import com.ryderdavid.hermes.core.json.obj
import com.ryderdavid.hermes.core.json.objAt
import com.ryderdavid.hermes.core.json.str
import com.ryderdavid.hermes.core.network.DashboardApi
import com.ryderdavid.hermes.core.network.HttpException
import com.ryderdavid.hermes.data.kanban.DashboardRequester
import com.ryderdavid.hermes.data.kanban.requester
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonObject
import java.time.Instant
import kotlin.math.roundToInt

/** Usage threshold tier matching the host subscription-usage plugin. */
enum class UsageThreshold {
    Healthy,
    Watch,
    NearCap,
    Exhausted,
    ;

    val isNearOrAtCap: Boolean
        get() = this == NearCap || this == Exhausted

    companion object {
        fun fromUsedPercent(usedPercent: Double): UsageThreshold = when {
            usedPercent >= 100.0 -> Exhausted
            usedPercent >= 90.0 -> NearCap
            usedPercent >= 75.0 -> Watch
            else -> Healthy
        }

        fun fromStatusOrPercent(status: String?, usedPercent: Double): UsageThreshold = when (status?.lowercase()) {
            "exhausted" -> Exhausted
            "near_cap" -> NearCap
            "watch" -> Watch
            "healthy" -> Healthy
            else -> fromUsedPercent(usedPercent)
        }
    }
}

/** One normalized quota window (5-hour or weekly). */
data class UsageWindow(
    val key: String,
    val label: String,
    val usedPercent: Double,
    val remainingPercent: Double,
    val resetAtIso: String?,
    val status: UsageThreshold,
) {
    val progressFraction: Float
        get() = (usedPercent / 100.0).coerceIn(0.0, 1.0).toFloat()

    val remainingInt: Int
        get() = remainingPercent.roundToInt().coerceIn(0, 100)
}

/** Normalized subscription usage for one provider (e.g. Google AI Ultra, Claude Code, ChatGPT / Codex). */
data class ProviderUsage(
    val id: String,
    val name: String,
    val aliases: List<String> = emptyList(),
    val plan: String? = null,
    val status: UsageThreshold = UsageThreshold.Healthy,
    val cachedAtIso: String? = null,
    val stale: Boolean = false,
    val staleReason: String? = null,
    val fiveHour: UsageWindow? = null,
    val weekly: UsageWindow? = null,
    val tightestWindowKey: String? = null,
    val usedPercent: Double = 0.0,
    val remainingPercent: Double = 100.0,
    val resetAtIso: String? = null,
) {
    /** The tightest active window (highest usedPercent between 5-hour and weekly). */
    val tightestWindow: UsageWindow?
        get() {
            val candidates = listOfNotNull(fiveHour, weekly)
            if (candidates.isEmpty()) return null
            return candidates.maxByOrNull { it.usedPercent }
        }

    val effectiveUsedPercent: Double
        get() = tightestWindow?.usedPercent ?: usedPercent

    val effectiveRemainingPercent: Double
        get() = tightestWindow?.remainingPercent ?: remainingPercent

    val effectiveRemainingInt: Int
        get() = effectiveRemainingPercent.roundToInt().coerceIn(0, 100)

    val effectiveResetAtIso: String?
        get() = tightestWindow?.resetAtIso ?: resetAtIso

    val effectiveStatus: UsageThreshold
        get() = tightestWindow?.status ?: status

    val effectiveProgressFraction: Float
        get() = (effectiveUsedPercent / 100.0).coerceIn(0.0, 1.0).toFloat()

    val isNearOrAtCap: Boolean
        get() = effectiveStatus.isNearOrAtCap

    fun matchesProvider(providerSlug: String?): Boolean {
        val needle = providerSlug?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return false
        if (id.lowercase() == needle) return true
        if (name.lowercase() == needle) return true
        return aliases.any { it.lowercase() == needle }
    }
}

/** Top-level snapshot returned by `GET /api/plugins/subscription-usage/usage`. */
data class SubscriptionUsageSnapshot(
    val schemaVersion: Int,
    val providers: List<ProviderUsage>,
    val omitted: List<String> = emptyList(),
) {
    fun forProvider(providerSlug: String?): ProviderUsage? =
        providers.firstOrNull { it.matchesProvider(providerSlug) }

    companion object {
        fun parse(json: JsonObject): SubscriptionUsageSnapshot {
            val schemaVersion = json.double("schema_version")?.toInt() ?: 1
            val providers = json.arrAt("providers").orEmpty().mapNotNull { el ->
                val o = el.obj ?: return@mapNotNull null
                parseProvider(o)
            }
            val omitted = json.arrAt("omitted").orEmpty().mapNotNull { el ->
                el.obj?.str("id") ?: runCatching { el.toString().trim('"') }.getOrNull()
            }
            return SubscriptionUsageSnapshot(
                schemaVersion = schemaVersion,
                providers = providers,
                omitted = omitted,
            )
        }

        private fun parseProvider(o: JsonObject): ProviderUsage? {
            val id = o.str("id") ?: return null
            val name = o.str("name") ?: id
            val aliases = o.arrAt("aliases").orEmpty().mapNotNull { el ->
                runCatching { el.toString().trim('"') }.getOrNull()?.takeIf { it.isNotEmpty() }
            }
            val windowsObj = o.objAt("windows")
            val fiveHour = windowsObj?.objAt("five_hour")?.let { parseWindow("five_hour", "5-hour", it) }
            val weekly = windowsObj?.objAt("weekly")?.let { parseWindow("weekly", "Weekly", it) }
            val used = o.double("used_percent") ?: listOfNotNull(fiveHour, weekly).maxOfOrNull { it.usedPercent } ?: 0.0
            val remaining = o.double("remaining_percent") ?: (100.0 - used).coerceIn(0.0, 100.0)
            val status = UsageThreshold.fromStatusOrPercent(o.str("status"), used)
            return ProviderUsage(
                id = id,
                name = name,
                aliases = aliases,
                plan = o.str("plan"),
                status = status,
                cachedAtIso = o.str("cached_at"),
                stale = o.bool("stale") ?: false,
                staleReason = o.str("stale_reason"),
                fiveHour = fiveHour,
                weekly = weekly,
                tightestWindowKey = o.str("tightest_window"),
                usedPercent = used,
                remainingPercent = remaining,
                resetAtIso = o.str("reset_at"),
            )
        }

        private fun parseWindow(key: String, defaultLabel: String, o: JsonObject): UsageWindow? {
            val used = o.double("used_percent") ?: return null
            val remaining = o.double("remaining_percent") ?: (100.0 - used).coerceIn(0.0, 100.0)
            val label = o.str("label")?.takeIf { it.isNotBlank() } ?: defaultLabel
            val status = UsageThreshold.fromStatusOrPercent(o.str("status"), used)
            return UsageWindow(
                key = key,
                label = label,
                usedPercent = used,
                remainingPercent = remaining,
                resetAtIso = o.str("reset_at"),
                status = status,
            )
        }
    }
}

/** Formats a future ISO-8601 reset timestamp as a compact countdown (e.g. `42m`, `3h 15m`, `2d 4h`). */
fun formatResetCountdown(resetAtIso: String?, nowMillis: Long = System.currentTimeMillis()): String? {
    val raw = resetAtIso?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val resetMillis = runCatching { Instant.parse(raw).toEpochMilli() }.getOrNull() ?: return null
    val diffSeconds = (resetMillis - nowMillis) / 1000L
    if (diffSeconds <= 0L) return "now"
    val totalMinutes = (diffSeconds + 59L) / 60L
    if (totalMinutes < 60L) return "${totalMinutes}m"
    val totalHours = totalMinutes / 60L
    val remMinutes = totalMinutes % 60L
    if (totalHours < 24L) {
        return if (remMinutes == 0L) "${totalHours}h" else "${totalHours}h ${remMinutes}m"
    }
    val days = totalHours / 24L
    val remHours = totalHours % 24L
    return if (remHours == 0L) "${days}d" else "${days}d ${remHours}h"
}

/** Inline pill label shown only when near or at cap (>=90% used), e.g. `6% · 42m` or `0% · 42m`. */
fun formatPillCapLabel(usage: ProviderUsage, nowMillis: Long = System.currentTimeMillis()): String? {
    if (!usage.isNearOrAtCap) return null
    val pct = "${usage.effectiveRemainingInt}%"
    val countdown = formatResetCountdown(usage.effectiveResetAtIso, nowMillis)
    return if (countdown != null) "$pct · $countdown" else pct
}

/** Formats a past ISO-8601 `cached_at` timestamp as a subtle stale badge (e.g. `Cached 12m ago`). */
fun formatCachedAge(cachedAtIso: String?, nowMillis: Long = System.currentTimeMillis()): String? {
    val raw = cachedAtIso?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val cachedMillis = runCatching { Instant.parse(raw).toEpochMilli() }.getOrNull() ?: return null
    val ageSeconds = ((nowMillis - cachedMillis) / 1000L).coerceAtLeast(0L)
    val ageMinutes = ageSeconds / 60L
    return when {
        ageMinutes < 1L -> "Cached <1m ago"
        ageMinutes < 60L -> "Cached ${ageMinutes}m ago"
        else -> {
            val hours = ageMinutes / 60L
            "Cached ${hours}h ago"
        }
    }
}

/** Data source for subscription usage snapshots; tests pass a fake. */
interface SubscriptionUsageSource {
    suspend fun fetch(forceRefresh: Boolean = false): SubscriptionUsageSnapshot?
}

/**
 * REST client for `/api/plugins/subscription-usage/usage` on the dashboard origin.
 * Degrades gracefully (returns null) when the host does not expose the plugin (404) or is unreachable.
 */
class SubscriptionUsageClient(private val http: DashboardRequester) : SubscriptionUsageSource {
    constructor(dashboard: DashboardApi) : this(dashboard.requester())

    override suspend fun fetch(forceRefresh: Boolean): SubscriptionUsageSnapshot? = try {
        val query = if (forceRefresh) mapOf("force_refresh" to "true") else emptyMap()
        val obj = http.request("GET", "$BASE/usage", query, null).obj ?: return null
        SubscriptionUsageSnapshot.parse(obj)
    } catch (e: HttpException) {
        null
    } catch (e: Exception) {
        if (e is CancellationException) throw e
        null
    }

    companion object {
        const val BASE = "plugins/subscription-usage"
    }
}
