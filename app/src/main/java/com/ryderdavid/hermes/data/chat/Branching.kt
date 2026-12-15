package com.ryderdavid.hermes.data.chat

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.ryderdavid.hermes.core.model.Role
import com.ryderdavid.hermes.core.model.TranscriptItem
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** The chat a branch made: its stored id (what the chat list and routes use) and title. */
data class BranchResult(val sessionId: String, val title: String?)

/**
 * One branch made on this phone: [childId] holds [parentId]'s history up to the reply that
 * began with [excerpt]. The gateway records a parent too, but it uses the same field for
 * compressed continuations, so "branched from" is only what the person did here.
 */
@Serializable
data class BranchLink(
    val connectionId: String,
    val childId: String,
    val parentId: String,
    val parentTitle: String? = null,
    val childTitle: String? = null,
    val excerpt: String? = null,
    val createdAt: Long = 0,
    /** True when the app made the branch itself because the topic moved (auto-branch). */
    val auto: Boolean = false,
    /** One line on what the branch is about, shown on the inline marker and in the branch map. */
    val summary: String? = null,
    /** The transcript key of the message the branch leaves the parent at, when known. */
    val anchorKey: String? = null,
    /** The first words of the person's message that started the branch (auto-branch). */
    val trigger: String? = null,
    /** When the branch's conclusions were brought back into the parent, or null. */
    val mergedBackAt: Long? = null,
)

/** Where [links] puts a chat: the chat it came from, and the chats branched off it (newest first). */
data class BranchFamily(val parent: BranchLink?, val children: List<BranchLink>) {
    val isEmpty get() = parent == null && children.isEmpty()
}

fun branchFamily(links: List<BranchLink>, connectionId: String, sessionId: String?): BranchFamily {
    if (sessionId == null) return BranchFamily(null, emptyList())
    val mine = links.filter { it.connectionId == connectionId }
    return BranchFamily(
        parent = mine.firstOrNull { it.childId == sessionId },
        children = mine.filter { it.parentId == sessionId }.sortedByDescending { it.createdAt },
    )
}

/** The newest [limit] links, so the list cannot grow without bound. */
internal fun trimLinks(links: List<BranchLink>, limit: Int = BranchLinks.MAX): List<BranchLink> =
    if (links.size <= limit) links else links.sortedByDescending { it.createdAt }.take(limit)

/**
 * The stored row id a branch should cut at, or null to copy the whole chat. Rows read from
 * history are keyed by their integer row id; a reply that streamed in this session is not,
 * and it can only be branched whole when it is the chat's last reply. A [pinned] reply (a branch
 * queued while the chat was busy) always cuts at its own row: newer replies arrive before it fires.
 */
internal fun branchCutoff(items: List<TranscriptItem>, item: TranscriptItem.Message?, pinned: Boolean = false): BranchCutoff {
    if (item == null) return BranchCutoff.Whole
    val last = items.lastOrNull { it is TranscriptItem.Message && it.role == Role.Assistant && !it.streaming }
    if (!pinned && last?.key == item.key) return BranchCutoff.Whole
    val row = storedRowId(item.key)
    return if (row != null) BranchCutoff.Through(row) else BranchCutoff.NeedsRefresh
}

/** The stored message row id behind a transcript key (HistoryMapper keys rows "m-<id>"), or null for a live item. */
internal fun storedRowId(key: String): Long? = key.removePrefix("m-").toLongOrNull()?.takeIf { it > 0 }

/**
 * The pinned reply as the transcript holds it now. A reply that streamed in this session is
 * re-keyed by its stored row id when history replaces the transcript, so a pin that lost its
 * key follows the newest finished reply with the same text.
 */
internal fun pinnedReply(items: List<TranscriptItem>, pin: TranscriptItem.Message?): TranscriptItem.Message? {
    if (pin == null) return null
    (items.firstOrNull { it.key == pin.key } as? TranscriptItem.Message)?.let { return it }
    return items.lastOrNull { it is TranscriptItem.Message && it.role != Role.User && !it.streaming && it.text == pin.text } as TranscriptItem.Message?
}

internal sealed interface BranchCutoff {
    data object Whole : BranchCutoff
    data class Through(val rowId: Long) : BranchCutoff
    /** The reply has no stored id yet; history must be read again first. */
    data object NeedsRefresh : BranchCutoff
}

private val Context.branchStore: DataStore<Preferences> by preferencesDataStore("hermes_branches")

class BranchLinks(private val context: Context) {
    private val key = stringPreferencesKey("links")
    private val json = Json { ignoreUnknownKeys = true }
    private val serializer = ListSerializer(BranchLink.serializer())

    val links: Flow<List<BranchLink>> = context.branchStore.data.map { p ->
        p[key]?.let { raw -> runCatching { json.decodeFromString(serializer, raw) }.getOrNull() }.orEmpty()
    }

    suspend fun add(link: BranchLink) {
        context.branchStore.edit { p ->
            val current = p[key]?.let { raw -> runCatching { json.decodeFromString(serializer, raw) }.getOrNull() }.orEmpty()
            p[key] = json.encodeToString(serializer, trimLinks(current.filterNot { it.connectionId == link.connectionId && it.childId == link.childId } + link))
        }
    }

    /** Forgets the branch that made [childId] (an auto-branch the person undid). */
    suspend fun remove(connectionId: String, childId: String) {
        context.branchStore.edit { p ->
            val current = p[key]?.let { raw -> runCatching { json.decodeFromString(serializer, raw) }.getOrNull() }.orEmpty()
            p[key] = json.encodeToString(serializer, current.filterNot { it.connectionId == connectionId && it.childId == childId })
        }
    }

    companion object {
        const val MAX = 400
    }
}
