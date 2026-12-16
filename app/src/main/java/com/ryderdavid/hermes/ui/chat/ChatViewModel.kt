package com.ryderdavid.hermes.ui.chat

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ryderdavid.hermes.core.model.ModelOption
import com.ryderdavid.hermes.core.model.ModelProvider
import com.ryderdavid.hermes.core.model.TranscriptItem
import com.ryderdavid.hermes.core.network.friendlyMessage
import com.ryderdavid.hermes.data.chat.Attachment
import com.ryderdavid.hermes.data.chat.ChatController
import com.ryderdavid.hermes.data.chat.ChatState
import com.ryderdavid.hermes.data.chat.DraftState
import com.ryderdavid.hermes.data.chat.RequestAnswer
import com.ryderdavid.hermes.data.workspace.Workspace
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import com.ryderdavid.hermes.data.kanban.requester
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import com.ryderdavid.hermes.core.network.SocketState
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ComposerState(
    val attachments: List<Attachment> = emptyList(),
    val attaching: Boolean = false,
    val attachError: String? = null,
)

data class ModelsState(val loading: Boolean = false, val providers: List<ModelProvider> = emptyList(), val error: String? = null)

class ChatViewModel(
    private val workspace: Workspace,
    sessionId: String?,
    chatKey: String?,
    projectId: String? = null,
) : ViewModel() {
    val controller: ChatController = chatKey?.let { workspace.chatByKey(it) } ?: workspace.chat(sessionId, projectId)
    val chat: StateFlow<ChatState> = controller.state
    val draft: StateFlow<DraftState> = controller.draft

    fun updateDraft(text: String, selectionStart: Int = text.length, selectionEnd: Int = text.length) =
        controller.updateDraft(text, selectionStart, selectionEnd)

    fun initDraftIfEmpty(prefill: String) = controller.initDraftIfEmpty(prefill)

    /** The shared socket's state, for the header's connection word and the chat mark. */
    val socketState: StateFlow<SocketState> = workspace.socketState

    private val _folderPath = MutableStateFlow<String?>(null)
    /** The chat's working folder (its project's path); null outside a project. */
    val folderPath: StateFlow<String?> = _folderPath.asStateFlow()

    /** The chat's project, looked up per session and again after a move (chat-no-project-move). */
    private val projectTracker = com.ryderdavid.hermes.data.chat.ChatProjectTracker(
        scope = viewModelScope,
        sessionIds = chat.map { it.sessionId },
        lookup = { sid -> workspace.projectLookup(sid, controller.projectId) },
        apply = { pid -> controller.moveToProject(pid) },
        note = workspace::noteSessionProject,
    )
    val project: StateFlow<com.ryderdavid.hermes.data.workspace.ProjectLookup> get() = projectTracker.state

    /** Whether the chat menu offers "Move to project…": a stored chat on the desktop gateway. */
    val canMoveToProject: Boolean get() = controller.canMoveToProject

    private val _projectErrors = kotlinx.coroutines.flow.MutableSharedFlow<String>(extraBufferCapacity = 4)
    /** A refused or failed move, for a header toast. */
    val projectErrors: kotlinx.coroutines.flow.SharedFlow<String> = _projectErrors

    /** The projects a chat can move to: the active ones. Null when the gateway has none or the read failed. */
    suspend fun movableProjects(): List<com.ryderdavid.hermes.core.model.Project>? =
        runCatching { workspace.projects() }.getOrNull()?.filter { !it.archived }

    /** Files this chat under [projectId] (null: no project); a refusal comes back on [projectErrors]. */
    fun moveToProject(projectId: String?) {
        val sid = chat.value.sessionId ?: return
        viewModelScope.launch {
            try {
                projectTracker.moveTo(sid, projectId)
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                val refused = (e as? com.ryderdavid.hermes.core.network.RpcException)?.reason == "invalid_project"
                _projectErrors.tryEmit(if (refused) "Couldn't move the chat: that project is gone or archived." else "Couldn't move the chat: ${e.friendlyMessage()}")
            }
        }
    }

    private val threadTasks = MutableStateFlow<List<String>>(emptyList())

    /** Kanban cards this chat launched (threads) plus its autopilot card; their linked beads count as the chat's. */
    fun setKanbanTasks(taskIds: List<String>) { threadTasks.value = taskIds.distinct() }

    // ── Autopilot (project-chat-autopilot) ────────────────────────────────

    /** The project's own Kanban board for a new project chat; null when none (no pill). */
    private val _autopilotBoard = MutableStateFlow<AutopilotTarget?>(null)
    val autopilotBoard: StateFlow<AutopilotTarget?> = _autopilotBoard.asStateFlow()

    private val _autopilotArmed = MutableStateFlow(false)
    /** The composer's Autopilot pill; off for every new chat. */
    val autopilotArmed: StateFlow<Boolean> = _autopilotArmed.asStateFlow()
    fun toggleAutopilot() { _autopilotArmed.update { !it } }

    /** This chat's autopilot card, once it has one. */
    val autopilot: StateFlow<com.ryderdavid.hermes.data.autopilot.AutopilotCard?> =
        kotlinx.coroutines.flow.combine(chat.map { it.sessionId }.distinctUntilChanged(), workspace.autopilot.cards) { sid, cards -> sid?.let { cards[it] } }
            .stateIn(viewModelScope, kotlinx.coroutines.flow.SharingStarted.Eagerly, null)

    private val _autopilotBusy = MutableStateFlow(false)
    /** A card is being created or an action is on its way. */
    val autopilotBusy: StateFlow<Boolean> = _autopilotBusy.asStateFlow()

    private val _autopilotErrors = kotlinx.coroutines.flow.MutableSharedFlow<String>(extraBufferCapacity = 4)
    val autopilotErrors: kotlinx.coroutines.flow.SharedFlow<String> = _autopilotErrors

    private val kanbanTasks = kotlinx.coroutines.flow.combine(threadTasks, autopilot.map { it?.link?.taskId }.distinctUntilChanged()) { t, a ->
        (t + listOfNotNull(a)).distinct()
    }

    private fun autopilotAction(block: suspend () -> Unit) {
        if (_autopilotBusy.value) return
        _autopilotBusy.value = true
        viewModelScope.launch {
            try {
                block()
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                _autopilotErrors.tryEmit(e.friendlyMessage())
            } finally {
                _autopilotBusy.value = false
            }
        }
    }

    fun stopAutopilot() = state()?.let { sid -> autopilotAction { workspace.autopilot.stop(sid) } }
    fun answerAutopilot(text: String) = state()?.let { sid -> autopilotAction { workspace.autopilot.answer(sid, text) } }
    fun sendBackAutopilot(text: String) = state()?.let { sid ->
        autopilotAction {
            val offerId = (autopilot.value?.phase as? com.ryderdavid.hermes.data.autopilot.AutopilotPhase.ReadyToTest)?.offerId
            workspace.devLoop.offers.value.firstOrNull { it.id == offerId && it.state == com.ryderdavid.hermes.data.devloop.OfferState.Offered }
                ?.let { workspace.devLoop.refuse(it) }
            workspace.autopilot.sendBack(sid, text)
        }
    }

    private fun state(): String? = chat.value.sessionId

    private val _work = MutableStateFlow(com.ryderdavid.hermes.data.chat.ChatWorkContext())
    /** Branch / worktree and claimed beads, for the title pill (chat-title-context-pill). */
    val work: StateFlow<com.ryderdavid.hermes.data.chat.ChatWorkContext> = _work.asStateFlow()

    /**
     * Claim and worktree tool calls from history older than the loaded window (the chat loads
     * its newest 200 messages); read once per session in the background.
     */
    private val olderTools = MutableStateFlow<List<com.ryderdavid.hermes.core.model.ToolActivity>>(emptyList())

    /** Kanban jobs started in history older than the loaded window (no reply on screen to hang them under). */
    private val olderJobs = MutableStateFlow<List<com.ryderdavid.hermes.data.threads.ChatJob>>(emptyList())

    private val _jobs = MutableStateFlow<List<com.ryderdavid.hermes.data.threads.ChatJobView>>(emptyList())
    /** Kanban cards this chat started, with their status (kanban-jobs-in-chat). */
    val jobs: StateFlow<List<com.ryderdavid.hermes.data.threads.ChatJobView>> = _jobs.asStateFlow()

    private val jobStatus by lazy {
        com.ryderdavid.hermes.data.threads.ChatJobStatusReader(
            devLoopRequests = { workspace.devLoop.readRequests() },
            kanbanTask = { board, id -> com.ryderdavid.hermes.data.kanban.KanbanClient(workspace.dashboard).task(board, id).task },
            defaultBoard = { workspace.devLoop.board() },
            projectBoard = { chatProjectBoard() },
        )
    }

    /** The chat's project and its Kanban board, once found (kanban-jobs-in-chat). */
    @Volatile private var projectBoardCache: Pair<String, String?>? = null

    /** The board of the project this chat is in; null outside a project or when the read fails. */
    private suspend fun chatProjectBoard(): String? {
        val found = projectTracker.state.value as? com.ryderdavid.hermes.data.workspace.ProjectLookup.Found ?: return null
        projectBoardCache?.takeIf { it.first == found.id }?.let { return it.second }
        val boards = com.ryderdavid.hermes.data.kanban.KanbanClient(workspace.dashboard).boards()
        val slug = com.ryderdavid.hermes.data.kanban.ProjectKanbanBoard.target(found.id, found.path, boards)?.slug
        projectBoardCache = found.id to slug
        return slug
    }

    /** Completes once the project's board lookup has finished (found or not). */
    private val boardLookup = kotlinx.coroutines.CompletableDeferred<Unit>()

    init {
        viewModelScope.launch {
            projectTracker.state.collect { p ->
                _folderPath.value = (p as? com.ryderdavid.hermes.data.workspace.ProjectLookup.Found)?.path
            }
        }
        viewModelScope.launch {
            // Read once the folder, the history or the chat's cards are known, and again when a
            // turn ends. While a turn runs, re-read on a timer: keying on each tool call would
            // restart the read on every event and starve it during a long run.
            kotlinx.coroutines.flow.combine(
                folderPath,
                chat.map { it.running }.distinctUntilChanged(),
                chat.map { s -> s.items.isNotEmpty() }.distinctUntilChanged(),
                kanbanTasks,
                olderTools,
            ) { folder, running, _, tasks, _ -> Triple(folder, running, tasks) }
                .collectLatest { (folder, running, tasks) ->
                    refreshAllBeads = !running
                    loadWorkContext(folder, tasks)
                    while (running) {
                        kotlinx.coroutines.delay(WorkContextRunningRefreshMs)
                        loadWorkContext(folder, tasks)
                    }
                }
        }
        viewModelScope.launch {
            chat.map { it.sessionId }.distinctUntilChanged().collectLatest { sid ->
                olderTools.value = emptyList()
                olderJobs.value = emptyList()
                if (sid != null) {
                    val (work, jobs) = olderHistoryTools(sid)
                    olderTools.value = work
                    olderJobs.value = jobs
                }
            }
        }
        viewModelScope.launch {
            // The jobs the history names; their status is read now, every 15 s while any is
            // unfinished, and once more after the last one ends.
            val current = chat.map { s ->
                val tools = s.items.filterIsInstance<TranscriptItem.Tools>()
                if (tools.none { t -> t.tools.any(com.ryderdavid.hermes.data.threads.ChatJobs::mayHold) }) null
                // The replies a job can hang under count too: they arrive after the tool call.
                else tools to s.items.filter { it is TranscriptItem.Message && it.text.isNotBlank() }.map { it.key }
            }
                .distinctUntilChanged()
                .map { if (it == null) emptyList() else withContext(Dispatchers.Default) { com.ryderdavid.hermes.data.threads.ChatJobs.fromTranscript(chat.value.items) } }
            kotlinx.coroutines.flow.combine(olderJobs, current) { older, now -> com.ryderdavid.hermes.data.threads.ChatJobs.merge(older, now) }
                .distinctUntilChanged()
                .collectLatest { found ->
                    if (found.isEmpty()) { _jobs.value = emptyList(); return@collectLatest }
                    // Show the lines at once (titles from what is already known), then their status.
                    val known = _jobs.value.associateBy { it.job.card }
                    _jobs.value = found.map { j -> known[j.card]?.copy(job = j) ?: com.ryderdavid.hermes.data.threads.ChatJobView(j, j.card) }
                    while (true) {
                        val read = jobStatus.read(found)
                        kotlin.coroutines.coroutineContext.ensureActive()
                        _jobs.value = read
                        if (read.all { it.status.finished }) break
                        kotlinx.coroutines.delay(JobsRunningRefreshMs)
                    }
                }
        }
        // A new project chat: find the project's own board, for the Autopilot pill.
        controller.projectId?.let { pid ->
            viewModelScope.launch {
                try {
                    _autopilotBoard.value = autopilotTargetFor(workspace, pid)
                } finally {
                    boardLookup.complete(Unit)
                }
            }
        } ?: boardLookup.complete(Unit)
    }

    /**
     * A prompt handed over by the screen that opened this chat. Sent with Autopilot on from the
     * project page's message box, it becomes the chat's autopilot card once the chat has a session
     * and the project's board is known; otherwise (or when no card can be made) it is the chat's
     * first turn.
     */
    fun kickoff(k: com.ryderdavid.hermes.data.extensions.Kickoffs.Kickoff) {
        if (!k.send) { k.model?.let(controller::setModelWhenOpen); return }
        if (!k.autopilot) { controller.sendWhenOpen(k.prompt, k.model, attachments = k.attachments); return }
        viewModelScope.launch {
            kotlinx.coroutines.withTimeoutOrNull(KickoffWaitMs) { boardLookup.await() }
            val sid = kotlinx.coroutines.withTimeoutOrNull(KickoffWaitMs) {
                chat.map { it.sessionId }.filterNotNull().first()
            }
            val target = _autopilotBoard.value
            val route = com.ryderdavid.hermes.data.autopilot.Autopilot.kickoffRoute(
                autopilot = true,
                board = target?.slug,
                sessionId = sid,
                prompt = k.prompt,
            )
            if (route != com.ryderdavid.hermes.data.autopilot.AutopilotRoute.CreateCard || sid == null || target == null) {
                controller.sendWhenOpen(k.prompt, k.model, attachments = k.attachments)
                return@launch
            }
            // A worker card takes no attachments: keep them in the box rather than drop them.
            if (k.attachments.isNotEmpty()) _composer.update { it.copy(attachments = it.attachments + k.attachments) }
            startAutopilotCard(sid, target, k.prompt)
        }
    }

    private fun startAutopilotCard(sid: String, target: AutopilotTarget, text: String) {
        controller.updateDraft("")
        autopilotAction {
            try {
                val link = workspace.autopilot.start(sid, target.slug, target.project, text, target.folder)
                controller.rename(link.title)
                _autopilotArmed.value = false
            } catch (e: Exception) {
                if (controller.draft.value.text.isEmpty()) controller.updateDraft(text)
                throw e
            }
        }
    }

    /**
     * Older pages' work-context tools, and the Kanban jobs the whole history started. Read in
     * stock's display view (with compacted rows): a long chat compacts its early turns away from
     * the default view, and those turns are where its first cards were started.
     */
    private suspend fun olderHistoryTools(sessionId: String): Pair<List<com.ryderdavid.hermes.core.model.ToolActivity>, List<com.ryderdavid.hermes.data.threads.ChatJob>> {
        val pages = mutableListOf<List<kotlinx.serialization.json.JsonObject>>()
        var offset = 0
        while (pages.size < OlderHistoryPages + 1) {
            val rows = attempt { workspace.api.messages(sessionId, limit = HistoryWindow, offset = offset, includeCompacted = true) } ?: break
            if (rows.isEmpty()) break
            pages += rows
            if (rows.size < HistoryWindow) break
            offset += HistoryWindow
        }
        // Pages come newest first: map oldest first so the newest worktree mention wins.
        return withContext(Dispatchers.Default) {
            val tools = pages.asReversed().flatMap { rows ->
                com.ryderdavid.hermes.data.chat.HistoryMapper.map(rows).filterIsInstance<TranscriptItem.Tools>().flatMap { it.tools }
            }
            tools.filter { com.ryderdavid.hermes.data.chat.isWorkContextTool(it) } to
                tools.flatMap { com.ryderdavid.hermes.data.threads.ChatJobs.fromTool(it) }
        }
    }

    private val beadsSource: com.ryderdavid.hermes.data.kanban.BeadsSource by lazy {
        com.ryderdavid.hermes.data.kanban.BeadsBridgeClient(workspace.dashboard.requester())
    }

    private suspend fun loadWorkContext(folder: String?, kanbanTaskIds: List<String>) {
        val tools = olderTools.value + chat.value.items.filterIsInstance<TranscriptItem.Tools>().flatMap { it.tools }
        // Tool arguments can be whole files: parse off the main thread.
        val (mentions, claimed) = withContext(Dispatchers.Default) {
            com.ryderdavid.hermes.data.chat.worktreeMentions(tools, folder) to com.ryderdavid.hermes.data.chat.claimedBeadIds(tools)
        }
        val worktree = folder?.let { f ->
            val trees = attempt {
                com.ryderdavid.hermes.data.chat.parseWorktrees(workspace.dashboard.request("GET", "git/worktrees", mapOf("path" to f)))
            }.orEmpty()
            com.ryderdavid.hermes.data.chat.pickWorktree(trees, mentions, f)
        }
        val fromCards = kanbanTaskIds.mapNotNull { task ->
            (attempt { beadsSource.cardBead(task) } as? com.ryderdavid.hermes.data.kanban.CardBeadLookup.Linked)?.bead?.link?.beadId
        }
        val ids = (claimed + fromCards).distinct()
        fun publish() {
            _work.value = com.ryderdavid.hermes.data.chat.ChatWorkContext(worktree, ids.map { beadCache[it] ?: com.ryderdavid.hermes.data.chat.ChatBead(it) })
        }
        // A superseded read (collectLatest cancelled it) must not publish.
        kotlin.coroutines.coroutineContext.ensureActive()
        publish()
        // The bridge runs `bd show` per bead (seconds each): resolve in parallel, after the branch
        // and ids are already on screen. While a turn runs, only beads not yet resolved are read.
        val stale = if (refreshAllBeads) ids else ids.filterNot { beadCache.containsKey(it) }
        if (stale.isEmpty()) return
        kotlinx.coroutines.coroutineScope {
            stale.map { id ->
                async {
                    attempt { beadsSource.beadDetail(id) }?.let { d ->
                        beadCache[id] = com.ryderdavid.hermes.data.chat.ChatBead(id, d.title.takeIf { it != id }, d.status)
                    }
                }
            }.awaitAll()
        }
        kotlin.coroutines.coroutineContext.ensureActive()
        publish()
    }

    /** Resolved beads, by id; refreshed in full when a turn ends. */
    private val beadCache = java.util.concurrent.ConcurrentHashMap<String, com.ryderdavid.hermes.data.chat.ChatBead>()
    private var refreshAllBeads = true

    /** [block]'s value, or null on failure; cancellation is never swallowed. */
    private suspend fun <T> attempt(block: suspend () -> T): T? = try {
        block()
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    private val _composer = MutableStateFlow(ComposerState())
    val composer: StateFlow<ComposerState> = _composer.asStateFlow()

    private val _models = MutableStateFlow(ModelsState())
    val models: StateFlow<ModelsState> = _models.asStateFlow()

    /**
     * Sends [text]: a chat turn, or with Autopilot on in a new project chat a goal-mode card on
     * the project's board, or in a chat that already follows a card a steer comment on it.
     */
    fun send(text: String) {
        val s = chat.value
        val route = com.ryderdavid.hermes.data.autopilot.Autopilot.route(
            armed = _autopilotArmed.value && autopilotOffered(),
            linkedTask = autopilot.value?.link?.taskId,
            hasMessages = s.items.isNotEmpty(),
            board = _autopilotBoard.value?.slug,
        )
        val sid = s.sessionId
        when {
            route == com.ryderdavid.hermes.data.autopilot.AutopilotRoute.Chat || sid == null || text.isBlank() -> {
                val attachments = _composer.value.attachments
                controller.send(text, attachments)
                _composer.update { it.copy(attachments = emptyList()) }
            }
            route == com.ryderdavid.hermes.data.autopilot.AutopilotRoute.CreateCard -> {
                val target = _autopilotBoard.value ?: return
                startAutopilotCard(sid, target, text)
            }
            else -> {
                controller.updateDraft("")
                autopilotAction {
                    try {
                        workspace.autopilot.comment(sid, text)
                    } catch (e: Exception) {
                        if (controller.draft.value.text.isEmpty()) controller.updateDraft(text)
                        throw e
                    }
                }
            }
        }
    }

    /** Whether the composer shows the Autopilot pill now. */
    fun autopilotOffered(): Boolean = com.ryderdavid.hermes.data.autopilot.Autopilot.offered(
        projectId = controller.projectId,
        board = _autopilotBoard.value?.slug,
        hasMessages = chat.value.items.isNotEmpty() || chat.value.running,
        linkedTask = autopilot.value?.link?.taskId,
    ) && chat.value.sessionId != null

    fun stop() = controller.stop()
    fun answer(item: TranscriptItem.Request, answer: RequestAnswer, label: String) = controller.answer(item, answer, label)
    fun rename(title: String) = controller.rename(title)
    fun refresh() = controller.refresh()
    fun dismissError() = controller.dismissError()
    fun retry() = controller.retryConnect()

    fun loadModels() {
        if (_models.value.providers.isNotEmpty() || _models.value.loading) return
        _models.value = ModelsState(loading = true)
        viewModelScope.launch {
            _models.value = try {
                ModelsState(providers = workspace.modelProviders())
            } catch (e: Throwable) {
                ModelsState(error = e.friendlyMessage())
            }
        }
    }

    fun selectModel(option: ModelOption) = controller.setModel(option)
    fun confirmModelSwitch() = controller.confirmModelSwitch()
    fun cancelModelSwitch() = controller.cancelModelSwitch()

    fun attach(context: Context, uris: List<Uri>) {
        if (uris.isEmpty()) return
        _composer.update { it.copy(attaching = true, attachError = null) }
        viewModelScope.launch {
            val (added, error) = loadAttachmentsFromUris(context, uris)
            _composer.update { it.copy(attachments = it.attachments + added, attaching = false, attachError = error) }
        }
    }

    fun removeAttachment(a: Attachment) = _composer.update { it.copy(attachments = it.attachments - a) }
    fun clearAttachError() = _composer.update { it.copy(attachError = null) }

    override fun onCleared() {
        workspace.release(controller.key)
    }
}

private const val MAX_ATTACHMENT_BYTES = 20L * 1024 * 1024

internal suspend fun loadAttachmentsFromUris(
    context: Context,
    uris: List<Uri>,
): Pair<List<Attachment>, String?> {
    val added = mutableListOf<Attachment>()
    var error: String? = null
    withContext(Dispatchers.IO) {
        uris.forEach { uri ->
            try {
                val resolver = context.contentResolver
                val mime = resolver.getType(uri) ?: "application/octet-stream"
                var name = "attachment"
                var size = -1L
                resolver.query(uri, null, null, null, null)?.use { c ->
                    if (c.moveToFirst()) {
                        c.getColumnIndex(OpenableColumns.DISPLAY_NAME).takeIf { it >= 0 }?.let { name = c.getString(it) ?: name }
                        c.getColumnIndex(OpenableColumns.SIZE).takeIf { it >= 0 }?.let { size = c.getLong(it) }
                    }
                }
                if (size > MAX_ATTACHMENT_BYTES) {
                    error = "$name is larger than 20 MB."
                    return@forEach
                }
                val bytes = resolver.openInputStream(uri)?.use { it.readBytes() } ?: return@forEach
                if (bytes.size > MAX_ATTACHMENT_BYTES) {
                    error = "$name is larger than 20 MB."
                    return@forEach
                }
                val data = "data:$mime;base64," + Base64.encodeToString(bytes, Base64.NO_WRAP)
                added += Attachment(name, mime, data, if (mime.startsWith("image/")) uri.toString() else null)
            } catch (e: Throwable) {
                error = e.friendlyMessage()
            }
        }
    }
    return added to error
}

/** The chat loads this many newest messages; older history is paged in the same size. */
private const val HistoryWindow = 200
/** At most this many older pages are read for claims and worktrees. */
private const val OlderHistoryPages = 5

/** While a turn runs, the work context (claims, worktree) is re-read this often. */
private const val WorkContextRunningRefreshMs = 10_000L

/** While any Kanban job the chat started is unfinished, its status is re-read this often. */
private const val JobsRunningRefreshMs = 15_000L

/** How long an autopilot kickoff waits for the board lookup and for the new chat's session. */
private const val KickoffWaitMs = 20_000L
