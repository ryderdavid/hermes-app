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
import com.ryderdavid.hermes.core.network.SocketState
import kotlinx.coroutines.flow.update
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

    private val kanbanTasks = MutableStateFlow<List<String>>(emptyList())

    /** Kanban cards this chat launched; their linked beads count as the chat's. */
    fun setKanbanTasks(taskIds: List<String>) { kanbanTasks.value = taskIds.distinct() }

    private val _work = MutableStateFlow(com.ryderdavid.hermes.data.chat.ChatWorkContext())
    /** Branch / worktree and claimed beads, for the title pill (chat-title-context-pill). */
    val work: StateFlow<com.ryderdavid.hermes.data.chat.ChatWorkContext> = _work.asStateFlow()

    init {
        viewModelScope.launch {
            chat.map { it.sessionId }.distinctUntilChanged().collect { sid ->
                _folderPath.value = runCatching { workspace.projectPathFor(sid, controller.projectId) }.getOrNull()
            }
        }
        viewModelScope.launch {
            // Re-read when the folder or the chat's tool calls change, and when a turn ends
            // (a claim may have closed); a running turn's tool stream is not re-read per event.
            kotlinx.coroutines.flow.combine(
                folderPath,
                chat.map { it.running }.distinctUntilChanged(),
                chat.map { s -> s.items.filterIsInstance<TranscriptItem.Tools>().sumOf { it.tools.size } }.distinctUntilChanged(),
                kanbanTasks,
            ) { folder, running, _, tasks -> Triple(folder, running, tasks) }
                .collectLatest { (folder, running, tasks) ->
                    if (running) kotlinx.coroutines.delay(WorkContextRunningDebounceMs)
                    loadWorkContext(folder, tasks)
                }
        }
    }

    private val beadsSource: com.ryderdavid.hermes.data.kanban.BeadsSource by lazy {
        com.ryderdavid.hermes.data.kanban.BeadsBridgeClient(workspace.dashboard.requester())
    }

    private suspend fun loadWorkContext(folder: String?, kanbanTaskIds: List<String>) {
        val tools = chat.value.items.filterIsInstance<TranscriptItem.Tools>().flatMap { it.tools }
        val worktree = folder?.let { f ->
            val trees = runCatching {
                com.ryderdavid.hermes.data.chat.parseWorktrees(workspace.dashboard.request("GET", "git/worktrees", mapOf("path" to f)))
            }.getOrDefault(emptyList())
            com.ryderdavid.hermes.data.chat.pickWorktree(trees, com.ryderdavid.hermes.data.chat.worktreeMentions(tools, f), f)
        }
        val claimed = com.ryderdavid.hermes.data.chat.claimedBeadIds(tools)
        val fromCards = kanbanTaskIds.mapNotNull { task ->
            (runCatching { beadsSource.cardBead(task) }.getOrNull() as? com.ryderdavid.hermes.data.kanban.CardBeadLookup.Linked)?.bead?.link?.beadId
        }
        val beads = (claimed + fromCards).distinct().map { id ->
            val detail = runCatching { beadsSource.beadDetail(id) }.getOrNull()
            com.ryderdavid.hermes.data.chat.ChatBead(id, detail?.title?.takeIf { it != id }, detail?.status)
        }
        _work.value = com.ryderdavid.hermes.data.chat.ChatWorkContext(worktree, beads)
    }

    private val _composer = MutableStateFlow(ComposerState())
    val composer: StateFlow<ComposerState> = _composer.asStateFlow()

    private val _models = MutableStateFlow(ModelsState())
    val models: StateFlow<ModelsState> = _models.asStateFlow()

    fun send(text: String) {
        val attachments = _composer.value.attachments
        controller.send(text, attachments)
        _composer.update { it.copy(attachments = emptyList()) }
    }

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

/** While a turn runs, wait this long after the last tool call before re-reading the work context. */
private const val WorkContextRunningDebounceMs = 1500L
