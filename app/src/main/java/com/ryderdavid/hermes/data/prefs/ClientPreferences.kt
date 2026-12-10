package com.ryderdavid.hermes.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

private val Context.clientStore: DataStore<Preferences> by preferencesDataStore("hermes_client")

/** The native-notification kinds, as the Flutter client (and the desktop app) name them. */
enum class NotificationKind(val wire: String) {
    Approval("approval"),
    Input("input"),
    TurnDone("turnDone"),
    TurnError("turnError"),
    BackgroundDone("backgroundDone"),
    Credits("credits"),
    Plugin("plugin"),
    /** Hermes improving itself: a dev build is ready, an attempt failed, a question, a promotion. */
    Improvement("improvement"),
}

/**
 * Per-device notification preferences: a master switch, one toggle per kind,
 * and "hide content". Stored as the same JSON string the Flutter client keeps
 * under `hermes_notification_prefs`, so a backup moves between the two as is.
 */
data class NotificationPrefs(
    val enabled: Boolean = true,
    val kinds: Map<NotificationKind, Boolean> = NotificationKind.entries.associateWith { true },
    val hideContent: Boolean = false,
) {
    fun kindEnabled(kind: NotificationKind) = enabled && kinds[kind] == true

    fun withKind(kind: NotificationKind, value: Boolean) = copy(kinds = kinds + (kind to value))

    fun toJson(): String = Json.encodeToString(
        JsonObject.serializer(),
        buildJsonObject {
            put("enabled", enabled)
            put("kinds", buildJsonObject { NotificationKind.entries.forEach { put(it.wire, kinds[it] ?: true) } })
            put("hide_content", hideContent)
        },
    )

    companion object {
        /** A corrupt value keeps the defaults rather than throwing, as in Flutter. */
        fun fromJson(raw: String?, defaults: NotificationPrefs = NotificationPrefs()): NotificationPrefs {
            if (raw == null) return defaults
            val o = runCatching { Json.parseToJsonElement(raw) as JsonObject }.getOrNull() ?: return defaults
            val rawKinds = o["kinds"] as? JsonObject
            val kinds = NotificationKind.entries.associateWith { k ->
                (rawKinds?.get(k.wire) as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull ?: (defaults.kinds[k] ?: true)
            }
            return NotificationPrefs(
                enabled = (o["enabled"] as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull ?: true,
                kinds = kinds,
                hideContent = (o["hide_content"] as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull == true,
            )
        }
    }
}

/** App-wide chat layout density (Flutter `ChatDensity`). */
enum class ChatDensity(val storageValue: String) {
    Comfortable("comfortable"),
    Compact("compact");

    companion object {
        fun fromStorage(value: String?) = entries.firstOrNull { it.storageValue == value } ?: Comfortable
    }
}

/** The read-aloud voice; null name means the device default. Flutter keys `voice_name` / `voice_locale`. */
data class VoiceChoice(val name: String? = null, val locale: String? = null)

/** Settings ported from the Flutter client for which [Settings] has no field. */
data class ClientSettings(
    val notifications: NotificationPrefs = NotificationPrefs(),
    val chatDensity: ChatDensity = ChatDensity.Comfortable,
    val showMessageMetadata: Boolean = false,
    val voice: VoiceChoice = VoiceChoice(),
    val checkUpdatesOnLaunch: Boolean = true,
    val skippedUpdateVersion: String? = null,
    /** How improvement news reaches this phone while the app is closed. */
    val delivery: com.ryderdavid.hermes.data.push.DeliveryMode = com.ryderdavid.hermes.data.push.DeliveryMode.Off,
)

/**
 * A second DataStore for the Flutter-parity settings. Keys keep the Flutter
 * client's names so the encrypted config backup maps one to one.
 * Instances are cheap: all share the one process-wide DataStore.
 */
class ClientPreferences(private val context: Context) {
    internal object Keys {
        val notifications = stringPreferencesKey("hermes_notification_prefs")
        val chatDensity = stringPreferencesKey("chat_density")
        val verbose = booleanPreferencesKey("verbose_mode")
        val voiceName = stringPreferencesKey("voice_name")
        val voiceLocale = stringPreferencesKey("voice_locale")
        val checkOnLaunch = booleanPreferencesKey("app_update_check_on_launch_v1")
        val skippedVersion = stringPreferencesKey("app_update_skipped_version_v1")
        val lastCheck = longPreferencesKey("app_update_last_check_ms")
        val etag = stringPreferencesKey("app_update_etag_v1")
        val cachedRelease = stringPreferencesKey("app_update_cached_release_v1")
        /** Backed-up Flutter preferences this app has no use for, kept so a re-export carries them. */
        val passthrough = stringPreferencesKey("backup_passthrough_v1")
        /** Self-build bookkeeping, per connection: run states already notified, and gateways that know the feature. */
        val selfBuildSeen = stringPreferencesKey("selfbuild_seen_v1")
        val selfBuildSupported = stringPreferencesKey("selfbuild_supported_v1")
        /** "Deliver updates": off, stay_connected or firebase. This phone's choice; not in backups. */
        val delivery = stringPreferencesKey("improvement_delivery_v1")
        /** Push bookkeeping: this install's random device id, and the servers it registered with. */
        val pushDeviceId = stringPreferencesKey("push_device_id_v1")
        val pushRegistered = stringPreferencesKey("push_registered_v1")
    }

    private val store get() = context.clientStore

    val settings: Flow<ClientSettings> = store.data.map { p -> read(p) }.distinctUntilChanged()

    private suspend fun read(p: Preferences): ClientSettings {
        val legacyReply = if (p[Keys.notifications] == null) {
            // Before this setting existed the only switch was "Reply finished"; carry it over.
            AppPreferences(context).settings.first().notifyOnReply
        } else true
        return ClientSettings(
            notifications = NotificationPrefs.fromJson(p[Keys.notifications], NotificationPrefs().withKind(NotificationKind.TurnDone, legacyReply)),
            chatDensity = ChatDensity.fromStorage(p[Keys.chatDensity]),
            showMessageMetadata = p[Keys.verbose] ?: false,
            voice = VoiceChoice(p[Keys.voiceName]?.takeIf { it.isNotEmpty() }, p[Keys.voiceLocale]?.takeIf { it.isNotEmpty() }),
            checkUpdatesOnLaunch = p[Keys.checkOnLaunch] ?: true,
            skippedUpdateVersion = p[Keys.skippedVersion],
            delivery = com.ryderdavid.hermes.data.push.DeliveryMode.fromStorage(p[Keys.delivery]),
        )
    }

    suspend fun current(): ClientSettings = settings.first()

    suspend fun setNotifications(prefs: NotificationPrefs) = edit { it[Keys.notifications] = prefs.toJson() }
    suspend fun updateNotifications(change: (NotificationPrefs) -> NotificationPrefs) = setNotifications(change(current().notifications))
    suspend fun setChatDensity(value: ChatDensity) = edit { it[Keys.chatDensity] = value.storageValue }
    suspend fun setShowMessageMetadata(value: Boolean) = edit { it[Keys.verbose] = value }
    suspend fun setVoice(choice: VoiceChoice) = edit {
        if (choice.name == null) {
            it.remove(Keys.voiceName); it.remove(Keys.voiceLocale)
        } else {
            it[Keys.voiceName] = choice.name
            it[Keys.voiceLocale] = choice.locale.orEmpty()
        }
    }
    suspend fun setDelivery(mode: com.ryderdavid.hermes.data.push.DeliveryMode) = edit { it[Keys.delivery] = mode.storage }
    suspend fun setCheckUpdatesOnLaunch(value: Boolean) = edit { it[Keys.checkOnLaunch] = value }
    suspend fun setSkippedUpdateVersion(value: String?) = edit {
        if (value == null) it.remove(Keys.skippedVersion) else it[Keys.skippedVersion] = value
    }

    // Update-check bookkeeping (not user settings, not backed up except the two above).
    internal suspend fun updateCache(): Triple<Long?, String?, String?> = store.data.first().let {
        Triple(it[Keys.lastCheck], it[Keys.etag], it[Keys.cachedRelease])
    }
    internal suspend fun recordUpdateCheck(atMillis: Long) = edit { it[Keys.lastCheck] = atMillis }
    internal suspend fun storeRelease(body: String?, etag: String?) = edit {
        if (body == null) it.remove(Keys.cachedRelease) else it[Keys.cachedRelease] = body
        if (etag.isNullOrEmpty()) it.remove(Keys.etag) else it[Keys.etag] = etag
    }

    internal suspend fun passthrough(): String? = store.data.first()[Keys.passthrough]
    internal suspend fun setPassthrough(json: String?) = edit {
        if (json == null) it.remove(Keys.passthrough) else it[Keys.passthrough] = json
    }

    internal suspend fun raw(): Preferences = store.data.first()

    internal suspend fun edit(block: (MutablePreferences) -> Unit) {
        store.edit(block)
    }
}
