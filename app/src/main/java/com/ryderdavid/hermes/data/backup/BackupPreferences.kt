package com.ryderdavid.hermes.data.backup

import com.ryderdavid.hermes.data.prefs.ChatDensity
import com.ryderdavid.hermes.data.prefs.ClientSettings
import com.ryderdavid.hermes.data.prefs.ColorSource
import com.ryderdavid.hermes.data.prefs.NotificationPrefs
import com.ryderdavid.hermes.data.prefs.Settings
import com.ryderdavid.hermes.data.prefs.ThemeMode
import com.ryderdavid.hermes.data.prefs.VoiceChoice
import kotlin.math.abs

/**
 * Translates between this app's settings and the Flutter client's backed-up
 * preference keys, so one backup file restores into either app.
 *
 * - Keys both apps understand use the Flutter name and value format.
 * - Settings only this app has travel as `compose.*` keys; Flutter skips them.
 * - Flutter keys this app has no use for (per-chat drafts, quick chats,
 *   coordinator mode, ...) are kept verbatim and written back on the next
 *   export, so Flutter → Compose → Flutter loses nothing.
 */
object BackupPreferences {
    // The Flutter client's ConfigBackupService allow-list.
    val flutterExactKeys = setOf(
        "theme_mode", "appearance_color_source", "appearance_pure_black",
        "verbose_mode", "voice_name", "voice_locale", "app_text_size_preference", "chat_density",
        "app_update_check_on_launch_v1", "app_update_skipped_version_v1",
        "hermes_notification_prefs", "coordinator_mode_new_chats", "ui_surfaces_enabled", "ui_surface_inspector_enabled",
    )
    val flutterPrefixes = listOf(
        "session_search.", "chat_model_override.", "coordinator_mode.", "excluded_session_sources_",
        "chat_spaces_v1_", "local_chat_pins_v1_", "composer_draft.", "quick_chats_v1_",
    )
    const val COMPOSE_PREFIX = "compose."

    /** Keys this app reads itself; everything else allowed is passed through. */
    private val mappedKeys = setOf(
        "theme_mode", "appearance_color_source", "appearance_pure_black", "verbose_mode",
        "voice_name", "voice_locale", "app_text_size_preference", "chat_density",
        "app_update_check_on_launch_v1", "app_update_skipped_version_v1", "hermes_notification_prefs",
    )

    fun isFlutterBackedUpKey(key: String) = key in flutterExactKeys || flutterPrefixes.any { key.startsWith(it) }

    /** Flutter's text size presets (`TextSizePreference`) and their multipliers. */
    private val textSizes = listOf("small" to 0.90f, "default" to 1.0f, "large" to 1.15f, "extra_large" to 1.30f)

    fun textSizeToScale(value: String?): Float? = when (value) {
        "system" -> 1.0f
        else -> textSizes.firstOrNull { it.first == value }?.second
    }

    fun scaleToTextSize(scale: Float): String =
        if (abs(scale - 1f) < 0.001f) "system" else textSizes.minBy { abs(it.second - scale) }.first

    fun export(settings: Settings, client: ClientSettings, passthrough: Map<String, BackupPref>): Map<String, BackupPref> {
        val out = LinkedHashMap<String, BackupPref>()
        passthrough.forEach { (k, v) -> if (isFlutterBackedUpKey(k) && k !in mappedKeys) out[k] = v }
        val a = settings.appearance
        out["theme_mode"] = BackupPref.StringPref(a.themeMode.name.lowercase())
        out["appearance_color_source"] = BackupPref.StringPref(a.colorSource.storageValue)
        out["appearance_pure_black"] = BackupPref.BoolPref(a.pureBlack)
        out["app_text_size_preference"] = BackupPref.StringPref(scaleToTextSize(a.textScale))
        out["chat_density"] = BackupPref.StringPref(client.chatDensity.storageValue)
        out["verbose_mode"] = BackupPref.BoolPref(client.showMessageMetadata)
        client.voice.name?.let {
            out["voice_name"] = BackupPref.StringPref(it)
            out["voice_locale"] = BackupPref.StringPref(client.voice.locale.orEmpty())
        }
        out["app_update_check_on_launch_v1"] = BackupPref.BoolPref(client.checkUpdatesOnLaunch)
        client.skippedUpdateVersion?.let { out["app_update_skipped_version_v1"] = BackupPref.StringPref(it) }
        out["hermes_notification_prefs"] = BackupPref.StringPref(client.notifications.toJson())
        out["${COMPOSE_PREFIX}text_scale"] = BackupPref.DoublePref(a.textScale.toDouble())
        out["${COMPOSE_PREFIX}send_on_enter"] = BackupPref.BoolPref(settings.sendOnEnter)
        out["${COMPOSE_PREFIX}show_reasoning"] = BackupPref.BoolPref(settings.showReasoning)
        out["${COMPOSE_PREFIX}show_tool_activity"] = BackupPref.BoolPref(settings.showToolActivity)
        out["${COMPOSE_PREFIX}keep_alive"] = BackupPref.BoolPref(settings.keepAliveDuringTurns)
        out["${COMPOSE_PREFIX}haptics"] = BackupPref.BoolPref(settings.haptics)
        settings.defaultModel?.let { out["${COMPOSE_PREFIX}default_model"] = BackupPref.StringPref(it) }
        return out
    }

