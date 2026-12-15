package com.ryderdavid.hermes.data.autopilot

import android.content.Context
import androidx.compose.runtime.Immutable
import com.ryderdavid.hermes.core.network.friendlyMessage
import com.ryderdavid.hermes.data.devloop.DevOffer
import com.ryderdavid.hermes.data.kanban.KanbanSource
import com.ryderdavid.hermes.data.kanban.KanbanTaskDetail
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** A chat that handed its request to an autopilot card: kept on this phone, by server and session. */
@Immutable
@Serializable
data class AutopilotLink(
    val connectionId: String,
    val sessionId: String,
    val board: String,
    val taskId: String,
    val title: String,
    /** The owner's request, shown as the chat's first message. */
    val request: String,
    val createdAt: Long,
    /** What the owner typed in the chat afterwards (each also a comment on the card). */
    val notes: List<String> = emptyList(),
)

interface AutopilotLinkStore {
    fun load(): List<AutopilotLink>
    fun save(links: List<AutopilotLink>)
}

/** Where links are kept; installed by the app container (tests use [MemoryAutopilotLinkStore]). */
object AutopilotLinks {
    @Volatile var installed: AutopilotLinkStore? = null
    const val MAX = 200
}

class SharedPrefsAutopilotLinkStore(context: Context) : AutopilotLinkStore {
    private val prefs = context.applicationContext.getSharedPreferences("hermes_autopilot", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }
    private val serializer = ListSerializer(AutopilotLink.serializer())

    override fun load(): List<AutopilotLink> =
        prefs.getString("links", null)?.let { runCatching { json.decodeFromString(serializer, it) }.getOrNull() }.orEmpty()

    override fun save(links: List<AutopilotLink>) {
        prefs.edit().putString("links", json.encodeToString(serializer, links.takeLast(AutopilotLinks.MAX))).apply()
    }
}

class MemoryAutopilotLinkStore : AutopilotLinkStore {
    var links: List<AutopilotLink> = emptyList()
    override fun load() = links
    override fun save(links: List<AutopilotLink>) { this.links = links }
}

/** One autopilot chat's card as the chat shows it. */
@Immutable
data class AutopilotCard(
    val link: AutopilotLink,
    val phase: AutopilotPhase,
    /** The card's id on the board, its active run (for Stop) and the worker's gateway session (Worker thread). */
    val runId: Long? = null,
    val workerSession: String? = null,
    /** Why the last read or action failed; the card keeps its last known phase. */
    val error: String? = null,
)

/**
 * Every autopilot chat on one server: creates the card, keeps the chat → card link, and reads
 * each card that is not finished on [refresh] (the workspace calls it on a timer while the app
 * is in front). [offers] are the dev-loop plugin's offers: a card's offer still waiting makes
 * the chat Needs you; once it is answered the chat goes quiet.
 */
