package com.ryderdavid.hermes.data.chat

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.ryderdavid.hermes.core.json.HermesJson
import com.ryderdavid.hermes.core.json.str
import com.ryderdavid.hermes.core.network.GatewayApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull

/*
 * Turn recovery for the WebSocket gateway, ported from the path the Flutter
 * client runs against stock gateways (chat_screen.dart: pending reattach
 * resync, _holdUnconfirmedSend, _handlePendingReattachTerminalEvent;
 * prompt_send_outcome.dart). A turn whose socket dropped, or whose send got
 * no answer, is settled from the server's stored history; the prompt is
 * never sent again. A small journal of in-flight turns survives process
 * death so a restarted app picks the turn up where it left off.
 *
 * Not ported: the recovery-v2 protocol (session.open, turn.reconcile,
 * client_turn_id, sequence-numbered events). It is fail-closed client code
 * for a gateway capability that the Hermes gateway does not serve.
 */

/**
 * One turn sent from this device and not yet settled. It holds no prompt
 * text: only what is needed to recognise the reply in stored history.
 */
@Serializable
data class JournaledTurn(
    @SerialName("connection_id") val connectionId: String,
    @SerialName("session_id") val sessionId: String,
    @SerialName("submitted_at") val submittedAt: Long,
    /** Highest stored message row id before this prompt; a reply must come after it. */
    val watermark: Long,
    /** Assistant rows without ids before this prompt (gateways that omit row ids). */
    @SerialName("legacy_terminal_count") val legacyTerminalCount: Int,
    /** The send got no answer: wait for history to show the prompt before trusting it. */
    @SerialName("awaiting_user_turn") val awaitingUserTurn: Boolean = false,
) {
    fun isStale(now: Long): Boolean = now - submittedAt > MAX_AGE_MS

    companion object {
        /** A day: past this the server's own retention has dropped the turn. */
        const val MAX_AGE_MS = 24L * 60 * 60 * 1000
    }
}

interface TurnJournal {
    suspend fun all(): List<JournaledTurn>
    suspend fun put(turn: JournaledTurn)
    suspend fun remove(connectionId: String, sessionId: String)
    suspend fun find(connectionId: String, sessionId: String): JournaledTurn? =
        all().firstOrNull { it.connectionId == connectionId && it.sessionId == sessionId }
}

object TurnJournalCodec {
    private val serializer = ListSerializer(JournaledTurn.serializer())

    fun decode(raw: String?, now: Long = System.currentTimeMillis()): List<JournaledTurn> =
        if (raw.isNullOrBlank()) emptyList()
        else runCatching { HermesJson.decodeFromString(serializer, raw) }.getOrDefault(emptyList()).filterNot { it.isStale(now) }

    fun encode(turns: List<JournaledTurn>): String = HermesJson.encodeToString(serializer, turns)

    fun upsert(turns: List<JournaledTurn>, turn: JournaledTurn): List<JournaledTurn> =
        turns.filterNot { it.connectionId == turn.connectionId && it.sessionId == turn.sessionId } + turn
}

class InMemoryTurnJournal(initial: List<JournaledTurn> = emptyList()) : TurnJournal {
    private val lock = Mutex()
    private var turns = initial
    override suspend fun all() = lock.withLock { turns }
    override suspend fun put(turn: JournaledTurn) = lock.withLock { turns = TurnJournalCodec.upsert(turns, turn) }
    override suspend fun remove(connectionId: String, sessionId: String) =
        lock.withLock { turns = turns.filterNot { it.connectionId == connectionId && it.sessionId == sessionId } }
}

private val Context.turnJournalStore: DataStore<Preferences> by preferencesDataStore("turn_journal")

/** The journal on disk (DataStore), so recovery survives the process being killed. */
class DataStoreTurnJournal(context: Context) : TurnJournal {
    private val store = context.applicationContext.turnJournalStore
    private val key = stringPreferencesKey("turns_v1")

    override suspend fun all(): List<JournaledTurn> = TurnJournalCodec.decode(store.data.first()[key])

    override suspend fun put(turn: JournaledTurn) {
        store.edit { p -> p[key] = TurnJournalCodec.encode(TurnJournalCodec.upsert(TurnJournalCodec.decode(p[key]), turn)) }
    }

    override suspend fun remove(connectionId: String, sessionId: String) {
        store.edit { p ->
            p[key] = TurnJournalCodec.encode(TurnJournalCodec.decode(p[key]).filterNot { it.connectionId == connectionId && it.sessionId == sessionId })
        }
    }
}

