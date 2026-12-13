package com.ryderdavid.hermes.data.backup

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/**
 * Raised for every backup failure. The message is generic and never carries
 * platform errors or secret material, so the UI can show it as is. The texts
 * match the Flutter client's word for word.
 */
class ConfigBackupException(message: String) : Exception(message)

internal object BackupMessages {
    const val NOT_A_BACKUP = "This file is not a Hermes configuration backup."
    const val TOO_NEW = "This backup was made by a newer version of the app and cannot be imported."
    const val DAMAGED = "This backup file is damaged and could not be read."
    const val UNSUPPORTED_SCHEME = "This backup uses an unsupported encryption scheme."
    const val WRONG_PASSPHRASE = "Wrong passphrase, or this backup file has been altered."
    const val EMPTY_PASSPHRASE = "Choose a passphrase — the backup contains your API keys."
    const val CANNOT_PROTECT = "The backup could not be protected safely."
}

/**
 * One saved connection as the backup file carries it. Field names and JSON
 * keys are the Flutter client's `SavedConnection` (lib/core/services/config_backup.dart).
 */
data class BackupConnection(
    val id: String,
    val label: String,
    val host: String,
    val port: Int = 8642,
    val apiKey: String = "",
    val useHttps: Boolean = false,
    val gatewayPrefix: String? = null,
    val dashboardPrefix: String? = null,
    val dashboardProxied: Boolean = false,
    val desktopGatewayUrl: String? = null,
    val dashboardPort: Int? = null,
    val dashboardUsername: String? = null,
    val dashboardPassword: String? = null,
    val dashboardSessionToken: String? = null,
    val gatewayProfile: String? = null,
)

/**
 * A preference value tagged with its type, as the Flutter client writes it
 * (`{"type": "bool", "value": true}`), so ints and doubles survive the trip.
 */
sealed interface BackupPref {
    data class BoolPref(val value: Boolean) : BackupPref
    data class IntPref(val value: Long) : BackupPref
    data class DoublePref(val value: Double) : BackupPref
    data class StringPref(val value: String) : BackupPref
    data class StringListPref(val value: List<String>) : BackupPref
}

/**
 * A complete, portable snapshot: every saved connection with its secrets plus
 * the app preferences. Only ever written to disk through [ConfigBackupCodec],
 * which encrypts it.
 */