class AutopilotTracker(
    private val source: KanbanSource,
    private val connectionId: String,
    private val store: AutopilotLinkStore,
    scope: CoroutineScope,
    private val offers: StateFlow<List<DevOffer>>,
    /** Called when a card shows an offer the offers list does not have yet. */
    private val onUnknownOffer: suspend () -> Unit = {},
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val lock = Mutex()
    private val links = MutableStateFlow(store.load().filter { it.connectionId == connectionId })
    private val details = MutableStateFlow<Map<String, KanbanTaskDetail>>(emptyMap())
    private val errors = MutableStateFlow<Map<String, String>>(emptyMap())

    /** By chat session id. */
    val cards: StateFlow<Map<String, AutopilotCard>> = combine(links, details, errors, offers) { ls, ds, es, os ->
        ls.associate { l ->
            val d = ds[l.taskId]
            l.sessionId to AutopilotCard(
                link = l,
                phase = d?.let { Autopilot.phase(it, os) } ?: AutopilotPhase.Queued,
                runId = d?.activeRun?.id,
                workerSession = d?.activeSessionId,
                error = es[l.taskId],
            )
        }
    }.stateIn(scope, SharingStarted.Eagerly, emptyMap())

    fun linkFor(sessionId: String?): AutopilotLink? = sessionId?.let { s -> links.value.firstOrNull { it.sessionId == s } }

    /**
     * Creates the goal-mode card for [request] on [board] and links it to the chat [sessionId]. The card
     * is assigned to the [Autopilot.WORKER] profile and runs in the project's [folder]: an unassigned
     * card is never started, and a scratch workspace has no repository to work in.
     */
    suspend fun start(sessionId: String, board: String, project: String?, request: String, folder: String? = null): AutopilotLink {
        val title = Autopilot.cardTitle(request)
        val taskId = source.createTask(
            board = board,
            title = title,
            body = Autopilot.cardBody(request, project),
            goalMode = true,
            skills = Autopilot.SKILLS,
            assignee = Autopilot.WORKER,
            workspaceKind = folder?.takeIf { it.isNotBlank() }?.let { "dir" },
            workspacePath = folder?.takeIf { it.isNotBlank() },
        )
        val link = AutopilotLink(connectionId, sessionId, board, taskId, title, request.trim(), clock())
        persist { it.filterNot { l -> l.sessionId == sessionId } + link }
        runCatching { read(link) }
        return link
    }

    /** Posts [text] on the chat's card as a steer comment, and keeps it to show in the chat. */
    suspend fun comment(sessionId: String, text: String) {
        val link = linkFor(sessionId) ?: return
        source.comment(link.board, link.taskId, text.trim())
        persist { ls -> ls.map { if (it.sessionId == sessionId) it.copy(notes = it.notes + text.trim()) else it } }
    }

    /** Answers the worker's question: the comment, then the card goes back to ready. */
    suspend fun answer(sessionId: String, text: String) {
        val link = linkFor(sessionId) ?: return
        comment(sessionId, text)
        source.setStatus(link.board, link.taskId, "ready")
        read(link)
    }

    /** Sends the build back with [note]: a comment, then the card re-opens for another pass. */
    suspend fun sendBack(sessionId: String, note: String) {
        val link = linkFor(sessionId) ?: return
        comment(sessionId, "Sent back after testing: ${note.trim()}")
        source.setStatus(link.board, link.taskId, "ready")
        read(link)
    }

    /** Stops the worker: ends its run and parks the card blocked with [Autopilot.STOP_REASON]. */
    suspend fun stop(sessionId: String) {
        val link = linkFor(sessionId) ?: return
        cards.value[sessionId]?.runId?.let { runCatching { source.terminateRun(link.board, it, Autopilot.STOP_REASON) } }
        source.setStatus(link.board, link.taskId, "blocked", blockReason = Autopilot.STOP_REASON)
        read(link)
    }

    /** Re-reads every card still worth watching; one failure does not stop the others. */
    suspend fun refresh() {
        val watch = links.value.filter { l -> watching(cards.value[l.sessionId]?.phase) }
        for (l in watch) runCatching { read(l) }
    }

    private suspend fun read(link: AutopilotLink) {
        try {
            val d = source.task(link.board, link.taskId)
            details.update { it + (link.taskId to d) }
            errors.update { it - link.taskId }
            val offerId = d.runs.firstOrNull { it.offerId != null }?.offerId
            if (offerId != null && offers.value.none { it.id == offerId }) onUnknownOffer()
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            errors.update { it + (link.taskId to e.friendlyMessage()) }
            throw e
        }
    }

    internal companion object {
        /** Finished cards (done, stopped, or an offer the owner answered) are no longer read on the timer. */
        fun watching(phase: AutopilotPhase?): Boolean = when (phase) {
            null -> true
            is AutopilotPhase.Done, AutopilotPhase.Stopped -> false
            is AutopilotPhase.ReadyToTest -> phase.stillOffered
            else -> true
        }
    }

    private suspend fun persist(change: (List<AutopilotLink>) -> List<AutopilotLink>) = lock.withLock {
        val all = store.load()
        val mine = change(all.filter { it.connectionId == connectionId })
        store.save(all.filterNot { it.connectionId == connectionId } + mine)
        links.value = mine
    }
}
