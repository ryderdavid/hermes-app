package com.ryderdavid.hermes.data.push

import androidx.datastore.preferences.core.stringPreferencesKey
import com.ryderdavid.hermes.core.json.HermesJson
import com.ryderdavid.hermes.core.model.Connection
import com.ryderdavid.hermes.core.network.DashboardApi
import com.ryderdavid.hermes.core.network.Http
import com.ryderdavid.hermes.core.network.HttpException
import com.ryderdavid.hermes.core.network.await
import com.ryderdavid.hermes.core.network.json
import com.ryderdavid.hermes.core.network.jsonOrThrow
import com.ryderdavid.hermes.data.prefs.ClientPreferences
import com.ryderdavid.hermes.data.secure.SecretBox
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URI

/**
 * What `POST …/hermes-mobile-app-connector/pair` gave for one server. [installKey] is the
 * bearer secret for the push relay; [previewKey] (base64 of 32 bytes) opens sealed previews.
 */
data class PushPairing(val installKey: String, val installId: String, val previewKey: String?) {
    override fun toString() = "PushPairing(installId=$installId)"

    fun toJson(): JsonObject = buildJsonObject {
        put("install_key", installKey)
        put("install_id", installId)
        previewKey?.let { put("preview_key", it) }
    }

    companion object {
        private val keyPattern = Regex("[A-Za-z0-9_-]{32,256}")

        /** The pair answer (or the stored copy); null when it lacks a usable key or id. */
        fun fromJson(json: JsonElement?): PushPairing? {
            val o = json as? JsonObject ?: return null
            val key = o.str("install_key")?.takeIf { keyPattern.matches(it) } ?: return null
            val id = o.str("install_id")?.takeIf { it.isNotBlank() } ?: return null
            return PushPairing(key, id, o.str("preview_key")?.takeIf { it.isNotBlank() })
        }

        private fun JsonObject.str(k: String) = (this[k] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
    }
}

/** Pairings per server. */
interface PairingStore {
    suspend fun get(connectionId: String): PushPairing?
    suspend fun put(connectionId: String, pairing: PushPairing?)
}

class MemoryPairingStore : PairingStore {
    private val map = HashMap<String, PushPairing>()
    override suspend fun get(connectionId: String) = synchronized(map) { map[connectionId] }
    override suspend fun put(connectionId: String, pairing: PushPairing?) = synchronized(map) {
        if (pairing == null) map.remove(connectionId) else map[connectionId] = pairing
        Unit
    }
}

/**
 * Pairings in the client DataStore, each sealed by the Keystore ([SecretBox], the box the
 * app's gateway tokens use): `{connectionId: base64(iv || sealed pairing JSON)}`.
 */
class DataStorePairingStore(private val prefs: ClientPreferences, private val box: SecretBox = SecretBox()) : PairingStore {
    private val key = stringPreferencesKey("push_pairings_v1")

    private fun read(raw: String?): Map<String, String> =
        (raw?.let { runCatching { HermesJson.parseToJsonElement(it) as? JsonObject }.getOrNull() } ?: JsonObject(emptyMap()))
            .mapNotNull { (k, v) -> (v as? JsonPrimitive)?.contentOrNull?.let { k to it } }.toMap()

    override suspend fun get(connectionId: String): PushPairing? {
        val sealed = read(prefs.raw()[key])[connectionId] ?: return null
        val plain = box.open(sealed) ?: return null
        return PushPairing.fromJson(runCatching { HermesJson.parseToJsonElement(plain) }.getOrNull())
    }

    override suspend fun put(connectionId: String, pairing: PushPairing?) {
        val sealed = pairing?.let { box.seal(HermesJson.encodeToString(JsonObject.serializer(), it.toJson())) }
        prefs.edit { p ->
            val now = read(p[key])
            val next = if (sealed == null) now - connectionId else now + (connectionId to sealed)
            p[key] = HermesJson.encodeToString(JsonObject.serializer(), buildJsonObject { next.forEach { (k, v) -> put(k, v) } })
        }
    }
}

/** Where the push relay is, as this phone and as the gateway reach it. */
object RelayUrls {
    const val DEFAULT_PORT = 9140

    /** What the gateway is told at pairing when the phone's URL is not one it accepts. */
    const val GATEWAY_LOOPBACK = "http://127.0.0.1:$DEFAULT_PORT"

    /**
     * The relay as this phone reaches it: the server's "Push relay URL" when set, else the
     * dashboard's host on port 9140 with the dashboard's scheme. No trailing slash.
     */
    fun forPhone(connection: Connection): String {
        normalize(connection.pushRelayUrl)?.let { return it }
        val dash = runCatching { URI(connection.dashboardBaseUrl) }.getOrNull()
        val scheme = dash?.scheme ?: if (connection.useHttps) "https" else "http"
        val host = dash?.host ?: connection.host
        return "$scheme://${bracket(host)}:$DEFAULT_PORT"
    }

