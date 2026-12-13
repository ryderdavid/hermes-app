package com.ryderdavid.hermes.data.backup

import com.ryderdavid.hermes.AppContainer
import com.ryderdavid.hermes.BuildConfig
import com.ryderdavid.hermes.core.model.Connection
import com.ryderdavid.hermes.core.model.ConnectionSecrets
import com.ryderdavid.hermes.data.prefs.ClientPreferences
import com.ryderdavid.hermes.data.spaces.ChatSpacesBackup
import com.ryderdavid.hermes.data.spaces.SessionSourcesPreference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import java.time.Instant
import java.time.temporal.ChronoUnit

/** How a restored backup treats connections already on the device (Flutter `ConfigImportMode`). */
enum class ImportMode { Merge, Replace }

data class ImportResult(
    val added: Int,
    val updated: Int,
    val removed: Int,
    val settingsApplied: Int,
    val settingsKept: Int,
) {
    /** One line for the screen, in the Flutter client's words. */
    val summary: String
        get() {
            val parts = buildList {
                if (added > 0) add("$added added")
                if (updated > 0) add("$updated updated")
                if (removed > 0) add("$removed removed")
            }
            val connections = if (parts.isEmpty()) "No connection changes" else "Connections: " + parts.joinToString(", ")
            return "$connections · $settingsApplied settings restored"
        }
}

/**
 * Builds and applies encrypted configuration backups: every saved connection
 * with its secrets, plus settings (see [BackupPreferences] for the mapping).
 */
class ConfigBackupService(private val container: AppContainer) {
    private val client = ClientPreferences(container.context)

    suspend fun exportEncrypted(passphrase: String): String = withContext(Dispatchers.Default) {
        val repo = container.connections
        val connections = repo.connections.first().map { c ->
            val s = repo.secrets(c.id)
            BackupConnection(
                id = c.id, label = c.label, host = c.host, port = c.port, apiKey = s.apiKey, useHttps = c.useHttps,
                gatewayPrefix = c.gatewayPrefix, dashboardPrefix = c.dashboardPrefix, dashboardProxied = c.dashboardProxied,
                desktopGatewayUrl = c.desktopGatewayUrl, dashboardPort = c.dashboardPort,
                dashboardUsername = c.dashboardUsername, dashboardPassword = s.dashboardPassword,
                dashboardSessionToken = s.dashboardSessionToken, gatewayProfile = c.gatewayProfile,
            )
        }
        val prefs = BackupPreferences.export(container.preferences.settings.first(), client.current(), readPassthrough() + liveSharedPrefs())
        val backup = ConfigBackup(
            createdAt = Instant.now().truncatedTo(ChronoUnit.MILLIS).toString(),
            appVersion = BuildConfig.VERSION_NAME + "+" + BuildConfig.VERSION_CODE,
            connections = connections,
            preferences = prefs,
        )
        ConfigBackupCodec.encrypt(backup, passphrase)
    }

    /** Decrypts first (nothing changes on a wrong passphrase), then applies. */
    suspend fun importEncrypted(contents: String, passphrase: String, mode: ImportMode): ImportResult {
        val backup = withContext(Dispatchers.Default) { ConfigBackupCodec.decrypt(contents, passphrase) }
        val repo = container.connections
        val existing = repo.connections.first().map { it.id }.toSet()
        val incomingIds = backup.connections.map { it.id }.toSet()
        val added = backup.connections.count { it.id !in existing }
        val updated = backup.connections.size - added
        val removed = if (mode == ImportMode.Replace) (existing - incomingIds).size else 0
        val active = container.workspace.value?.connection?.id
        val activeBefore = active?.let { repo.resolve(it) }

        try {
            repo.importConnections(backup.connections.map { it.toConnection() to ConnectionSecrets(it.apiKey, it.dashboardPassword, it.dashboardSessionToken) }, mode == ImportMode.Replace)
        } catch (_: Exception) {
            throw ConfigBackupException("The connections could not be saved securely on this device.")
        }

        val plan = BackupPreferences.plan(backup.preferences)
        apply(plan)

        // The open server reconnects only if the backup changed it, and goes if it was removed.
        if (active != null) {
            when {
                active in incomingIds -> if (repo.resolve(active) != activeBefore) container.reopen(active)
                mode == ImportMode.Replace -> container.closeWorkspace()
            }
        }
        return ImportResult(added, updated, removed, plan.applied, plan.kept)
    }

