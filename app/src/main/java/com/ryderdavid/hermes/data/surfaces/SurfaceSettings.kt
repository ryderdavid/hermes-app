package com.ryderdavid.hermes.data.surfaces

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.ryderdavid.hermes.core.network.ClientCapabilities
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.surfaceStore: DataStore<Preferences> by preferencesDataStore("surfaces")

data class SurfacePrefs(
    /** "Let Hermes show interactive cards". Off by default, as in the Flutter app. */
    val enabled: Boolean = false,
    /** Developer setting: a long-press on a card opens its envelope. */
    val inspector: Boolean = false,
    /** The MCP servers whose app views this phone may run. Empty by default. */
    val mcpAppServers: Set<String> = emptySet(),
)

/**
 * The surface settings (Flutter `surfaces_preference.dart`,
 * `mcp_app_preference.dart`). Read when a socket connects: a change to what
 * the app advertises takes effect from the next connection, while turning
 * cards or an MCP server off hides them at once.
 */
class SurfaceSettings(private val context: Context) {
    private object Keys {
        val enabled = booleanPreferencesKey("ui_surfaces_enabled")
        val inspector = booleanPreferencesKey("ui_surface_inspector_enabled")
        val mcpServers = stringSetPreferencesKey("mcp_app_servers")
    }

    val prefs: Flow<SurfacePrefs> = context.surfaceStore.data.map { p ->
        SurfacePrefs(
            enabled = p[Keys.enabled] ?: false,
            inspector = p[Keys.inspector] ?: false,
            mcpAppServers = p[Keys.mcpServers].orEmpty().map { it.trim() }.filter { it.isNotEmpty() }.toSet(),
        )
    }.distinctUntilChanged()

    suspend fun setEnabled(value: Boolean) = context.surfaceStore.edit { it[Keys.enabled] = value }
    suspend fun setInspector(value: Boolean) = context.surfaceStore.edit { it[Keys.inspector] = value }

    suspend fun setMcpServer(server: String, enabled: Boolean) = context.surfaceStore.edit { p ->
        val name = server.trim()
        if (name.isEmpty()) return@edit
        val now = p[Keys.mcpServers].orEmpty()
        p[Keys.mcpServers] = if (enabled) now + name else now - name
    }

    /** Registers the `surfaces` key of `client.capabilities`: present only while cards are on. */
    fun install(): SurfaceSettings {
        ClientCapabilities.register("surfaces") {
            val p = prefs.first()
            if (p.enabled) SurfaceClientCapabilities.advertisement(p.mcpAppServers) else null
        }
        return this
    }
}
