package com.ryderdavid.hermes.data.providers

import com.ryderdavid.hermes.core.json.arrAt
import com.ryderdavid.hermes.core.json.bool
import com.ryderdavid.hermes.core.json.obj
import com.ryderdavid.hermes.core.json.objAt
import com.ryderdavid.hermes.core.json.str
import com.ryderdavid.hermes.core.network.DashboardApi
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** A provider sign-in from the stock dashboard's `GET /api/providers/oauth` (its Accounts tab). */
data class ProviderAccount(
    val id: String,
    val name: String,
    /** `device_code`, `pkce` or `external` (signed in only from a terminal on the server). */
    val flow: String,
    val signedIn: Boolean,
    val detail: String?,
    val cliCommand: String?,
    val disconnectable: Boolean,
    val disconnectHint: String?,
) {
    val canSignInHere: Boolean get() = flow == "device_code" || flow == "pkce"
}

/** A provider API key from `GET /api/env` (never its value: only whether it is set and a preview). */
data class ProviderKey(
    val envVar: String,
    val label: String,
    val isSet: Boolean,
    val preview: String?,
    val url: String?,
)

/** What `POST /api/providers/oauth/{id}/start` returned: a device code to approve, or a page to open. */
data class SignInStart(
    val sessionId: String,
    val flow: String,
    val userCode: String?,
    val url: String?,
)

data class SignInPoll(val status: String, val message: String?)

/**
 * Provider sign-ins and API keys, through endpoints the installed (stock) Hermes dashboard
 * already serves: `/api/providers/oauth*` and `/api/env`. Hermes keeps the credentials; the
 * app never stores or reads a key's value.
 */
class ProviderAccountsClient(private val api: DashboardApi) {

    suspend fun accounts(): List<ProviderAccount> =
        api.request("GET", "providers/oauth").obj?.arrAt("providers").orEmpty().mapNotNull { e ->
            val o = e.obj ?: return@mapNotNull null
            val id = o.str("id") ?: return@mapNotNull null
            val status = o.objAt("status") ?: JsonObject(emptyMap())
            ProviderAccount(
                id = id,
                name = o.str("name") ?: id,
                flow = o.str("flow") ?: "external",
                signedIn = status.bool("logged_in") == true,
                detail = status.str("error", "account_email", "email", "source_label", "plan"),
                cliCommand = o.str("cli_command"),
                disconnectable = o.bool("disconnectable") == true,
                disconnectHint = o.str("disconnect_hint"),
            )
        }

    suspend fun start(providerId: String): SignInStart {
        val o = api.request("POST", "providers/oauth/$providerId/start").obj ?: error("Hermes returned no sign-in")
        return SignInStart(
            sessionId = o.str("session_id") ?: error("Hermes returned no sign-in session"),
            flow = o.str("flow") ?: "device_code",
            userCode = o.str("user_code"),
            url = o.str("verification_url", "auth_url"),
        )
    }

    /** Long-poll (up to [waitSeconds]) until the sign-in leaves `pending`. */
    suspend fun poll(providerId: String, sessionId: String, waitSeconds: Int = 8): SignInPoll {
        val o = api.request("GET", "providers/oauth/$providerId/poll/$sessionId", mapOf("wait" to waitSeconds)).obj
        return SignInPoll(o?.str("status") ?: "pending", o?.str("error_message"))
    }

    /** PKCE only: the code (or the whole redirect URL) the provider's page showed. */
    suspend fun submit(providerId: String, sessionId: String, code: String): SignInPoll {
        val o = api.request("POST", "providers/oauth/$providerId/submit", body = buildJsonObject {
            put("session_id", sessionId); put("code", code)
        }).obj
        return SignInPoll(o?.str("status") ?: if (o?.bool("ok") == true) "approved" else "error", o?.str("message"))
    }

    suspend fun cancel(sessionId: String) {
        runCatching { api.request("DELETE", "providers/oauth/sessions/$sessionId") }
    }

    suspend fun disconnect(providerId: String) {
        api.request("DELETE", "providers/oauth/$providerId")
    }

    /** Model-provider API keys (primary key per provider), set ones first. */
    suspend fun keys(): List<ProviderKey> {
        val env = api.request("GET", "env").obj ?: return emptyList()
        return env.mapNotNull { (name, value) ->
            val o = value.obj ?: return@mapNotNull null
            val provider = o.str("provider").orEmpty()
            val primary = o.bool("provider_primary") == true
            val wanted = name in ALWAYS_SHOWN || (provider.isNotEmpty() && primary && o.bool("advanced") != true)
            if (!wanted || o.bool("channel_managed") == true) return@mapNotNull null
            ProviderKey(
                envVar = name,
                label = o.str("provider_label")?.takeIf { it.isNotBlank() } ?: name,
                isSet = o.bool("is_set") == true,
                preview = o.str("redacted_value"),
                url = o.str("url"),
            )
        }.distinctBy { it.envVar }.sortedWith(compareBy({ !it.isSet }, { it.envVar !in ALWAYS_SHOWN }, { it.label.lowercase() }))
    }

    suspend fun saveKey(envVar: String, value: String) {
        api.request("PUT", "env", body = buildJsonObject {
            put("key", envVar); put("value", value.trim()); put("provider_setup", true)
        })
    }

    suspend fun removeKey(envVar: String) {
        api.request("DELETE", "env", body = buildJsonObject { put("key", envVar) })
    }

    companion object {
        val ALWAYS_SHOWN = setOf("ANTHROPIC_API_KEY", "OPENROUTER_API_KEY", "OPENAI_API_KEY", "GEMINI_API_KEY")
    }
}
