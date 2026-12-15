package com.ryderdavid.hermes.core.network

import com.ryderdavid.hermes.core.json.arrAt
import com.ryderdavid.hermes.core.json.asString
import com.ryderdavid.hermes.core.json.bool
import com.ryderdavid.hermes.core.json.double
import com.ryderdavid.hermes.core.json.listOrWrapped
import com.ryderdavid.hermes.core.json.obj
import com.ryderdavid.hermes.core.json.objAt
import com.ryderdavid.hermes.core.json.str
import com.ryderdavid.hermes.core.model.CronJob
import com.ryderdavid.hermes.core.model.CurrentModel
import com.ryderdavid.hermes.core.model.MemoryEntry
import com.ryderdavid.hermes.core.model.ModelOption
import com.ryderdavid.hermes.core.model.ModelProvider
import com.ryderdavid.hermes.core.model.ResolvedConnection
import com.ryderdavid.hermes.core.model.SearchHit
import com.ryderdavid.hermes.core.model.Session
import com.ryderdavid.hermes.core.model.Skill
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request

/**
 * The Hermes dashboard (default port 9119). Auth is one of: a proxy in
 * front adds it; a saved session token sent as `Authorization: Bearer` (stock
 * Hermes); username/password login for a session cookie; or the open
 * dashboard's page token. Logins are single-flight and reset on a 401; a
 * refused session token is final (signing in again cannot change it).
 */
class DashboardApi(private val resolved: ResolvedConnection, baseOverride: String? = null) {
    private val connection = resolved.connection
    private val base = baseOverride ?: connection.dashboardBaseUrl
    private val authLock = Mutex()
    @Volatile private var authHeader: Pair<String, String>? = null

    private val profile get() = connection.gatewayProfile?.takeIf { it.isNotBlank() }

    private val sessionToken = resolved.secrets.dashboardSessionToken?.trim()?.takeIf { it.isNotEmpty() }

    /** Sign-in is a saved session token: a 401 is final, so callers do not sign in again and retry. */
    val usesSessionToken: Boolean get() = sessionToken != null && !connection.dashboardProxied

    private suspend fun ensureAuth(): Pair<String, String>? = authLock.withLock {
        authHeader?.let { return it }
        if (connection.dashboardProxied) return null
        sessionToken?.let { token ->
            val bearer = "Authorization" to "Bearer $token"
            authHeader = bearer
            return bearer
        }
        val user = connection.dashboardUsername
        val password = resolved.secrets.dashboardPassword
        val header = if (!user.isNullOrBlank() && !password.isNullOrBlank()) {
            login(user, password)
        } else {
            pageToken()?.let { SESSION_TOKEN_HEADER to it }
        }
        authHeader = header
        header
    }

    private suspend fun login(user: String, password: String): Pair<String, String> {
        val body = buildJsonObject {
            put("provider", "basic"); put("username", user); put("password", password)
        }
        val response = Http.client.newCall(
            Request.Builder().url("$base/auth/password-login").json("POST", body).build(),
        ).await()
        response.use { r ->
            if (r.code == 401) throw HttpException(401, "Dashboard username or password is wrong.")
            if (!r.isSuccessful) throw HttpException(r.code, "Dashboard login failed (HTTP ${r.code})")
            // Send back every cookie the login set, as a browser would. The gateway's own Webapp needs
            // its sign-in binding cookie (hermes_webapp_signin_<gateway id>) beside the session cookie
            // and answers 401 without it. Cookies the login clears (an empty value) are left out.
            val cookies = r.headers("Set-Cookie")
                .map { it.substringBefore(';').trim() }
                .filter { it.substringAfter('=', "").isNotEmpty() }
            if (cookies.none { COOKIE.containsMatchIn(it) }) {
                throw HttpException(r.code, "Dashboard login returned no session cookie.")
            }
            return "Cookie" to cookies.joinToString("; ")
        }
    }

    /** Set once `GET /` answered 404: this server serves no dashboard page to read a token from. */
    @Volatile private var noTokenPage = false