data class ConfigBackup(
    val createdAt: String,
    val appVersion: String,
    val connections: List<BackupConnection>,
    val preferences: Map<String, BackupPref>,
) {
    fun toJson(): JsonObject = buildJsonObject {
        put("format", FORMAT)
        put("version", CURRENT_VERSION)
        put("created_at", createdAt)
        put("app_version", appVersion)
        put("connections", buildJsonArray { connections.forEach { add(connectionToJson(it)) } })
        put("preferences", buildJsonObject { preferences.forEach { (k, v) -> put(k, prefToJson(v)) } })
    }

    companion object {
        const val FORMAT = "hermes-android-config"
        const val CURRENT_VERSION = 1

        fun fromJson(json: JsonObject): ConfigBackup {
            if ((json["format"] as? JsonPrimitive)?.takeIf { it.isString }?.content != FORMAT) {
                throw ConfigBackupException(BackupMessages.NOT_A_BACKUP)
            }
            val version = json["version"].intOrNull()
            if (version == null || version < 1 || version > CURRENT_VERSION) {
                throw ConfigBackupException(BackupMessages.TOO_NEW)
            }
            try {
                val rawConnections = json["connections"] as JsonArray
                val rawPrefs = when (val p = json["preferences"]) {
                    null, JsonNull -> JsonObject(emptyMap())
                    else -> p as JsonObject
                }
                return ConfigBackup(
                    createdAt = json["created_at"].stringOrNull() ?: "1970-01-01T00:00:00.000Z",
                    appVersion = json["app_version"].stringOrNull() ?: "unknown",
                    connections = rawConnections.map { connectionFromJson(it as JsonObject) },
                    preferences = rawPrefs.mapValues { (_, v) -> prefFromJson(v as JsonObject) },
                )
            } catch (e: ConfigBackupException) {
                throw e
            } catch (_: Exception) {
                throw ConfigBackupException(BackupMessages.DAMAGED)
            }
        }

        // Dart's jsonEncode writes every field, null included; so does this.
        private fun connectionToJson(c: BackupConnection) = buildJsonObject {
            put("id", c.id)
            put("label", c.label)
            put("host", c.host)
            put("port", c.port)
            put("api_key", c.apiKey)
            put("use_https", c.useHttps)
            put("gateway_prefix", c.gatewayPrefix)
            put("dashboard_prefix", c.dashboardPrefix)
            put("dashboard_proxied", c.dashboardProxied)
            put("desktop_gateway_url", c.desktopGatewayUrl)
            put("dashboard_port", c.dashboardPort)
            put("dashboard_username", c.dashboardUsername)
            put("dashboard_password", c.dashboardPassword)
            put("dashboard_session_token", c.dashboardSessionToken)
            put("gateway_profile", c.gatewayProfile)
        }

        private fun connectionFromJson(m: JsonObject): BackupConnection {
            fun nonEmpty(key: String): String? = m[key].stringOrNull()?.trim()?.takeIf { it.isNotEmpty() }
            fun required(key: String): String = m[key].stringOrNull() ?: throw IllegalArgumentException(key)
            return BackupConnection(
                id = required("id"),
                label = required("label"),
                host = required("host"),
                port = m["port"].intOrNull() ?: 8642,
                apiKey = m["api_key"].stringOrNull() ?: "",
                useHttps = m["use_https"].boolOrNull() ?: false,
                gatewayPrefix = nonEmpty("gateway_prefix"),
                dashboardPrefix = nonEmpty("dashboard_prefix"),
                dashboardProxied = m["dashboard_proxied"].boolOrNull() ?: false,
                desktopGatewayUrl = nonEmpty("desktop_gateway_url"),
                dashboardPort = m["dashboard_port"].intOrNull(),
                dashboardUsername = nonEmpty("dashboard_username"),
                dashboardPassword = nonEmpty("dashboard_password"),
                dashboardSessionToken = nonEmpty("dashboard_session_token"),
                gatewayProfile = nonEmpty("gateway_profile"),
            )
        }

        private fun prefToJson(v: BackupPref): JsonObject = buildJsonObject {
            when (v) {
                is BackupPref.BoolPref -> { put("type", "bool"); put("value", v.value) }
                is BackupPref.IntPref -> { put("type", "int"); put("value", v.value) }
                is BackupPref.DoublePref -> { put("type", "double"); put("value", v.value) }
                is BackupPref.StringPref -> { put("type", "string"); put("value", v.value) }
                is BackupPref.StringListPref -> {
                    put("type", "string_list")
                    put("value", buildJsonArray { v.value.forEach { add(JsonPrimitive(it)) } })
                }
            }
        }

        private fun prefFromJson(entry: JsonObject): BackupPref {
            val value = entry["value"]
            val p = value as? JsonPrimitive
            val result: BackupPref? = when (entry["type"].stringOrNull()) {
                "bool" -> p?.takeIf { !it.isString }?.booleanOrNull?.let { BackupPref.BoolPref(it) }
                // Dart's `value is int` rejects 1.0, so a fractional or float literal is damage here too.
                "int" -> p?.takeIf { !it.isString && isIntegerLiteral(it.content) }?.longOrNull?.let { BackupPref.IntPref(it) }
                "double" -> p?.takeIf { !it.isString }?.doubleOrNull?.let { BackupPref.DoublePref(it) }
                "string" -> p?.takeIf { it.isString }?.let { BackupPref.StringPref(it.content) }
                "string_list" -> (value as? JsonArray)?.let { arr ->
                    BackupPref.StringListPref(arr.map { (it as JsonPrimitive).also { s -> require(s.isString) }.content })
                }
                else -> null
            }
            return result ?: throw ConfigBackupException(BackupMessages.DAMAGED)
        }

        private fun isIntegerLiteral(s: String) = s.isNotEmpty() && s.trimStart('-').all { it.isDigit() }
    }
}

internal val BackupJson = Json { explicitNulls = true; encodeDefaults = true }

internal fun JsonElement?.stringOrNull(): String? =
    (this as? JsonPrimitive)?.takeIf { it.isString }?.content

internal fun JsonElement?.intOrNull(): Int? {
    val p = this as? JsonPrimitive ?: return null
    if (p.isString || p is JsonNull) return null
    if (!p.content.trimStart('-').all { it.isDigit() } || p.content.isEmpty()) return null
    return p.longOrNull?.takeIf { it in Int.MIN_VALUE..Int.MAX_VALUE }?.toInt()
}

internal fun JsonElement?.boolOrNull(): Boolean? {
    val p = this as? JsonPrimitive ?: return null
    if (p.isString) return null
    return p.booleanOrNull
}
