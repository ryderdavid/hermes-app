package com.ryderdavid.hermes.data.chat

import android.content.Context
import com.ryderdavid.hermes.core.model.TranscriptItem
import com.ryderdavid.hermes.core.network.HttpException
import com.ryderdavid.hermes.data.workspace.Workspace
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/**
 * Bead -> chat links saved on this phone when "Work in chat" started a chat
 * (openspec: work-in-chat-reopens-bead-chat). Keyed per server connection.
 */
interface BeadChatLinkStore {
    fun get(connectionId: String, beadId: String): String?
    fun put(connectionId: String, beadId: String, sessionId: String)
    fun remove(connectionId: String, beadId: String)
}

object BeadChatLinks {
    @Volatile var installed: BeadChatLinkStore = MemoryBeadChatLinkStore()
}

private fun linkKey(connectionId: String, beadId: String) = "$connectionId|$beadId"

class MemoryBeadChatLinkStore : BeadChatLinkStore {
    private val links = ConcurrentHashMap<String, String>()
    override fun get(connectionId: String, beadId: String) = links[linkKey(connectionId, beadId)]
    override fun put(connectionId: String, beadId: String, sessionId: String) { links[linkKey(connectionId, beadId)] = sessionId }
    override fun remove(connectionId: String, beadId: String) { links.remove(linkKey(connectionId, beadId)) }
}

class SharedPrefsBeadChatLinkStore(context: Context) : BeadChatLinkStore {
    private val prefs = context.applicationContext.getSharedPreferences("hermes_bead_chat_links", Context.MODE_PRIVATE)
    override fun get(connectionId: String, beadId: String): String? = prefs.getString(linkKey(connectionId, beadId), null)
    override fun put(connectionId: String, beadId: String, sessionId: String) = prefs.edit().putString(linkKey(connectionId, beadId), sessionId).apply()
    override fun remove(connectionId: String, beadId: String) = prefs.edit().remove(linkKey(connectionId, beadId)).apply()
}

/** A chat the server's search returned for a bead id. [lastActive] is epoch seconds. */
data class BeadChatCandidate(
    val sessionId: String,
    val lastActive: Double?,
    val source: String? = null,
    val archived: Boolean = false,
)

/** Session sources that are not chats the owner works in (Kanban workers, cron runs, subagents). */
private val NON_CHAT_SOURCES = setOf("kanban", "cron", "subagent")

/**
 * Finds the chat already working on a bead: the saved link, else the most recently active server
 * chat whose tool calls claimed it ([claimedBeadIds]); null means "open a new chat".
 */
class BeadChatResolver(
    private val links: BeadChatLinkStore,
    private val connectionId: String,
    private val search: suspend (String) -> List<BeadChatCandidate>,
    private val claimedBeads: suspend (String) -> List<String>,
    /** False only when the server says the chat is gone; unknown counts as present. */
    private val exists: suspend (String) -> Boolean,
) {
    suspend fun resolve(beadId: String): String? {
        links.get(connectionId, beadId)?.let { saved ->
            if (attempt { exists(saved) } != false) return saved
            links.remove(connectionId, beadId)
        }
        // Quoted: FTS5 reads a bare `-` as an operator.
        val hits = attempt { search("\"$beadId\"") } ?: return null
        val candidates = hits
            .filter { !it.archived && it.source !in NON_CHAT_SOURCES }
            .distinctBy { it.sessionId }
            .sortedByDescending { it.lastActive ?: 0.0 }
        for (c in candidates) {
            val claimed = attempt { claimedBeads(c.sessionId) } ?: continue
            if (beadId in claimed) {
                links.put(connectionId, beadId, c.sessionId)
                return c.sessionId
            }
        }
        return null
    }

    private suspend fun <T> attempt(block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    companion object {
        private const val PAGE = 200
        private const val MAX_PAGES = 5

        /** The resolver over [workspace]'s server and the installed link store. */
        fun forWorkspace(workspace: Workspace): BeadChatResolver = BeadChatResolver(
            links = BeadChatLinks.installed,
            connectionId = workspace.connection.id,
            search = { q ->
                workspace.dashboard.search(q).map { BeadChatCandidate(it.sessionId, it.lastActive ?: it.startedAt, it.source, it.archived) }
            },
            claimedBeads = { sid ->
                val pages = mutableListOf<List<kotlinx.serialization.json.JsonObject>>()
                var offset = 0
                while (pages.size < MAX_PAGES) {
                    val rows = workspace.api.messages(sid, limit = PAGE, offset = offset)
                    if (rows.isEmpty()) break
                    pages += rows
                    if (rows.size < PAGE) break
                    offset += PAGE
                }
                withContext(Dispatchers.Default) {
                    claimedBeadIds(pages.flatMap { rows -> HistoryMapper.map(rows).filterIsInstance<TranscriptItem.Tools>().flatMap { it.tools } })
                }
            },
            exists = { sid ->
                try {
                    workspace.api.session(sid) != null
                } catch (e: HttpException) {
                    e.code != 404
                }
            },
        )
    }
}