    /**
     * The open dashboard's page token, read from its page (the fork's dashboard). Stock serves no
     * page at `/` (404): that is remembered, and the page is never asked for again on this server.
     */
    private suspend fun pageToken(): String? {
        if (noTokenPage) return null
        val response = Http.client.newCall(Request.Builder().url("$base/").get().build()).await()
        val html = response.use {
            if (it.code == 404) noTokenPage = true
            if (it.isSuccessful) it.body.string() else return null
        }
        return TOKEN.find(html)?.groupValues?.get(1)
    }

    suspend fun authHeaders(): Map<String, String> = ensureAuth()?.let { mapOf(it) } ?: emptyMap()

    /** Drops the cached sign-in so the next request signs in again (it was refused). */
    suspend fun forgetAuth() = authLock.withLock { authHeader = null }

    private suspend fun call(
        method: String,
        endpoint: String,
        query: Map<String, Any?> = emptyMap(),
        body: JsonElement? = null,
        scoped: Boolean = true,
        retried: Boolean = false,
    ): JsonElement = withContext(Dispatchers.IO) {
        val url = "$base/api/${endpoint.trimStart('/')}".toHttpUrl().newBuilder().apply {
            query.forEach { (k, v) -> if (v != null) addQueryParameter(k, v.toString()) }
            if (scoped) profile?.let { addQueryParameter("profile", it) }
        }.build()
        val builder = Request.Builder().url(url).header("Accept", "application/json").json(method, body)
        ensureAuth()?.let { (k, v) -> builder.header(k, v) }
        try {
            Http.client.newCall(builder.build()).await().jsonOrThrow()
        } catch (e: HttpException) {
            if (e.code == 401 && usesSessionToken) throw HttpException(401, TOKEN_REFUSED)
            if (e.code == 401 && !retried) {
                authLock.withLock { authHeader = null }
                call(method, endpoint, query, body, scoped, retried = true)
            } else {
                throw e
            }
        }
    }

    // Models
    suspend fun modelInfo(): CurrentModel {
        val o = call("GET", "model/info", scoped = false).obj ?: JsonObject(emptyMap())
        return CurrentModel(o.str("provider"), o.str("model"), o.str("reasoning_effort"))
    }

    suspend fun modelOptions(): List<ModelProvider> = parseModelOptions(call("GET", "model/options", scoped = false))

    suspend fun setDefaultModel(provider: String, model: String) {
        call("POST", "model/set", body = buildJsonObject {
            put("scope", "main"); put("provider", provider); put("model", model)
        }, scoped = false)
    }

    // Cron
    suspend fun cronJobs(): List<CronJob> = call("GET", "cron/jobs").listOrWrapped("data", "jobs").mapNotNull(::parseCron)

    suspend fun createCron(name: String, prompt: String, schedule: String) {
        call("POST", "cron/jobs", body = buildJsonObject {
            put("name", name); put("prompt", prompt); put("schedule", schedule); put("deliver", "local")
        })
    }

    suspend fun updateCron(id: String, name: String, prompt: String, schedule: String, noAgent: Boolean) {
        call("PUT", "cron/jobs/$id", body = buildJsonObject {
            putJsonObject("updates") {
                put("name", name); put("prompt", prompt); put("schedule", schedule); put("no_agent", noAgent)
            }
        })
    }

    suspend fun pauseCron(id: String) = call("POST", "cron/jobs/$id/pause")
    suspend fun resumeCron(id: String) = call("POST", "cron/jobs/$id/resume")
    suspend fun triggerCron(id: String) = call("POST", "cron/jobs/$id/trigger")
    suspend fun deleteCron(id: String) = call("DELETE", "cron/jobs/$id")

    suspend fun cronRuns(id: String): List<Session> =
        call("GET", "cron/jobs/$id/runs", mapOf("limit" to 20)).listOrWrapped("runs", "data").mapNotNull(Session::parse)

    // Skills & memory
    suspend fun skills(): List<Skill> = call("GET", "skills", scoped = false).listOrWrapped("skills", "data").mapNotNull { o ->
        val name = o.str("name") ?: return@mapNotNull null
        Skill(name, o.bool("enabled") ?: true, o.str("description"))
    }

