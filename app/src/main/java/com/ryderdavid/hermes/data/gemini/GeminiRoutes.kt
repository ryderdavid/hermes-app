package com.ryderdavid.hermes.data.gemini

import com.ryderdavid.hermes.core.json.arrAt
import com.ryderdavid.hermes.core.json.obj
import com.ryderdavid.hermes.core.json.objAt
import com.ryderdavid.hermes.core.network.DashboardApi
import com.ryderdavid.hermes.core.network.HttpException
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull

/*
 * Gemini chat routes (openspec gemini-chat-routes): Antigravity on the
 * subscription and the metered Gemini API. Ported from
 * lib/core/models/gemini_routes.dart. Nothing here ever carries the key,
 * only its 1Password reference.
 */

enum class RouteLabel(val label: String) {
    Subscription("Subscription"), Metered("Metered"), Experimental("Experimental");

    companion object {
        fun parse(raw: JsonElement?): RouteLabel? = when ((raw as? JsonPrimitive)?.content?.trim()) {
            "subscription" -> Subscription
            "metered" -> Metered
            "experimental" -> Experimental
            else -> null
        }

        fun parseAll(raw: JsonElement?): List<RouteLabel> = (raw as? kotlinx.serialization.json.JsonArray)?.mapNotNull(::parse).orEmpty()
    }
}

enum class GeminiAtLimit(val wire: String) { Stop("stop"), Fallback("fallback") }

enum class GeminiKeyState {
    Works, Refused, Unreachable, Unknown;

    companion object {
        fun parse(raw: JsonElement?): GeminiKeyState = when ((raw as? JsonPrimitive)?.content) {
            "works" -> Works
            "refused" -> Refused
            "unreachable" -> Unreachable
            else -> Unknown
        }
    }
}

data class GeminiAllow(val chat: Boolean = true, val delegation: Boolean = false, val background: Boolean = false)

data class GeminiBudget(
    val spentUsd: Double,
    val monthlyUsd: Double,
    val stopped: Boolean = false,
    val warning: Boolean = false,
    val calls: Long = 0,
    val inputTokens: Long = 0,
    val cachedTokens: Long = 0,
    val outputTokens: Long = 0,
    val thinkingTokens: Long = 0,
    val atLimit: GeminiAtLimit = GeminiAtLimit.Stop,
    val fallbackProvider: String = "",
    val fallbackModel: String = "",
) {
    val fraction: Double get() = if (monthlyUsd <= 0) 1.0 else (spentUsd / monthlyUsd).coerceIn(0.0, 1.0)
    val totalTokens: Long get() = inputTokens + cachedTokens + outputTokens + thinkingTokens

    /** Which colour role the meter uses: primary, tertiary from 80 %, error once reached. */
    val level: BudgetLevel get() = when {
        stopped -> BudgetLevel.Reached
        warning -> BudgetLevel.Warning
        else -> BudgetLevel.Normal
    }
}

enum class BudgetLevel { Normal, Warning, Reached }

data class AntigravityRoute(
    val labels: List<RouteLabel> = listOf(RouteLabel.Subscription, RouteLabel.Experimental),
    val found: Boolean = false,
    val version: String? = null,
    val error: String? = null,
    /** null until the gateway has checked. */
    val signedIn: Boolean? = null,
    val models: List<String> = emptyList(),
    val defaultModel: String = "",
    val idleTimeoutSeconds: Int = 1800,
)

data class GeminiApiRoute(
    val labels: List<RouteLabel> = listOf(RouteLabel.Metered),
    val enabled: Boolean = false,
    val available: Boolean = false,
    val unavailableReason: String? = null,
    val keyRefSet: Boolean = false,
    val keyRef: String = "",
    val keyState: GeminiKeyState = GeminiKeyState.Unknown,
    val models: List<String> = emptyList(),
    val listedModels: List<String>? = null,
    val defaultModel: String = "",
    val allow: GeminiAllow = GeminiAllow(),
    val budget: GeminiBudget? = null,
)

/** One model the Google AI Ultra plan offers, with the thinking levels it accepts. */
data class UltraModel(val id: String, val label: String, val thinkingLevels: List<String> = emptyList(), val defaultLevel: String = "")

/**
 * Gemini on the person's Google AI Ultra plan (provider `google-ai-ultra`). Null on a gateway
 * that does not report it. [unavailableReason] is `off` (the owner has not turned it on) or
 * `not_installed`. Times are the gateway's own text (ISO or epoch seconds).
 */
data class GoogleAiUltraRoute(
    val labels: List<RouteLabel> = listOf(RouteLabel.Subscription),
    val installed: Boolean = false,
    val signedIn: Boolean = false,
    val email: String? = null,
    val expiresAt: String? = null,
    val defaultModel: String = "",
    val models: List<UltraModel> = emptyList(),
    val pausedUntil: String? = null,
    val pauseReason: String? = null,
    val pilotEnds: String? = null,
    val unavailableReason: String? = null,
) {
    val off get() = unavailableReason == "off"
}

/** A Google sign-in the gateway has started: open [authUrl]; the redirect lands on 127.0.0.1:[port]. */
data class UltraSignIn(val authUrl: String, val port: Int, val state: String)