/** The process's journal; [com.ryderdavid.hermes.AppContainer] installs it, tests pass their own. */
object TurnJournals {
    @Volatile var installed: TurnJournal? = null
}

/**
 * The prompt was written to the gateway but no answer came (the socket
 * closed or the call timed out). The gateway may have accepted, and even
 * finished, the turn: hold it and settle from history, never resend.
 */
class PromptOutcomeUnknown(cause: Throwable) : Exception("Sent, but the gateway did not confirm", cause)

/** Where a chat reads its stored transcript; the gateway REST API in the app, a fake in tests. */
interface ChatHistorySource {
    suspend fun rows(sessionId: String): List<JsonObject>
    suspend fun title(sessionId: String): String?
}

class ApiHistorySource(private val api: GatewayApi) : ChatHistorySource {
    override suspend fun rows(sessionId: String) = api.messages(sessionId, limit = 200)
    override suspend fun title(sessionId: String) = api.session(sessionId)?.title
}

/** The rules for deciding from stored history whether a detached turn has finished. */
object TurnRecovery {
    const val RETRY_BASE_MS = 500L
    const val RETRY_MAX_MS = 30_000L

    /** A stored row's numeric id, or null when the gateway sends none (or a non-numeric one). */
    fun rowId(row: JsonObject): Long? {
        val p = row["id"] as? JsonPrimitive ?: return null
        if (!p.isString) {
            p.longOrNull?.let { return it }
            p.doubleOrNull?.let { d -> if (d.isFinite() && d == Math.floor(d)) return d.toLong() }
            return null
        }
        return p.content.trim().toLongOrNull()
    }

    fun highestRowId(rows: List<JsonObject>): Long = rows.mapNotNull(::rowId).maxOrNull()?.coerceAtLeast(0) ?: 0

    /** A final assistant row: an assistant (or agent) row that asks for no tools. */
    fun isTerminalAssistant(row: JsonObject): Boolean {
        val role = row.str("role")
        if (role != "assistant" && role != "agent") return false
        val calls = row["tool_calls"] as? JsonArray
        return calls == null || calls.isEmpty()
    }

    private fun hasContent(row: JsonObject): Boolean = when (val c = row["content"]) {
        is JsonPrimitive -> c.isString && c.content.isNotEmpty()
        is JsonArray -> c.isNotEmpty()
        else -> false
    }

    fun legacyTerminalCount(rows: List<JsonObject>): Int =
        rows.count { rowId(it) == null && isTerminalAssistant(it) && hasContent(it) }

    /**
     * Whether history holds a final assistant row newer than [watermark].
     * Gateways without row ids fall back to counting id-less final rows: it
     * may wait longer, but never takes an old row or a tool step as the reply.
     */
    fun hasTerminalAssistantAfter(rows: List<JsonObject>, watermark: Long, legacyWatermark: Int): Boolean {
        var legacy = 0
        for (row in rows) {
            if (!isTerminalAssistant(row)) continue
            val id = rowId(row)
            if (id != null) {
                if (id > watermark) return true
            } else if (hasContent(row)) {
                legacy++
            }
        }
        return legacy > legacyWatermark
    }

    /** Whether the unconfirmed prompt reached the gateway; history without row ids cannot say, so it is trusted. */
    fun hasUserTurnAfter(rows: List<JsonObject>, watermark: Long): Boolean {
        var sawId = false
        for (row in rows) {
            val id = rowId(row) ?: continue
            sawId = true
            if (row.str("role") == "user" && id > watermark) return true
        }
        return !sawId
    }

    /** 0.5 s, doubling per attempt, capped at 30 s. */
    fun retryDelayMs(attempt: Int): Long {
        var ms = RETRY_BASE_MS
        repeat(attempt.coerceAtLeast(0)) {
            ms *= 2
            if (ms >= RETRY_MAX_MS) return RETRY_MAX_MS
        }
        return ms
    }
}

/** Opens a chat for every journaled turn on this server, so recovery (and its notification) runs unprompted. */
fun recoverJournaledTurns(workspace: com.ryderdavid.hermes.data.workspace.Workspace) {
    val journal = TurnJournals.installed ?: return
    if (workspace.socket == null) return
    workspace.scope.launch {
        val turns = runCatching { journal.all() }.getOrDefault(emptyList()).filter { it.connectionId == workspace.connection.id }
        turns.forEach { workspace.chat(it.sessionId) }
    }
}