    private suspend fun apply(plan: BackupPreferences.Plan) {
        val p = container.preferences
        plan.themeMode?.let { p.setThemeMode(it) }
        plan.colorSource?.let { p.setColorSource(it) }
        plan.pureBlack?.let { p.setPureBlack(it) }
        plan.textScale?.let { p.setTextScale(it) }
        plan.sendOnEnter?.let { p.setSendOnEnter(it) }
        plan.showReasoning?.let { p.setShowReasoning(it) }
        plan.showToolActivity?.let { p.setShowToolActivity(it) }
        plan.keepAlive?.let { p.setKeepAlive(it) }
        plan.haptics?.let { p.setHaptics(it) }
        plan.defaultModel?.let { p.setDefaultModel(it) }
        plan.chatDensity?.let { client.setChatDensity(it) }
        plan.showMetadata?.let { client.setShowMessageMetadata(it) }
        plan.voice?.let { client.setVoice(it) }
        plan.checkOnLaunch?.let { client.setCheckUpdatesOnLaunch(it) }
        plan.skippedVersion?.let { client.setSkippedUpdateVersion(it) }
        plan.notifications?.let { client.setNotifications(it) }
        val merged = readPassthrough() + plan.passthrough
        client.setPassthrough(if (merged.isEmpty()) null else encodePrefs(merged))
        applySharedPrefs(plan.passthrough)
    }

    /** Session-source filters and chat spaces, read live from their own stores (same keys as Flutter). */
    private suspend fun liveSharedPrefs(): Map<String, BackupPref> = buildMap {
        SessionSourcesPreference.get(container.context).all().forEach { (id, set) ->
            put(SessionSourcesPreference.PREFIX + id, BackupPref.StringListPref(set.sorted()))
        }
        ChatSpacesBackup.all(container.context).forEach { (key, json) -> put(key, BackupPref.StringPref(json)) }
    }

    private suspend fun applySharedPrefs(prefs: Map<String, BackupPref>) {
        val sources = SessionSourcesPreference.get(container.context)
        prefs.forEach { (key, value) ->
            when {
                key.startsWith(SessionSourcesPreference.PREFIX) && value is BackupPref.StringListPref ->
                    sources.replace(key.removePrefix(SessionSourcesPreference.PREFIX), value.value.toSet())
                key.startsWith(ChatSpacesBackup.PREFIX) && value is BackupPref.StringPref ->
                    ChatSpacesBackup.put(container.context, key, value.value)
            }
        }
    }

    private suspend fun readPassthrough(): Map<String, BackupPref> = client.passthrough()?.let { raw ->
        runCatching {
            // Reuse the backup's own tagged-value format for the stored copy.
            val wrapper = ConfigBackup.fromJson(
                BackupJson.parseToJsonElement(
                    """{"format":"${ConfigBackup.FORMAT}","version":1,"connections":[],"preferences":$raw}""",
                ) as JsonObject,
            )
            wrapper.preferences
        }.getOrNull()
    } ?: emptyMap()

    private fun encodePrefs(prefs: Map<String, BackupPref>): String {
        val json = ConfigBackup("", "", emptyList(), prefs).toJson()["preferences"]!!
        return BackupJson.encodeToString(kotlinx.serialization.json.JsonElement.serializer(), json)
    }
}

internal fun BackupConnection.toConnection() = Connection(
    id = id,
    label = label,
    host = host,
    port = port,
    useHttps = useHttps,
    dashboardPort = dashboardPort,
    gatewayPrefix = gatewayPrefix,
    dashboardPrefix = dashboardPrefix,
    dashboardProxied = dashboardProxied,
    desktopGatewayUrl = desktopGatewayUrl,
    dashboardUsername = dashboardUsername,
    gatewayProfile = gatewayProfile,
)