    /** What an import changes. Null fields are left alone. */
    data class Plan(
        val themeMode: ThemeMode? = null,
        val colorSource: ColorSource? = null,
        val pureBlack: Boolean? = null,
        val textScale: Float? = null,
        val sendOnEnter: Boolean? = null,
        val showReasoning: Boolean? = null,
        val showToolActivity: Boolean? = null,
        val keepAlive: Boolean? = null,
        val haptics: Boolean? = null,
        val defaultModel: String? = null,
        val chatDensity: ChatDensity? = null,
        val showMetadata: Boolean? = null,
        val voice: VoiceChoice? = null,
        val checkOnLaunch: Boolean? = null,
        val skippedVersion: String? = null,
        val notifications: NotificationPrefs? = null,
        val passthrough: Map<String, BackupPref> = emptyMap(),
        val applied: Int = 0,
        val kept: Int = 0,
        val skipped: Int = 0,
    )

    fun plan(prefs: Map<String, BackupPref>): Plan {
        var p = Plan()
        var applied = 0
        var skipped = 0
        val passthrough = LinkedHashMap<String, BackupPref>()
        fun str(k: String) = (prefs[k] as? BackupPref.StringPref)?.value
        fun bool(k: String) = (prefs[k] as? BackupPref.BoolPref)?.value

        for ((key, value) in prefs) {
            val ok: Boolean = when (key) {
                "theme_mode" -> str(key)?.let { s ->
                    p = p.copy(themeMode = when (s) { "dark" -> ThemeMode.Dark; "light" -> ThemeMode.Light; else -> ThemeMode.System })
                } != null
                "appearance_color_source" -> str(key)?.let { p = p.copy(colorSource = ColorSource.fromStorage(it)) } != null
                "appearance_pure_black" -> bool(key)?.let { p = p.copy(pureBlack = it) } != null
                "app_text_size_preference" -> str(key)?.let { s ->
                    // An exact Compose scale, if present, wins below.
                    if (prefs["${COMPOSE_PREFIX}text_scale"] == null) p = p.copy(textScale = textSizeToScale(s) ?: 1f)
                } != null
                "chat_density" -> str(key)?.let { p = p.copy(chatDensity = ChatDensity.fromStorage(it)) } != null
                "verbose_mode" -> bool(key)?.let { p = p.copy(showMetadata = it) } != null
                "voice_name" -> str(key)?.let { name ->
                    p = p.copy(voice = if (name.isEmpty()) VoiceChoice() else VoiceChoice(name, str("voice_locale")))
                } != null
                "voice_locale" -> value is BackupPref.StringPref
                "app_update_check_on_launch_v1" -> bool(key)?.let { p = p.copy(checkOnLaunch = it) } != null
                "app_update_skipped_version_v1" -> str(key)?.let { p = p.copy(skippedVersion = it) } != null
                "hermes_notification_prefs" -> str(key)?.let { p = p.copy(notifications = NotificationPrefs.fromJson(it)) } != null
                "${COMPOSE_PREFIX}text_scale" -> (value as? BackupPref.DoublePref)?.value?.let {
                    p = p.copy(textScale = it.toFloat().coerceIn(0.85f, 1.3f))
                } != null
                "${COMPOSE_PREFIX}send_on_enter" -> bool(key)?.let { p = p.copy(sendOnEnter = it) } != null
                "${COMPOSE_PREFIX}show_reasoning" -> bool(key)?.let { p = p.copy(showReasoning = it) } != null
                "${COMPOSE_PREFIX}show_tool_activity" -> bool(key)?.let { p = p.copy(showToolActivity = it) } != null
                "${COMPOSE_PREFIX}keep_alive" -> bool(key)?.let { p = p.copy(keepAlive = it) } != null
                "${COMPOSE_PREFIX}haptics" -> bool(key)?.let { p = p.copy(haptics = it) } != null
                "${COMPOSE_PREFIX}default_model" -> str(key)?.let { p = p.copy(defaultModel = it) } != null
                else -> {
                    if (isFlutterBackedUpKey(key)) passthrough[key] = value
                    false
                }
            }
            if (ok) applied++ else if (key !in passthrough) skipped++
        }
        return p.copy(passthrough = passthrough, applied = applied, kept = passthrough.size, skipped = skipped)
    }
}
