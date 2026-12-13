package com.ryderdavid.hermes.data.kanban

import androidx.compose.runtime.Immutable
import com.ryderdavid.hermes.core.json.obj
import com.ryderdavid.hermes.core.network.HttpException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/*
 * The beads-bridge plugin (ours, `~/Code/HomeAgentic/hermes-beads-bridge`): it turns ready beads
 * into Kanban cards and keeps each bead in step with its card. It is optional. On a server without
 * it every read answers "absent", which means "show no bead information", never an error.
 */

private fun JsonElement?.text(): String? =
    (this as? JsonPrimitive)?.takeIf { it !is JsonNull && it.isString }?.content?.takeIf { it.isNotBlank() }

/** How a card's bead stands, as the bridge's link records it (no `bd` call). */
enum class BeadState { Open, InProgress, Blocked, Closed, Other }

/** The bridge's link state (carded, claimed, completed, blocked) or a live `bd` status. */
fun beadStateOf(value: String?): BeadState = when (value) {
    "carded", "open" -> BeadState.Open
    "claimed", "in_progress" -> BeadState.InProgress
    "blocked" -> BeadState.Blocked
    "completed", "closed" -> BeadState.Closed
    else -> BeadState.Other
}

/** One card ↔ bead link (`GET /links`). */
@Immutable
data class BeadLink(
    val taskId: String,
    val beadId: String,
    val board: String?,
    /** The bridge's state: carded, claimed, completed, blocked. */
    val linkState: String?,
    val lastNote: String? = null,
    val lastError: String? = null,
) {
    val state: BeadState get() = beadStateOf(linkState)

    companion object {
        fun parse(o: JsonObject): BeadLink? {
            val task = o["task_id"].text() ?: return null
            val bead = o["bead_id"].text() ?: return null
            return BeadLink(task, bead, o["board"].text(), o["state"].text(), o["last_note"].text(), o["last_error"].text())
        }
    }
}

/** The beads a board's cards came from, or "the bridge is not on this server". */
sealed interface BoardBeads {
    fun forTask(taskId: String): BeadLink? = null

    /** No bridge (or it could not answer): show nothing about beads. */
    data object Absent : BoardBeads

    @Immutable
    data class Present(val byTask: Map<String, BeadLink>) : BoardBeads {
        override fun forTask(taskId: String) = byTask[taskId]
    }
}

@Immutable
data class BeadComment(val author: String?, val text: String, val createdAt: String?)

/** The live bead behind one card (`GET /cards/{task_id}`: the link and `bd show`). */
@Immutable
data class CardBead(
    val link: BeadLink,
    val title: String? = null,
    /** The bead's own status from `bd` (open, in_progress, blocked, closed); null when `bd` failed. */
    val status: String? = null,
    val assignee: String? = null,
    val closeReason: String? = null,
    val comments: List<BeadComment> = emptyList(),
    /** Why the live read failed, when it did; the link still says what the bridge last did. */
    val beadError: String? = null,
) {
    val state: BeadState get() = status?.let(::beadStateOf) ?: link.state

    companion object {
        fun parse(o: JsonObject): CardBead? {
            val link = BeadLink.parse(o["link"] as? JsonObject ?: return null) ?: return null
            val bead = o["bead"] as? JsonObject
            return CardBead(
                link = link,
                title = bead?.get("title").text(),
                status = bead?.get("status").text(),
                assignee = bead?.get("assignee").text(),
                closeReason = bead?.get("close_reason").text(),
                comments = (o["comments"] as? JsonArray)?.filterIsInstance<JsonObject>()?.mapNotNull { c ->
                    c["text"].text()?.let { BeadComment(c["author"].text(), it, c["created_at"].text()) }
                }.orEmpty(),
                beadError = o["bead_error"].text(),
            )
        }
    }
}

/** One card's bead, or the reason there is none to show. */
sealed interface CardBeadLookup {
    /** No bridge on this server, or it could not answer. */
    data object Absent : CardBeadLookup

    /** The bridge is there; this card did not come from a bead. */
    data object NotLinked : CardBeadLookup

    data class Linked(val bead: CardBead) : CardBeadLookup
}

/** What the screens read from the bridge. Tests pass a fake. */
interface BeadsSource {
    suspend fun boardBeads(board: String): BoardBeads
    suspend fun cardBead(taskId: String): CardBeadLookup
}

/**
 * The bridge's REST (`/api/plugins/beads-bridge/…`). Hermes answers 404 "Plugin not found" for a
 * plugin that is not installed; the bridge answers 404 for a card it has no link for. Neither, nor
 * any other failure, is shown as an error: the board must work without beads.
 */
class BeadsBridgeClient(private val http: DashboardRequester) : BeadsSource {
    @Volatile private var absent = false

    override suspend fun boardBeads(board: String): BoardBeads {
        if (absent) return BoardBeads.Absent
        val reply = read("links", mapOf("board" to board, "limit" to 1000)) ?: return BoardBeads.Absent
        val links = (reply["links"] as? JsonArray)?.filterIsInstance<JsonObject>()?.mapNotNull(BeadLink::parse).orEmpty()
        // The newest link wins when a card was re-linked.
        return BoardBeads.Present(links.associateBy { it.taskId })
    }

    override suspend fun cardBead(taskId: String): CardBeadLookup {
        if (absent) return CardBeadLookup.Absent
        return try {
            val o = http.request("GET", "$BASE/cards/${java.net.URLEncoder.encode(taskId, "UTF-8")}", emptyMap(), null).obj
            o?.let(CardBead::parse)?.let(CardBeadLookup::Linked) ?: CardBeadLookup.NotLinked
        } catch (e: HttpException) {
            when {
                e.code == 404 && isPluginMissing(e) -> { absent = true; CardBeadLookup.Absent }
                e.code == 404 || e.code == 400 -> CardBeadLookup.NotLinked
                else -> CardBeadLookup.Absent
            }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            CardBeadLookup.Absent
        }
    }

    /** A bridge read; null when the bridge is absent or failed. Remembers "absent" for this server. */
    private suspend fun read(path: String, query: Map<String, Any?>): JsonObject? = try {
        http.request("GET", "$BASE/$path", query, null).obj
    } catch (e: HttpException) {
        if (e.code == 404) absent = true
        null
    } catch (e: Exception) {
        if (e is kotlinx.coroutines.CancellationException) throw e
        null
    }

    private fun isPluginMissing(e: HttpException) = e.message?.contains("Plugin not found", ignoreCase = true) == true

    private companion object {
        const val BASE = "plugins/beads-bridge"
    }
}