data class GeminiRoutes(val antigravity: AntigravityRoute, val geminiApi: GeminiApiRoute, val ultra: GoogleAiUltraRoute? = null)

data class GeminiKeyTestResult(val ok: Boolean, val state: GeminiKeyState, val message: String)

/** A change the gateway refused, with its own reason. */
class GeminiRoutesError(message: String) : Exception(message)

interface GeminiRoutesSource {
    suspend fun getRoutes(): GeminiRoutes
    /** Applies [changes] (a `gemini.routes.set` body) and returns both routes as stored. */
    suspend fun setRoutes(changes: JsonObject): GeminiRoutes
    suspend fun testKey(): GeminiKeyTestResult
    suspend fun ultraSignInStart(): UltraSignIn = throw GeminiRoutesError("This gateway has no Google AI Ultra sign-in.")
    /** Hands the gateway the address Google redirected to; returns the routes as they now stand. */
    suspend fun ultraSignInComplete(callbackUrl: String): GeminiRoutes = throw GeminiRoutesError("This gateway has no Google AI Ultra sign-in.")
    suspend fun ultraSignOut(revoke: Boolean): GeminiRoutes = throw GeminiRoutesError("This gateway has no Google AI Ultra sign-in.")
}

/** The dashboard mirror of the `gemini.*` methods. */
class DashboardGeminiRoutesSource(private val dashboard: DashboardApi) : GeminiRoutesSource {
    override suspend fun getRoutes() = GeminiRoutesParser.routes(dashboard.request("GET", "gemini/routes"))

    override suspend fun setRoutes(changes: JsonObject): GeminiRoutes = try {
        GeminiRoutesParser.routes(dashboard.request("PUT", "gemini/routes", body = changes))
    } catch (e: HttpException) {
        throw GeminiRoutesError(e.message ?: "HTTP ${e.code}")
    }

    override suspend fun testKey() = GeminiRoutesParser.keyTest(dashboard.request("POST", "gemini/key/test"))

    private suspend fun <T> ultra(block: suspend () -> T): T = try {
        block()
    } catch (e: HttpException) {
        throw GeminiRoutesError(e.message ?: "HTTP ${e.code}")
    }

    override suspend fun ultraSignInStart() = ultra { GeminiRoutesParser.signIn(dashboard.request("POST", "gemini/ultra/signin/start")) }

    override suspend fun ultraSignInComplete(callbackUrl: String) = ultra {
        GeminiRoutesParser.routes(
            dashboard.request("POST", "gemini/ultra/signin/complete", body = JsonObject(mapOf("callback_url" to JsonPrimitive(callbackUrl)))),
        )
    }

    override suspend fun ultraSignOut(revoke: Boolean) = ultra {
        GeminiRoutesParser.routes(dashboard.request("POST", "gemini/ultra/signout", body = JsonObject(mapOf("revoke" to JsonPrimitive(revoke)))))
    }
}

object GeminiRoutesParser {
    private fun JsonObject.bool(key: String): Boolean? = (this[key] as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull
    private fun JsonObject.num(key: String): Double? = (this[key] as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull
    private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content
    private fun JsonObject.strings(key: String): List<String> =
        arrAt(key)?.mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p !is JsonNull }?.content?.trim()?.takeIf(String::isNotEmpty) }.orEmpty()

    fun routes(json: JsonElement): GeminiRoutes {
        val o = json.obj ?: JsonObject(emptyMap())
        return GeminiRoutes(antigravity(o.objAt("antigravity")), geminiApi(o.objAt("gemini_api")), ultra(o.objAt("google_ai_ultra")))
    }

    fun ultra(raw: JsonObject?): GoogleAiUltraRoute? {
        val m = raw ?: return null
        return GoogleAiUltraRoute(
            labels = RouteLabel.parseAll(m["labels"]).ifEmpty { listOf(RouteLabel.Subscription) },
            installed = m.bool("installed") == true,
            signedIn = m.bool("signed_in") == true,
            email = m.text("email")?.takeIf { it.isNotBlank() },
            expiresAt = m.text("expires_at")?.takeIf { it.isNotBlank() },
            defaultModel = m.text("default_model").orEmpty(),
            models = m.arrAt("models").orEmpty().mapNotNull { e ->
                val mo = e.obj ?: return@mapNotNull null
                val id = mo.text("id")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                UltraModel(id, mo.text("label")?.takeIf { it.isNotBlank() } ?: id, mo.strings("thinking_levels"), mo.text("default_level").orEmpty())
            },
            pausedUntil = m.text("paused_until")?.takeIf { it.isNotBlank() },
            pauseReason = m.text("pause_reason")?.takeIf { it.isNotBlank() },
            pilotEnds = m.text("pilot_ends")?.takeIf { it.isNotBlank() },
            unavailableReason = m.text("unavailable_reason")?.takeIf { it.isNotBlank() },
        )
    }

