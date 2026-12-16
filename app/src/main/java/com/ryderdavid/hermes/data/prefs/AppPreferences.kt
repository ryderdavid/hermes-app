package com.ryderdavid.hermes.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore("hermes")

/** Everything the user can set that is not a server. */
data class Settings(
    val appearance: Appearance = Appearance(),
    val sendOnEnter: Boolean = false,
    val showReasoning: Boolean = true,
    val showToolActivity: Boolean = true,
    val notifyOnReply: Boolean = true,
    val keepAliveDuringTurns: Boolean = true,
    val biometricLock: Boolean = false,
    val haptics: Boolean = true,
    val defaultModel: String? = null,
)

class AppPreferences(private val context: Context) {
    private object Keys {
        val themeMode = stringPreferencesKey("theme_mode")
        val colorSource = stringPreferencesKey("color_source")
        val pureBlack = booleanPreferencesKey("pure_black")
        val textScale = floatPreferencesKey("text_scale")
        val homeComposerStyle = stringPreferencesKey("home_composer_style")
        val showNavLabels = booleanPreferencesKey("show_nav_labels")
        val sendOnEnter = booleanPreferencesKey("send_on_enter")
        val showReasoning = booleanPreferencesKey("show_reasoning")
        val showToolActivity = booleanPreferencesKey("show_tool_activity")
        val notifyOnReply = booleanPreferencesKey("notify_on_reply")
        val keepAlive = booleanPreferencesKey("keep_alive")
        val biometricLock = booleanPreferencesKey("biometric_lock")
        val haptics = booleanPreferencesKey("haptics")
        val defaultModel = stringPreferencesKey("default_model")
    }

    val settings: Flow<Settings> = context.dataStore.data.map { p ->
        Settings(
            appearance = Appearance(
                themeMode = p[Keys.themeMode]
                    ?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() }
                    ?: ThemeMode.System,
                colorSource = ColorSource.fromStorage(p[Keys.colorSource]),
                pureBlack = p[Keys.pureBlack] ?: false,
                textScale = (p[Keys.textScale] ?: 1f).coerceIn(0.85f, 1.3f),
                homeComposerStyle = p[Keys.homeComposerStyle]
                    ?.let { runCatching { HomeComposerStyle.valueOf(it) }.getOrNull() }
                    ?: HomeComposerStyle.MorphingFab,
                showNavLabels = p[Keys.showNavLabels] ?: true,
            ),
            sendOnEnter = p[Keys.sendOnEnter] ?: false,
            showReasoning = p[Keys.showReasoning] ?: true,
            showToolActivity = p[Keys.showToolActivity] ?: true,
            notifyOnReply = p[Keys.notifyOnReply] ?: true,
            keepAliveDuringTurns = p[Keys.keepAlive] ?: true,
            biometricLock = p[Keys.biometricLock] ?: false,
            haptics = p[Keys.haptics] ?: true,
            defaultModel = p[Keys.defaultModel],
        )
    }.distinctUntilChanged()

    suspend fun setThemeMode(mode: ThemeMode) = edit { it[Keys.themeMode] = mode.name }
    suspend fun setColorSource(source: ColorSource) = edit { it[Keys.colorSource] = source.storageValue }
    suspend fun setPureBlack(value: Boolean) = edit { it[Keys.pureBlack] = value }
    suspend fun setTextScale(value: Float) = edit { it[Keys.textScale] = value }
    suspend fun setHomeComposerStyle(style: HomeComposerStyle) = edit { it[Keys.homeComposerStyle] = style.name }
    suspend fun setShowNavLabels(value: Boolean) = edit { it[Keys.showNavLabels] = value }
    suspend fun setSendOnEnter(value: Boolean) = edit { it[Keys.sendOnEnter] = value }
    suspend fun setShowReasoning(value: Boolean) = edit { it[Keys.showReasoning] = value }
    suspend fun setShowToolActivity(value: Boolean) = edit { it[Keys.showToolActivity] = value }
    suspend fun setNotifyOnReply(value: Boolean) = edit { it[Keys.notifyOnReply] = value }
    suspend fun setKeepAlive(value: Boolean) = edit { it[Keys.keepAlive] = value }
    suspend fun setBiometricLock(value: Boolean) = edit { it[Keys.biometricLock] = value }
    suspend fun setHaptics(value: Boolean) = edit { it[Keys.haptics] = value }
    suspend fun setDefaultModel(value: String?) = edit {
        if (value == null) it.remove(Keys.defaultModel) else it[Keys.defaultModel] = value
    }

    private suspend fun edit(block: (androidx.datastore.preferences.core.MutablePreferences) -> Unit) {
        context.dataStore.edit(block)
    }

    internal val raw get() = context.dataStore
}
