package com.ryderdavid.hermes.data.connections

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.ryderdavid.hermes.core.json.HermesJson
import com.ryderdavid.hermes.core.model.Connection
import com.ryderdavid.hermes.core.model.ConnectionSecrets
import com.ryderdavid.hermes.core.model.ResolvedConnection
import com.ryderdavid.hermes.data.secure.SecretBox
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer

private val Context.connectionStore: DataStore<Preferences> by preferencesDataStore("connections")

@Serializable
private data class SealedSecrets(val apiKey: String = "", val dashboardPassword: String? = null, val dashboardSessionToken: String? = null) {
    fun toSecrets() = ConnectionSecrets(apiKey, dashboardPassword, dashboardSessionToken)

    companion object {
        fun of(s: ConnectionSecrets) = SealedSecrets(s.apiKey, s.dashboardPassword, s.dashboardSessionToken)
    }
}

/**
 * Saved gateways. Metadata is plain JSON; each connection's secrets are one
 * JSON blob sealed by [SecretBox] under `secret.<id>`.
 */
class ConnectionRepository(
    private val context: Context,
    private val box: SecretBox = SecretBox(),
) {
    private val listKey = stringPreferencesKey("saved_connections")
    private val lastKey = stringPreferencesKey("last_connection_id")
    private fun secretKey(id: String) = stringPreferencesKey("secret.$id")
    private val serializer = ListSerializer(Connection.serializer())

    val connections: Flow<List<Connection>> = context.connectionStore.data
        .map { p -> decode(p[listKey]) }
        .distinctUntilChanged()

    val lastConnectionId: Flow<String?> = context.connectionStore.data.map { it[lastKey] }.distinctUntilChanged()

    private fun decode(raw: String?): List<Connection> =
        raw?.let { runCatching { HermesJson.decodeFromString(serializer, it) }.getOrNull() } ?: emptyList()

    suspend fun get(id: String): Connection? = connections.first().firstOrNull { it.id == id }

    suspend fun resolve(id: String): ResolvedConnection? {
        val connection = get(id) ?: return null
        return ResolvedConnection(connection, secrets(id))
    }

    suspend fun secrets(id: String): ConnectionSecrets = withContext(Dispatchers.IO) {
        val sealed = context.connectionStore.data.first()[secretKey(id)] ?: return@withContext ConnectionSecrets()
        val json = box.open(sealed) ?: return@withContext ConnectionSecrets()
        val s = runCatching { HermesJson.decodeFromString(SealedSecrets.serializer(), json) }.getOrNull()
        s?.toSecrets() ?: ConnectionSecrets()
    }

    /** Inserts or replaces [connection]; a new one goes first. Null secrets keep the stored ones. */
    suspend fun save(connection: Connection, secrets: ConnectionSecrets?) = withContext(Dispatchers.IO) {
        val sealed = secrets?.let {
            box.seal(HermesJson.encodeToString(SealedSecrets.serializer(), SealedSecrets.of(it)))
        }
        context.connectionStore.edit { p ->
            val list = decode(p[listKey]).toMutableList()
            val index = list.indexOfFirst { it.id == connection.id }
            if (index >= 0) list[index] = connection else list.add(0, connection)
            p[listKey] = HermesJson.encodeToString(serializer, list)
            if (sealed != null) p[secretKey(connection.id)] = sealed
        }
    }

    suspend fun delete(id: String) {
        context.connectionStore.edit { p ->
            p[listKey] = HermesJson.encodeToString(serializer, decode(p[listKey]).filterNot { it.id == id })
            p.remove(secretKey(id))
            if (p[lastKey] == id) p.remove(lastKey)
        }
    }

    suspend fun setLast(id: String) {
        context.connectionStore.edit { it[lastKey] = id }
    }

    /**
     * Applies restored connections in one write, as the Flutter client's
     * `importConnections` does: the incoming ones first, in their order, then
     * (unless [replaceExisting]) the ones already here that the backup lacks.
     * Replaced or removed connections lose their old secrets.
     */
    suspend fun importConnections(incoming: List<Pair<Connection, ConnectionSecrets>>, replaceExisting: Boolean) = withContext(Dispatchers.IO) {
        val sealed = incoming.associate { (c, s) ->
            c.id to box.seal(HermesJson.encodeToString(SealedSecrets.serializer(), SealedSecrets.of(s)))
        }
        context.connectionStore.edit { p ->
            val current = decode(p[listKey])
            val incomingIds = incoming.map { it.first.id }.toSet()
            val kept = if (replaceExisting) emptyList() else current.filterNot { it.id in incomingIds }
            if (replaceExisting) {
                current.filterNot { it.id in incomingIds }.forEach { p.remove(secretKey(it.id)) }
                if (p[lastKey] != null && p[lastKey] !in incomingIds) p.remove(lastKey)
            }
            p[listKey] = HermesJson.encodeToString(serializer, incoming.map { it.first } + kept)
            sealed.forEach { (id, value) -> p[secretKey(id)] = value }
        }
    }
}