    /** A typed URL as `scheme://host[:port][/path]`, or null when it is not http(s). */
    fun normalize(text: String?): String? {
        val raw = text?.trim().orEmpty()
        if (raw.isEmpty()) return null
        val withScheme = if ("://" in raw) raw else "http://$raw"
        val url = withScheme.toHttpUrlOrNull() ?: return null
        if (url.username.isNotEmpty() || url.password.isNotEmpty()) return null
        return url.toString().substringBefore('?').substringBefore('#').trimEnd('/')
    }

    /**
     * The `relay_url` sent at pairing. The gateway takes only https or loopback http (and its
     * own setting, when it has one, wins and is returned anyway), so a LAN or tailnet http URL
     * becomes the loopback default: the relay runs beside the gateway.
     */
    fun forPairing(phoneUrl: String): String {
        val url = phoneUrl.toHttpUrlOrNull() ?: return GATEWAY_LOOPBACK
        val loopback = url.host == "127.0.0.1" || url.host == "localhost" || url.host == "::1"
        return if (url.isHttps || loopback) phoneUrl else GATEWAY_LOOPBACK
    }

    private fun bracket(host: String) = if (':' in host && !host.startsWith("[")) "[$host]" else host
}

/**
 * [PushGateway] for stock Hermes: the gateway's mobile connector pairs this phone with the
 * Hermes push relay, and the FCM token is registered with the relay (same paths and body the
 * app used on the fork's gateway), with the install key as bearer.
 *
 * Pairing happens on first use and again, once, when the relay refuses the key (401/403).
 * Pairing never rotates a key, so a re-pair only recovers a lost or stale copy.
 * [dashboard] and [connection] are null for a server that is gone.
 */
class RelayPushGateway(
    private val dashboard: suspend (connectionId: String) -> DashboardApi?,
    private val connection: suspend (connectionId: String) -> Connection?,
    private val store: PairingStore,
    private val client: OkHttpClient = Http.client,
) : PushGateway {
    private val lock = Mutex()

    /** The pairing for [connectionId]; null when the connector is not installed (404). */
    suspend fun pairing(connectionId: String, fresh: Boolean = false): PushPairing? = lock.withLock {
        if (!fresh) store.get(connectionId)?.let { return@withLock it }
        val api = dashboard(connectionId) ?: return@withLock null
        val conn = connection(connectionId) ?: return@withLock null
        val answer = try {
            api.request(
                "POST", PAIR_ENDPOINT,
                body = buildJsonObject { put("relay_url", RelayUrls.forPairing(RelayUrls.forPhone(conn))) },
                scoped = false,
            )
        } catch (e: HttpException) {
            if (e.code == 404) return@withLock null else throw e
        }
        val pairing = PushPairing.fromJson(answer) ?: throw java.io.IOException("The gateway's pairing answer had no key.")
        store.put(connectionId, pairing)
        pairing
    }

    override suspend fun capabilities(connectionId: String): PushCapabilities? {
        val json = withRelay(connectionId, allowMissing = true) { base, key -> call("GET", "$base/api/push", key, null) } ?: return null
        return PushWire.capabilities(json)
    }

    override suspend fun register(connectionId: String, deviceId: String, registration: PushRegistration) {
        require(PushWire.validDeviceId(deviceId))
        withRelay(connectionId, allowMissing = false) { base, key -> call("PUT", "$base/api/push/devices/$deviceId", key, PushWire.body(registration)) }
    }

    override suspend fun unregister(connectionId: String, deviceId: String) {
        if (!PushWire.validDeviceId(deviceId)) return
        try {
            withRelay(connectionId, allowMissing = true) { base, key -> call("DELETE", "$base/api/push/devices/$deviceId", key, null) }
        } catch (e: HttpException) {
            if (e.code != 404) throw e
        }
    }

    /**
     * Runs [block] against the relay with the stored key, pairing first when needed, and pairing
     * again once on 401/403. Null when the server has no mobile connector and [allowMissing].
     */
    private suspend fun withRelay(connectionId: String, allowMissing: Boolean, block: suspend (base: String, key: String) -> JsonElement): JsonElement? {
        val conn = connection(connectionId) ?: if (allowMissing) return null else throw java.io.IOException("That server is no longer saved.")
        val base = RelayUrls.forPhone(conn)
        val first = pairing(connectionId)
            ?: if (allowMissing) return null else throw HttpException(409, "This server has no Hermes mobile connector, so it cannot send notifications.")
        return try {
            block(base, first.installKey)
        } catch (e: HttpException) {
            if (e.code != 401 && e.code != 403) throw e
            val again = pairing(connectionId, fresh = true) ?: throw e
            if (again.installKey == first.installKey && e.code == 403) {
                throw HttpException(409, "The push relay does not serve this gateway's install (HTTP 403).")
            }
            block(base, again.installKey)
        }
    }

    private suspend fun call(method: String, url: String, key: String, body: JsonElement?): JsonElement {
        val request = Request.Builder().url(url).header("Authorization", "Bearer $key").json(method, body).build()
        val response = client.newCall(request).await()
        if (method == "DELETE" && response.code == 204) {
            response.close()
            return JsonObject(emptyMap())
        }
        return response.jsonOrThrow()
    }

    companion object {
        const val PAIR_ENDPOINT = "plugins/hermes-mobile-app-connector/pair"
    }
}
