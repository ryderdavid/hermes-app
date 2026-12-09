package com.ryderdavid.hermes.data.spaces

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.ryderdavid.hermes.core.json.HermesJson
import com.ryderdavid.hermes.core.json.obj
import com.ryderdavid.hermes.core.model.Session
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import kotlinx.serialization.json.addJsonObject
import java.util.UUID

/*
 * Chat spaces: local, per-server folders for chats (Flutter
 * lib/core/services/chat_space_store.dart). They live on this device only;
 * Projects are the server-side successor, and the Projects screen offers to
 * move spaces into projects.
 */

data class ChatSpace(val id: String, val name: String, val createdAt: Long)

sealed interface ChatSpaceScope {
    data object All : ChatSpaceScope
    data object Unassigned : ChatSpaceScope
    data class Space(val id: String) : ChatSpaceScope
}

data class ChatSpaceState(val spaces: List<ChatSpace> = emptyList(), val assignments: Map<String, String> = emptyMap()) {
    fun spaceIdForSession(sessionId: String): String? = assignments[sessionId]

    fun spaceName(id: String?): String? = spaces.firstOrNull { it.id == id }?.name

    fun sessionsFor(sessions: List<Session>, scope: ChatSpaceScope): List<Session> = sessions.filter { s ->
        val assigned = assignments[s.id]
        when (scope) {
            ChatSpaceScope.All -> true
            ChatSpaceScope.Unassigned -> assigned == null
            is ChatSpaceScope.Space -> assigned == scope.id
        }
    }

    /** Newest start time among the space's chats, in epoch seconds (Flutter compares `startedAt`). */
    fun latestActivityFor(sessions: List<Session>, spaceId: String): Double? =
        sessions.filter { assignments[it.id] == spaceId }.mapNotNull { it.startedAt ?: it.sortTime }.maxOrNull()

    fun label(scope: ChatSpaceScope): String = when (scope) {
        ChatSpaceScope.All -> "All chats"
        ChatSpaceScope.Unassigned -> "Unassigned"
        is ChatSpaceScope.Space -> spaceName(scope.id) ?: "Space"
    }
}

/** Same JSON as the Flutter store (`{"spaces":[{id,name,created_at}],"assignments":{session:space}}`). */
object ChatSpaceCodec {
    fun decode(raw: String?): ChatSpaceState {
        if (raw.isNullOrEmpty()) return ChatSpaceState()
        return try {
            val map = HermesJson.parseToJsonElement(raw).obj ?: return ChatSpaceState()
            val rawSpaces = map["spaces"] as? JsonArray ?: return ChatSpaceState()
            val rawAssignments = map["assignments"].obj ?: return ChatSpaceState()
            val spaces = rawSpaces.map { v ->
                val o = v.obj ?: throw IllegalArgumentException()
                val id = (o["id"] as? JsonPrimitive)?.takeIf { it.isString }?.content
                val name = (o["name"] as? JsonPrimitive)?.takeIf { it.isString }?.content
                val created = (o["created_at"] as? JsonPrimitive)?.takeIf { !it.isString }?.longOrNull
                if (id.isNullOrEmpty() || name.isNullOrBlank() || created == null) throw IllegalArgumentException()
                ChatSpace(id, name.trim(), created)
            }
            val known = spaces.map { it.id }.toSet()
            val assignments = rawAssignments.mapNotNull { (k, v) ->
                val space = (v as? JsonPrimitive)?.takeIf { it.isString }?.content
                if (space != null && space in known) k to space else null
            }.toMap()
            ChatSpaceState(spaces, assignments)
        } catch (_: Exception) {
            // A corrupt store reads as empty, like the Flutter client: never crash the chat list.
            ChatSpaceState()
        }
    }

    fun encode(state: ChatSpaceState): String = HermesJson.encodeToString(
        kotlinx.serialization.json.JsonObject.serializer(),
        buildJsonObject {
            putJsonArray("spaces") {
                state.spaces.forEach { s -> addJsonObject { put("id", s.id); put("name", s.name); put("created_at", s.createdAt) } }
            }
            putJsonObject("assignments") { state.assignments.forEach { (k, v) -> put(k, v) } }
        },
    )

    /** A space name: 1–80 characters, one line. Throws with a message the person can read. */
    fun normalizeName(value: String): String {
        val n = value.trim()
        require(n.isNotEmpty() && n.length <= 80 && '\u0000' !in n && !n.contains('\n') && !n.contains('\r')) {
            "Space name must be 1–80 characters"
        }
        return n
    }

    fun create(state: ChatSpaceState, name: String, id: String = UUID.randomUUID().toString(), now: Long = System.currentTimeMillis()): Pair<ChatSpaceState, ChatSpace> {
        val n = normalizeName(name)
        require(state.spaces.none { it.name.equals(n, ignoreCase = true) }) { "A space with this name already exists" }
        val space = ChatSpace(id, n, now)
        return state.copy(spaces = state.spaces + space) to space
    }

    fun rename(state: ChatSpaceState, id: String, name: String): ChatSpaceState {
        val n = normalizeName(name)
        require(state.spaces.any { it.id == id }) { "Unknown chat space" }
        require(state.spaces.none { it.id != id && it.name.equals(n, ignoreCase = true) }) { "A space with this name already exists" }
        return state.copy(spaces = state.spaces.map { if (it.id == id) it.copy(name = n) else it })
    }