    fun signIn(json: JsonElement): UltraSignIn {
        val o = json.obj ?: JsonObject(emptyMap())
        val url = o.text("auth_url")?.takeIf { it.startsWith("https://") } ?: throw GeminiRoutesError("The gateway did not return a sign-in address.")
        return UltraSignIn(url, o.num("port")?.toInt() ?: 0, o.text("state").orEmpty())
    }

    fun antigravity(raw: JsonObject?): AntigravityRoute {
        val m = raw ?: JsonObject(emptyMap())
        val labels = RouteLabel.parseAll(m["labels"])
        return AntigravityRoute(
            labels = labels.ifEmpty { listOf(RouteLabel.Subscription, RouteLabel.Experimental) },
            found = m.bool("found") == true,
            version = m.text("version"),
            error = m.text("error"),
            signedIn = m.bool("signed_in"),
            models = m.strings("models"),
            defaultModel = m.text("default_model").orEmpty(),
            idleTimeoutSeconds = m.num("idle_timeout_seconds")?.toInt() ?: 1800,
        )
    }

    fun geminiApi(raw: JsonObject?): GeminiApiRoute {
        val m = raw ?: JsonObject(emptyMap())
        val labels = RouteLabel.parseAll(m["labels"])
        val allow = m.objAt("allow") ?: JsonObject(emptyMap())
        return GeminiApiRoute(
            labels = labels.ifEmpty { listOf(RouteLabel.Metered) },
            enabled = m.bool("enabled") == true,
            available = m.bool("available") == true,
            unavailableReason = m.text("unavailable_reason"),
            keyRefSet = m.bool("key_ref_set") == true,
            keyRef = m.text("key_ref").orEmpty(),
            keyState = GeminiKeyState.parse(m["key_state"]),
            models = m.strings("models"),
            listedModels = if (m.arrAt("listed_models") != null) m.strings("listed_models") else null,
            defaultModel = m.text("default_model").orEmpty(),
            allow = GeminiAllow(
                chat = allow.bool("chat") ?: true,
                delegation = allow.bool("delegation") == true,
                background = allow.bool("background") == true,
            ),
            budget = budget(m.objAt("budget")),
        )
    }

    fun budget(raw: JsonObject?): GeminiBudget? {
        val m = raw ?: return null
        val spent = m.num("spent_usd") ?: return null
        val monthly = m.num("monthly_usd") ?: return null
        val fraction = if (monthly <= 0) 1.0 else spent / monthly
        return GeminiBudget(
            spentUsd = spent,
            monthlyUsd = monthly,
            // The gateway's own verdicts win; derived from the numbers otherwise.
            stopped = m.bool("stopped") ?: (spent >= monthly),
            warning = m.bool("warning") ?: (fraction >= 0.8),
            calls = m.num("calls")?.toLong() ?: 0,
            inputTokens = m.num("input_tokens")?.toLong() ?: 0,
            cachedTokens = m.num("cached_tokens")?.toLong() ?: 0,
            outputTokens = m.num("output_tokens")?.toLong() ?: 0,
            thinkingTokens = m.num("thinking_tokens")?.toLong() ?: 0,
            atLimit = if (m.text("at_limit") == "fallback") GeminiAtLimit.Fallback else GeminiAtLimit.Stop,
            fallbackProvider = m.text("fallback_provider").orEmpty(),
            fallbackModel = m.text("fallback_model").orEmpty(),
        )
    }

    fun keyTest(json: JsonElement): GeminiKeyTestResult {
        val o = json.obj ?: JsonObject(emptyMap())
        return GeminiKeyTestResult(o.bool("ok") == true, GeminiKeyState.parse(o["state"]), o.text("message").orEmpty())
    }
}

/**
 * Shows a gateway time (ISO date or date-time, or epoch seconds) in the phone's own format;
 * the raw text when it is neither.
 */
fun friendlyGatewayTime(raw: String, zone: java.time.ZoneId = java.time.ZoneId.systemDefault(), locale: java.util.Locale = java.util.Locale.getDefault()): String {
    val text = raw.trim()
    val day = java.time.format.DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.MEDIUM).withLocale(locale)
    val full = java.time.format.DateTimeFormatter.ofLocalizedDateTime(java.time.format.FormatStyle.MEDIUM, java.time.format.FormatStyle.SHORT).withLocale(locale)
    runCatching { return java.time.LocalDate.parse(text).format(day) }
    runCatching { return java.time.OffsetDateTime.parse(text).atZoneSameInstant(zone).format(full) }
    runCatching { return java.time.Instant.parse(text).atZone(zone).format(full) }
    text.toDoubleOrNull()?.takeIf { it > 1_000_000_000 }?.let {
        return java.time.Instant.ofEpochSecond(it.toLong()).atZone(zone).format(full)
    }
    return text
}

/** `op://vault/item/field` (or with a section): the only thing the key field accepts. */
fun isOnePasswordReference(value: String): Boolean {
    val v = value.trim()
    val parts = v.split('/')
    return v.startsWith("op://") && parts.size >= 5 && parts.drop(2).all { it.isNotEmpty() }
}

/** Parses a budget the person typed ("32", "32.50", "32,50"); null when not a non-negative number. */
fun parseBudget(text: String): Double? = text.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it >= 0 && it.isFinite() }