    suspend fun memory(): List<MemoryEntry> {
        val primary = runCatching { call("GET", "memory", scoped = false) }.getOrNull()
        val list = primary?.let { parseMemory(it) }.orEmpty()
        if (list.isNotEmpty()) return list
        val config = call("GET", "config", scoped = false).obj
        return config?.get("memory")?.let { parseMemory(JsonObject(mapOf("memory" to it))) }.orEmpty()
    }

    private fun parseMemory(json: JsonElement): List<MemoryEntry> {
        val o = json.obj
        val raw = o?.get("entries") ?: o?.get("memory") ?: json
        return when (raw) {
            is JsonArray -> raw.mapNotNull { e ->
                when (e) {
                    is JsonObject -> e.str("content", "text")?.let { MemoryEntry(e.str("target"), it) }
                    is JsonPrimitive -> MemoryEntry(null, e.content)
                    else -> null
                }
            }
            is JsonObject -> raw.mapNotNull { (k, v) -> v.asString()?.let { MemoryEntry(k, it) } }
            else -> emptyList()
        }
    }

    // Search & archive
    suspend fun search(query: String): List<SearchHit> =
        call("GET", "sessions/search", mapOf("q" to query, "limit" to 50), scoped = false)
            .listOrWrapped("results", "data").mapNotNull { o ->
                val id = o.str("session_id", "id") ?: return@mapNotNull null
                SearchHit(
                    id,
                    o.str("title"),
                    o.str("snippet", "preview"),
                    o.double("session_started", "started_at"),
                    lastActive = o.double("last_active"),
                    source = o.str("source"),
                    archived = o.bool("archived") ?: false,
                )
            }

    suspend fun archivedSessions(offset: Int = 0): List<Session> =
        call("GET", "sessions", mapOf("archived" to "only", "order" to "recent", "limit" to 100, "offset" to offset))
            .listOrWrapped("sessions", "data").mapNotNull(Session::parse)

    /**
     * Recent chats by archive state (`exclude`, `only`, `include`), optionally limited to
     * [sources] and to folders under [cwdPrefix] (stock dashboard `GET /api/sessions`).
     */
    suspend fun sessionsWhere(archived: String, sources: Collection<String> = emptyList(), cwdPrefix: String? = null, limit: Int = 100): List<Session> =
        call(
            "GET", "sessions",
            mapOf(
                "archived" to archived, "order" to "recent", "limit" to limit,
                "sources" to sources.takeIf { it.isNotEmpty() }?.joinToString(","),
                "cwd_prefix" to cwdPrefix,
            ),
        ).listOrWrapped("sessions", "data").mapNotNull(Session::parse)

    // Raw access for feature clients (files, Gemini routes): same auth, profile scoping and 401 retry.
    suspend fun request(
        method: String,
        endpoint: String,
        query: Map<String, Any?> = emptyMap(),
        body: JsonElement? = null,
        scoped: Boolean = true,
    ): JsonElement = call(method, endpoint, query, body, scoped)

    /** A binary GET (downloads): the body bytes and the response headers. */
    suspend fun bytes(
        endpoint: String,
        query: Map<String, Any?> = emptyMap(),
        scoped: Boolean = true,
        retried: Boolean = false,
    ): Pair<ByteArray, okhttp3.Headers> = withContext(Dispatchers.IO) {
        val url = "$base/api/${endpoint.trimStart('/')}".toHttpUrl().newBuilder().apply {
            query.forEach { (k, v) -> if (v != null) addQueryParameter(k, v.toString()) }
            if (scoped) profile?.let { addQueryParameter("profile", it) }
        }.build()
        val builder = Request.Builder().url(url).get()
        ensureAuth()?.let { (k, v) -> builder.header(k, v) }
        val response = Http.client.newCall(builder.build()).await()
        if (response.code == 401 && !retried && !usesSessionToken) {
            response.close()
            authLock.withLock { authHeader = null }
            return@withContext bytes(endpoint, query, scoped, retried = true)
        }
        if (!response.isSuccessful) {
            response.jsonOrThrow()
            throw HttpException(response.code, "HTTP ${response.code}")
        }
        response.use { it.body.bytes() to it.headers }
    }