    fun assign(state: ChatSpaceState, sessionId: String, spaceId: String?): ChatSpaceState {
        require(sessionId.isNotBlank()) { "No chat to move" }
        require(spaceId == null || state.spaces.any { it.id == spaceId }) { "Unknown chat space" }
        return state.copy(assignments = if (spaceId == null) state.assignments - sessionId else state.assignments + (sessionId to spaceId))
    }
}

private val Context.spacesStore: DataStore<Preferences> by preferencesDataStore("chat_spaces")

/** Raw access to every server's stored spaces JSON (Flutter key `chat_spaces_v1_<id>`), for backups. */
object ChatSpacesBackup {
    const val PREFIX = "chat_spaces_v1_"

    suspend fun all(context: Context): Map<String, String> =
        context.applicationContext.spacesStore.data.first().asMap()
            .mapNotNull { (k, v) -> if (k.name.startsWith(PREFIX) && v is String) k.name to v else null }.toMap()

    suspend fun put(context: Context, key: String, json: String) {
        require(key.startsWith(PREFIX))
        context.applicationContext.spacesStore.edit { it[stringPreferencesKey(key)] = json }
    }
}

/** One server's spaces, persisted in DataStore; [scope] is the Chats screen's current filter (in memory). */
class ChatSpaceStore(private val store: DataStore<Preferences>, val connectionId: String) {
    private val key = stringPreferencesKey("chat_spaces_v1_$connectionId")

    val state: Flow<ChatSpaceState> = store.data.map { ChatSpaceCodec.decode(it[key]) }.distinctUntilChanged()

    private val _scope = MutableStateFlow<ChatSpaceScope>(ChatSpaceScope.All)
    val scope: StateFlow<ChatSpaceScope> = _scope.asStateFlow()

    fun selectScope(scope: ChatSpaceScope) {
        _scope.value = scope
    }

    suspend fun load(): ChatSpaceState = state.first()

    private suspend fun update(block: (ChatSpaceState) -> ChatSpaceState) {
        store.edit { p -> p[key] = ChatSpaceCodec.encode(block(ChatSpaceCodec.decode(p[key]))) }
    }

    suspend fun createSpace(name: String): ChatSpace {
        var created: ChatSpace? = null
        update { s -> ChatSpaceCodec.create(s, name).also { created = it.second }.first }
        return created!!
    }

    suspend fun renameSpace(id: String, name: String) = update { ChatSpaceCodec.rename(it, id, name) }

    suspend fun assignSession(sessionId: String, spaceId: String?) = update { ChatSpaceCodec.assign(it, sessionId, spaceId) }

    companion object {
        private val stores = mutableMapOf<String, ChatSpaceStore>()

        /** One store per server per process, so the scope survives leaving the Chats screen. */
        @Synchronized
        fun get(context: Context, connectionId: String): ChatSpaceStore =
            stores.getOrPut(connectionId) { ChatSpaceStore(context.applicationContext.spacesStore, connectionId) }
    }
}

// ---- Session sources filter (Flutter settings `_SessionSourcesFilter`) ----

/** Session sources the gateway records, with plain labels. Unknown sources are always shown. */
val KnownSessionSources: List<Pair<String, String>> = listOf(
    "acp" to "Autonomous agents",
    "api_server" to "External API clients",
    "cli" to "Command-line chats",
    "cron" to "Scheduled tasks",
    "desktop" to "Desktop app",
    "discord" to "Discord chats",
    "gateway" to "Gateway API access",
    "mobile" to "Phone or tablet",
    "signal" to "Signal messages",
    "slack" to "Slack chats",
    "telegram" to "Telegram messages",
    "tool" to "Developer tool calls",
    "tui" to "Terminal sessions",
    "whatsapp" to "WhatsApp messages",
)

/** Hides chats whose source the person unticked; a chat with no source always shows. */
fun List<Session>.withoutExcludedSources(excluded: Set<String>): List<Session> =
    if (excluded.isEmpty()) this else filter { it.source == null || it.source !in excluded }

private val Context.sourcesStore: DataStore<Preferences> by preferencesDataStore("session_sources")

/** Per-server set of excluded sources (Flutter key `excluded_session_sources_<id>`). */
class SessionSourcesPreference(private val store: DataStore<Preferences>) {
    private fun key(connectionId: String) = stringSetPreferencesKey("excluded_session_sources_$connectionId")

    fun excluded(connectionId: String): Flow<Set<String>> = store.data.map { it[key(connectionId)].orEmpty() }.distinctUntilChanged()

    suspend fun setVisible(connectionId: String, source: String, visible: Boolean) {
        store.edit { p ->
            val current = p[key(connectionId)].orEmpty()
            p[key(connectionId)] = if (visible) current - source else current + source
        }
    }

    /** Every server's excluded set, keyed by connection id (for backups). */
    suspend fun all(): Map<String, Set<String>> = store.data.first().asMap().mapNotNull { (k, v) ->
        val id = k.name.removePrefix(PREFIX).takeIf { k.name.startsWith(PREFIX) } ?: return@mapNotNull null
        @Suppress("UNCHECKED_CAST")
        (v as? Set<String>)?.let { id to it }
    }.toMap()

    suspend fun replace(connectionId: String, excluded: Set<String>) {
        store.edit { it[key(connectionId)] = excluded }
    }

    companion object {
        const val PREFIX = "excluded_session_sources_"
        fun get(context: Context) = SessionSourcesPreference(context.applicationContext.sourcesStore)
    }
}