    /**
     * A binary GET streamed to [target] (large downloads: an APK), with the same auth and 401
     * retry. [onProgress] gets bytes so far and the total when the server says it. Returns the
     * response headers (a checksum header, for one).
     */
    suspend fun download(
        endpoint: String,
        target: java.io.File,
        scoped: Boolean = false,
        retried: Boolean = false,
        onProgress: (Long, Long?) -> Unit = { _, _ -> },
    ): okhttp3.Headers = withContext(Dispatchers.IO) {
        val url = "$base/api/${endpoint.trimStart('/')}".toHttpUrl().newBuilder().apply {
            if (scoped) profile?.let { addQueryParameter("profile", it) }
        }.build()
        val builder = Request.Builder().url(url).get()
        ensureAuth()?.let { (k, v) -> builder.header(k, v) }
        val response = Http.streaming.newCall(builder.build()).await()
        if (response.code == 401 && !retried && !usesSessionToken) {
            response.close()
            authLock.withLock { authHeader = null }
            return@withContext download(endpoint, target, scoped, retried = true, onProgress = onProgress)
        }
        if (!response.isSuccessful) {
            response.jsonOrThrow()
            throw HttpException(response.code, "HTTP ${response.code}")
        }
        response.use { r ->
            val total = r.body.contentLength().takeIf { it > 0 }
            target.parentFile?.mkdirs()
            r.body.byteStream().use { input ->
                target.outputStream().use { out ->
                    val buffer = ByteArray(64 * 1024)
                    var done = 0L
                    while (true) {
                        ensureActive()
                        val n = input.read(buffer)
                        if (n < 0) break
                        out.write(buffer, 0, n)
                        done += n
                        onProgress(done, total)
                    }
                }
            }
            r.headers
        }
    }

    companion object {
        const val SESSION_TOKEN_HEADER = "X-Hermes-Session-Token"
        const val TOKEN_REFUSED = "The dashboard refused the session token."
        // The gateway's own Webapp names the cookie hermes_session_at_<gateway id>; the standalone dashboard uses the bare name.
        private val COOKIE = Regex("""((?:__Host-|__Secure-)?)hermes_session_at((?:_[0-9a-f]+)?)=([^;]+)""")
        private val TOKEN = Regex("""window\.__HERMES_SESSION_TOKEN__\s*=\s*"([^"]+)"""")

        fun parseCron(o: JsonObject): CronJob? {
            val id = o.str("id", "job_id") ?: return null
            val scheduleObj = o.objAt("schedule")
            val schedule = scheduleObj?.str("expr", "display", "run_at") ?: o.str("schedule").orEmpty()
            return CronJob(
                id = id,
                name = o.str("name") ?: o.str("prompt")?.take(40) ?: id,
                prompt = o.str("prompt").orEmpty(),
                schedule = schedule,
                scheduleDisplay = o.str("schedule_display") ?: scheduleObj?.str("display") ?: schedule,
                paused = o.str("state") == "paused" || o.bool("enabled") == false || o.str("paused_at") != null,
                lastRunAt = o.double("last_run_at"),
                nextRunAt = o.double("next_run_at"),
                noAgent = o.bool("no_agent") ?: false,
            )
        }

        fun parseModelOptions(json: JsonElement): List<ModelProvider> =
            json.obj?.arrAt("providers")?.mapNotNull { p ->
                val o = p.obj ?: return@mapNotNull null
                val slug = o.str("slug", "id") ?: return@mapNotNull null
                val names = o.objAt("model_names")
                val models = o.arrAt("models")?.mapNotNull { m ->
                    when (m) {
                        is JsonPrimitive -> ModelOption(m.content, names?.str(m.content) ?: m.content, slug)
                        is JsonObject -> m.str("id", "model", "name")?.let { id ->
                            ModelOption(id, m.str("display_name", "label") ?: names?.str(id) ?: id, slug)
                        }
                        else -> null
                    }
                }.orEmpty()
                ModelProvider(slug, o.str("name") ?: slug, models, o.bool("available") ?: true, o.str("unavailable_reason"))
            }.orEmpty()
    }
}
