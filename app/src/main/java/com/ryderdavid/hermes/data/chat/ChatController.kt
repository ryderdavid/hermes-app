package com.ryderdavid.hermes.data.chat

import com.ryderdavid.hermes.core.model.ModelOption
import com.ryderdavid.hermes.core.model.PendingRequest
import com.ryderdavid.hermes.core.model.Role
import com.ryderdavid.hermes.core.model.ToolState
import com.ryderdavid.hermes.core.model.TranscriptItem
import com.ryderdavid.hermes.core.network.GatewayApi
import com.ryderdavid.hermes.core.network.friendlyMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

data class ChatState(
    val sessionId: String? = null,
    val title: String? = null,
    val items: List<TranscriptItem> = emptyList(),
    val loadingHistory: Boolean = false,
    val connecting: Boolean = false,
    val running: Boolean = false,
    val turnStartedAt: Long? = null,
    val status: String? = null,
    val error: String? = null,
    val contextUsed: Long? = null,
    val contextMax: Long? = null,
    val model: ModelOption? = null,
    /** A model pick Hermes asked the owner to confirm before switching; the chat still runs [model]. */
    val modelConfirmation: ModelConfirmation? = null,
    val canAnswerRequests: Boolean = true,
    /** A turn sent from here is being settled after a dropped socket, an unanswered send or a restart. */
    val recovering: Boolean = false,
    /** The judge is deciding where the message just sent should run. */
    val triaging: Boolean = false,
    /** The gateway paused this chat behind a turn it lost across a restart; nothing runs until it is discarded. */
    val paused: LostTurn? = null,
    /** A Discard of [paused] is on its way to the gateway. */
    val discarding: Boolean = false,
) {
    /** The chat's title, or its first message until the gateway has named it. */
    val displayTitle: String?
        get() = title?.takeIf { it.isNotBlank() }
            ?: items.firstNotNullOfOrNull { (it as? TranscriptItem.Message)?.takeIf { m -> m.role == Role.User }?.text }
                ?.lineSequence()?.firstOrNull()?.trim()?.take(60)?.takeIf { it.isNotBlank() }

    val pendingRequests: List<TranscriptItem.Request>
        get() = items.filterIsInstance<TranscriptItem.Request>().filter { it.answered == null }
}

/** Hermes's question before switching this chat to [option]. */
data class ModelConfirmation(val option: ModelOption, val title: String, val message: String)

/** What a finished turn reports, for notifications. */
data class TurnOutcome(val chatKey: String, val sessionId: String?, val title: String?, val preview: String?, val error: String?)

/** What assist does around a send, read fresh for every message. */
data class AssistOptions(
    /** The gateway has the assist service; nothing else here matters without it. */
    val available: Boolean = false,
    val autoRoute: Boolean = false,
    val autoBranch: com.ryderdavid.hermes.data.assist.AutoBranchMode = com.ryderdavid.hermes.data.assist.AutoBranchMode.Off,
    val capture: com.ryderdavid.hermes.data.assist.CaptureMode = com.ryderdavid.hermes.data.assist.CaptureMode.Off,
)

/** The app moved a message into a chat of its own because the topic changed. */
data class TopicMoved(val childId: String, val title: String?, val summary: String?, val text: String, val excerpt: String?, val auto: Boolean)

/** Unsent composer draft held in [ChatController] so rotation and navigation never lose it. */
data class DraftState(
    val text: String = "",
    val selectionStart: Int = 0,
    val selectionEnd: Int = 0,
)

/**
 * One chat's live state. Lives in the workspace scope, not the screen, so a
 * turn keeps streaming when the person leaves the chat.
 */
class ChatController(
    val key: String,
    initialSessionId: String?,
    private val api: GatewayApi,
    private val transport: ChatTransport,
    private val scope: CoroutineScope,
    private val onTurnFinished: (TurnOutcome) -> Unit,
    private val onRequest: (ChatController, PendingRequest) -> Unit,
    supportsRequests: Boolean,
    // Turn recovery (TurnRecovery.kt); off when no journal or connection is given.
    private val journal: TurnJournal? = null,
    private val connectionId: String? = null,
    private val historySource: ChatHistorySource = ApiHistorySource(api),
    /** A new chat's project: its session is created inside it. */
    /** The project a draft chat was started in, if any. */
    val projectId: String? = null,
    private val clock: () -> Long = System::currentTimeMillis,
    /** Auto-route, auto-branch and wiki capture; off unless the workspace says otherwise. */
    private val assistOptions: () -> AssistOptions = { AssistOptions() },
    /** Where the unsent composer text is kept across navigation and process death; null keeps it in memory only. */
    private val drafts: DraftStore? = null,
) {
    /** The assist calls that need this chat's session. */
    val assist = com.ryderdavid.hermes.data.assist.ChatAssist { method, params, timeoutMs -> transport.rpc(method, params, timeoutMs) }
    private var driftMemory = com.ryderdavid.hermes.data.assist.DriftMemory()
    private var driftSeeded = false

    private val _topicMoves = kotlinx.coroutines.flow.MutableSharedFlow<TopicMoved>(extraBufferCapacity = 4)
    /** A message that left for a chat of its own: the screen records the link and opens that chat. */
    val topicMoves: kotlinx.coroutines.flow.SharedFlow<TopicMoved> = _topicMoves

    private val _state = MutableStateFlow(ChatState(sessionId = initialSessionId, canAnswerRequests = supportsRequests))
    val state: StateFlow<ChatState> = _state.asStateFlow()

    /** True once this controller has sent a message; a new chat's draft then belongs to its session. */
    private var sentOnce = false
    private val openedWithSession = initialSessionId != null

    /**
     * Where the draft is stored: an existing chat's session, or the new-chat slot for its
     * project until the first message goes out. Null (memory only) while a just-sent new
     * chat has no session yet, so its text never bleeds into the next new chat.
     */
    private fun draftKey(): String? {
        val sid = _state.value.sessionId
        return when {
            openedWithSession && sid != null -> Drafts.chatKey(connectionId, sid)
            !sentOnce -> Drafts.newChatKey(connectionId, projectId)
            sid != null -> Drafts.chatKey(connectionId, sid)
            else -> null
        }
    }

    private val _draft = MutableStateFlow(draftKey()?.let { drafts?.load(it) } ?: DraftState())
    val draft: StateFlow<DraftState> = _draft.asStateFlow()

    private fun setDraft(value: DraftState) {
        _draft.value = value
        draftKey()?.let { drafts?.save(it, value) }
    }

    fun updateDraft(text: String, selectionStart: Int = text.length, selectionEnd: Int = text.length) {
        val start = selectionStart.coerceIn(0, text.length)
        val end = selectionEnd.coerceIn(0, text.length)
        setDraft(DraftState(text, start, end))
    }

    fun initDraftIfEmpty(prefill: String) {
        if (prefill.isNotEmpty() && _draft.value.text.isEmpty()) {
            setDraft(DraftState(prefill, prefill.length, prefill.length))
        }
    }


    private val _threadSignals = kotlinx.coroutines.flow.MutableSharedFlow<ChatEvent.ThreadSignal>(extraBufferCapacity = 256)
    /** This chat's thread events (`subagent.*`, `session.info`), for the threads controller. */
    val threadSignals: kotlinx.coroutines.flow.SharedFlow<ChatEvent.ThreadSignal> = _threadSignals

    private val _gatewayBinding = MutableStateFlow<GatewayBinding?>(null)
    /** The chat's latest gateway bind (socket transport only); a new value after every bind or resume. */
    val gatewayBinding: StateFlow<GatewayBinding?> = _gatewayBinding.asStateFlow()

    private var currentMessageKey: String? = null
    private var currentToolsKey: String? = null
    private var started = false
    private var sendJob: Job? = null

    // Turn recovery state. [activeTurn] is the journaled turn sent from here;
    // [pending] is set while it is being settled from stored history.
    private val recoveryEnabled get() = journal != null && connectionId != null && transport.supportsRecovery
    private var lastRows: List<kotlinx.serialization.json.JsonObject> = emptyList()
    private var activeTurn: JournaledTurn? = null
    private var pending: JournaledTurn? = null
    private var connected = true
    private var resyncJob: Job? = null
    /** This chat's UI surfaces (cards, charts, canvases, MCP apps), read and acted on over [surfaceRpc]. */
    val surfaces = com.ryderdavid.hermes.data.surfaces.SurfaceStore(scope) { id ->
        val result = surfaceRpc(com.ryderdavid.hermes.data.surfaces.SurfaceRpc.GET, kotlinx.serialization.json.buildJsonObject { put("surface_id", kotlinx.serialization.json.JsonPrimitive(id)) })
        com.ryderdavid.hermes.data.surfaces.SurfaceEnvelope.parse((result as? kotlinx.serialization.json.JsonObject)?.get("surface"))
            ?: throw com.ryderdavid.hermes.core.network.RpcException(-1, "Gateway returned no surface")
    }

    /** A session-scoped gateway call for surfaces; fails when the transport has no socket. */
    suspend fun surfaceRpc(method: String, params: kotlinx.serialization.json.JsonObject): kotlinx.serialization.json.JsonElement =
        transport.rpc(method, params) ?: throw com.ryderdavid.hermes.core.network.RpcException(-32601, "Interactive cards need the desktop gateway connection")

    fun start() {
        if (started) return
        started = true
        scope.launch { transport.events().collect(::reduce) }
        scope.launch {
            val sid = _state.value.sessionId
            if (sid != null) loadHistory(sid)
            if (sid != null) restoreJournaledTurn(sid)
            connect()
            opened.complete(Unit)
        }
    }

    /** Completes once the chat has read its history and made its first attempt to connect. */
    private val opened = kotlinx.coroutines.CompletableDeferred<Unit>()

    /**
     * Sends [text] as soon as the chat has opened: for a prompt handed to a chat that is
     * still loading (a follow-up asked in a new branch), which a plain [send] would lose.
     */
    fun sendWhenOpen(
        text: String,
        model: ModelOption? = null,
        judge: Boolean = true,
        attachments: List<Attachment> = emptyList(),
    ) {
        scope.launch {
            kotlinx.coroutines.withTimeoutOrNull(20_000) { opened.await() }
            // The model is set before the first message, so the first reply already uses it. When Hermes
            // asks to confirm the switch, the message waits for that answer (either way it is sent).
            val firstSend: suspend () -> Unit = { if (!_state.value.running) send(text, attachments = attachments, judge = judge) }
            if (model == null || applyModel(model, then = firstSend)) firstSend()
        }
    }

    /** What this chat (a branch) concluded, worded for its parent [parentSessionId]; null when there is nothing to bring back. */
    suspend fun conclusionsFor(parentSessionId: String): String? {
        kotlinx.coroutines.withTimeoutOrNull(20_000) { opened.await() }
        return assist.mergeBack(parentSessionId)
    }

    /** Sets [model] once the chat has connected, for a chat opened with a draft to edit. */
    fun setModelWhenOpen(model: ModelOption) {
        scope.launch {
            kotlinx.coroutines.withTimeoutOrNull(20_000) { opened.await() }
            applyModel(model)
        }
    }

    /** Work waiting on the owner's answer to [ChatState.modelConfirmation] (a kickoff's first message). */
    private var afterModelConfirmation: (suspend () -> Unit)? = null
    private var modelConfirmToken: kotlinx.serialization.json.JsonElement? = null

    /**
     * Switches this chat to [model]. The pill shows the pick only while Hermes has it: a refused or
     * failed switch puts back the model the chat still runs, and a switch Hermes wants confirmed
     * becomes [ChatState.modelConfirmation] (then [then] runs once the owner answers).
     * Returns true when the switch is settled now (applied or failed), false when it awaits an answer.
     */
    private suspend fun applyModel(model: ModelOption, then: (suspend () -> Unit)? = null, confirm: kotlinx.serialization.json.JsonElement? = null): Boolean {
        val previous = _state.value.model
        _state.update { it.copy(model = model, modelConfirmation = null) }
        try {
            transport.setModel(model.provider, model.id, confirm)
        } catch (e: ModelSwitchNeedsConfirmation) {
            modelConfirmToken = e.token
            afterModelConfirmation = then
            _state.update { it.copy(model = previous, modelConfirmation = ModelConfirmation(model, e.title, e.message)) }
            return false
        } catch (e: Throwable) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            _state.update { it.copy(model = previous, error = e.friendlyMessage()) }
        }
        return true
    }

    /** The owner confirmed the guarded switch: re-send it with Hermes's token. */
    fun confirmModelSwitch() {
        val pending = _state.value.modelConfirmation ?: return
        val token = modelConfirmToken
        val then = afterModelConfirmation
        modelConfirmToken = null; afterModelConfirmation = null
        scope.launch {
            applyModel(pending.option, confirm = token)
            then?.invoke()
        }
    }

    /** The owner declined: the chat keeps its model; a waiting first message is sent on it. */
    fun cancelModelSwitch() {
        val then = afterModelConfirmation
        modelConfirmToken = null; afterModelConfirmation = null
        _state.update { it.copy(modelConfirmation = null) }
        then?.let { scope.launch { it() } }
    }

    private suspend fun connect() {
        _state.update { it.copy(connecting = true, error = null) }
        try {
            val bound = transport.bind(_state.value.sessionId, _state.value.model?.id, projectId)
            _state.update { it.copy(sessionId = bound ?: it.sessionId, connecting = false) }
            surfaces.setReady(true)
        } catch (e: Throwable) {
            _state.update { it.copy(connecting = false, error = e.friendlyMessage()) }
        }
    }

    fun retryConnect() {
        scope.launch { connect() }
    }

    private suspend fun loadHistory(sessionId: String) {
        _state.update { it.copy(loadingHistory = true) }
        try {
            val rows = historySource.rows(sessionId)
            lastRows = rows
            val items = HistoryMapper.map(rows)
            HistoryMapper.surfaceRows(rows).forEach(surfaces::seedFromRow)
            val title = runCatching { historySource.title(sessionId) }.getOrNull()
            _state.update { s ->
                // Keep anything live that arrived while history loaded.
                val rowKeys = items.mapTo(HashSet()) { it.key }
                s.copy(items = items + s.items.filter { it.key !in rowKeys }, loadingHistory = false, title = title ?: s.title)
            }
        } catch (e: Throwable) {
            _state.update { it.copy(loadingHistory = false, error = e.friendlyMessage()) }
        }
    }

    fun refresh() {
        val sid = _state.value.sessionId ?: return
        if (_state.value.running) return
        scope.launch { loadHistory(sid) }
    }

    /**
     * Sends [text]. With assist on, the message is judged first: a clearly new topic may leave
     * for a chat of its own, and an easy ask may run on the quick model. [judge] false sends it
     * here on the chat's own model, whatever the settings (redo, undo, steering).
     */
    fun send(text: String, attachments: List<Attachment> = emptyList(), judge: Boolean = true) {
        val trimmed = text.trim()
        if (trimmed.isEmpty() && attachments.isEmpty()) return
        setDraft(DraftState())
        sentOnce = true
        val steering = _state.value.running
        val history = _state.value.items.filterIsInstance<TranscriptItem.Message>()
            .filter { it.text.isNotBlank() && !it.failed }
            .map { (if (it.role == Role.User) "user" else "assistant") to it.text }
        val userItem = TranscriptItem.Message(
            key = "local-${UUID.randomUUID()}",
            role = Role.User,
            text = trimmed,
            timestamp = System.currentTimeMillis(),
            imageUris = attachments.mapNotNull { it.previewUri },
        )
        currentMessageKey = null
        currentToolsKey = null
        val options = assistOptions()
        val judged = judge && !steering && options.available && trimmed.isNotEmpty() && transport.supportsBranching &&
            (options.autoRoute || options.autoBranch != com.ryderdavid.hermes.data.assist.AutoBranchMode.Off)
        seedDriftMemory(history)
        _state.update {
            it.copy(
                items = it.items + userItem, running = true, turnStartedAt = System.currentTimeMillis(),
                status = null, error = null, triaging = judged,
            )
        }
        sendJob = scope.launch {
            try {
                if (_state.value.sessionId == null || _state.value.connecting) connect()
                var route: String? = null
                if (judged) {
                    val triage = assist.triage(
                        trimmed, route = options.autoRoute,
                        drift = options.autoBranch != com.ryderdavid.hermes.data.assist.AutoBranchMode.Off,
                        attachments = attachments.size, codeSession = projectId != null || hasProjectScope,
                    )
                    val (decision, memory) = com.ryderdavid.hermes.data.assist.DriftPolicy.decide(options.autoBranch, triage.drift, driftMemory)
                    driftMemory = memory
                    when (decision) {
                        is com.ryderdavid.hermes.data.assist.DriftDecision.Branch ->
                            if (attachments.isEmpty() && moveToBranch(userItem, decision.title, auto = true)) return@launch
                        is com.ryderdavid.hermes.data.assist.DriftDecision.Offer -> _state.update { s ->
                            s.copy(items = s.items.insertAfter(userItem.key, TranscriptItem.BranchOffer("offer-${userItem.key}", userItem.key, trimmed, decision.title)))
                        }
                        com.ryderdavid.hermes.data.assist.DriftDecision.Stay -> Unit
                    }
                    // A gateway without the assist service gives no triage (the fallback): send no
                    // route then. Stock Hermes rejects a prompt that carries an unknown field.
                    if (options.autoRoute && triage !== com.ryderdavid.hermes.data.assist.Triage.Fallback) route = triage.route.route.wire
                    _state.update { it.copy(triaging = false) }
                } else if (!steering) {
                    driftMemory = driftMemory.copy(userTurns = driftMemory.userTurns + 1)
                }
                journalTurn()
                transport.send(trimmed, history, attachments, _state.value.model?.id, route)
            } catch (e: PromptOutcomeUnknown) {
                holdUnconfirmedSend()
            } catch (e: Throwable) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                dropJournaledTurn()
                _state.update { s ->
                    s.copy(items = s.items.map { if (it.key == userItem.key) userItem.copy(failed = true) else it }, triaging = false)
                }
                reduce(ChatEvent.TurnError(e.friendlyMessage()))
            }
        }
    }

    /** True once the gateway has told this chat it works inside a project folder (a code chat). */
    private val hasProjectScope: Boolean
        get() = (_gatewayBinding.value?.info as? kotlinx.serialization.json.JsonObject)?.let { info ->
            (info["project"] as? kotlinx.serialization.json.JsonObject) != null ||
                (info["project_id"] as? kotlinx.serialization.json.JsonPrimitive)?.content?.isNotBlank() == true
        } == true

    /** A chat opened from history starts its drift rules from the messages it already holds. */
    private fun seedDriftMemory(history: List<Pair<String, String>>) {
        if (driftSeeded) return
        driftSeeded = true
        driftMemory = driftMemory.copy(userTurns = history.count { it.first == "user" })
    }

    /**
     * Moves [userItem] into a new chat that starts from a summary of this one. True when the
     * move happened; false leaves the message here to be sent as usual.
     */
    private suspend fun moveToBranch(userItem: TranscriptItem.Message, title: String?, auto: Boolean): Boolean {
        val made = try {
            assist.branch(userItem.text, title, UUID.randomUUID().toString())
        } catch (e: Throwable) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            return false
        }
        val excerpt = _state.value.items.lastOrNull { it is TranscriptItem.Message && it.role == Role.Assistant && !it.streaming }
            ?.let { (it as TranscriptItem.Message).text.take(120) }
        _state.update { s ->
            s.copy(
                items = s.items.filterNot { it.key == userItem.key || (it is TranscriptItem.BranchOffer && it.messageKey == userItem.key) },
                running = false, turnStartedAt = null, status = null, triaging = false,
            )
        }
        _topicMoves.emit(TopicMoved(made.sessionId, made.title ?: title, made.summary, userItem.text, excerpt, auto))
        return true
    }

    /** The person took the "new topic" offer: ask [offer]'s message again in a branch. The reply here, if still running, is stopped. */
    fun acceptBranchOffer(offer: TranscriptItem.BranchOffer) {
        if (offer.busy) return
        _state.update { s -> s.copy(items = s.items.map { if (it.key == offer.key) offer.copy(busy = true) else it }) }
        scope.launch {
            val made = try {
                assist.branch(offer.text, offer.title, UUID.randomUUID().toString())
            } catch (e: Throwable) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                _state.update { s -> s.copy(items = s.items.map { if (it.key == offer.key) offer.copy(busy = false) else it }, error = e.friendlyMessage()) }
                return@launch
            }
            if (_state.value.running) runCatching { transport.interrupt() }
            driftMemory = com.ryderdavid.hermes.data.assist.DriftPolicy.accepted(driftMemory)
            val excerpt = _state.value.items.takeWhile { it.key != offer.messageKey }
                .lastOrNull { it is TranscriptItem.Message && it.role == Role.Assistant }?.let { (it as TranscriptItem.Message).text.take(120) }
            _state.update { s -> s.copy(items = s.items.filterNot { it.key == offer.key }) }
            _topicMoves.emit(TopicMoved(made.sessionId, made.title ?: offer.title, made.summary, offer.text, excerpt, auto = false))
        }
    }

    /** The person declined an offer, or undid a branch made for them: offers go quiet for a while. */
    fun dismissBranchOffer(offer: TranscriptItem.BranchOffer? = null) {
        driftMemory = com.ryderdavid.hermes.data.assist.DriftPolicy.dismissed(driftMemory)
        if (offer != null) _state.update { s -> s.copy(items = s.items.filterNot { it.key == offer.key }) }
    }

    // ---- Wiki capture ----

    /** After a round worth it, asks the gateway what it taught; saves at once in automatic mode. */
    private fun captureRound(options: AssistOptions) {
        if (!options.available || options.capture == com.ryderdavid.hermes.data.assist.CaptureMode.Off) return
        if (!roundWorthCapturing(_state.value.items)) return
        scope.launch {
            val result = runCatching { assist.capture() }.getOrNull() ?: return@launch
            if (result.items.isEmpty() || _state.value.running) return@launch
            val item = TranscriptItem.Capture("capture-${UUID.randomUUID()}", result.items)
            _state.update { it.copy(items = it.items + item) }
            if (options.capture == com.ryderdavid.hermes.data.assist.CaptureMode.Auto) saveCapture(item)
        }
    }

    /** Writes [item]'s notes (those still listed) to the wiki. */
    fun saveCapture(item: TranscriptItem.Capture) {
        val current = _state.value.items.firstOrNull { it.key == item.key } as? TranscriptItem.Capture ?: return
        if (current.saving || current.saved != null || current.notes.isEmpty()) return
        updateCapture(item.key) { it.copy(saving = true, error = null) }
        scope.launch {
            try {
                val saved = assist.saveCapture(current.notes)
                // The gateway refuses a note that holds a secret or has no body; none saved is a failure to show.
                if (saved.isEmpty()) updateCapture(item.key) { it.copy(saving = false, error = "The wiki refused these notes (a secret, or nothing to keep).") }
                else updateCapture(item.key) { it.copy(saving = false, saved = saved.map { n -> n.path }) }
            } catch (e: Throwable) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                updateCapture(item.key) { it.copy(saving = false, error = e.friendlyMessage()) }
            }
        }
    }

    /** Drops one note from an unsaved capture; the row goes when its last note does. */
    fun dropCaptureNote(item: TranscriptItem.Capture, noteId: String) {
        _state.update { s ->
            s.copy(items = s.items.mapNotNull {
                if (it.key == item.key && it is TranscriptItem.Capture && it.saved == null) {
                    it.copy(notes = it.notes.filterNot { n -> n.id == noteId }).takeIf { c -> c.notes.isNotEmpty() }
                } else it
            })
        }
    }

    fun dismissCapture(item: TranscriptItem.Capture) = _state.update { s -> s.copy(items = s.items.filterNot { it.key == item.key }) }

    private fun updateCapture(key: String, block: (TranscriptItem.Capture) -> TranscriptItem.Capture) {
        _state.update { s -> s.copy(items = s.items.map { if (it.key == key && it is TranscriptItem.Capture) block(it) else it }) }
    }

    fun stop() {
        scope.launch {
            runCatching { transport.interrupt() }
                .onFailure { _state.update { s -> s.copy(error = it.friendlyMessage()) } }
        }
    }

    fun answer(item: TranscriptItem.Request, answer: RequestAnswer, label: String) {
        scope.launch {
            try {
                transport.answer(item.request, answer)
                _state.update { s ->
                    s.copy(items = s.items.map { if (it.key == item.key) item.copy(answered = label) else it })
                }
            } catch (e: Throwable) {
                _state.update { it.copy(error = e.friendlyMessage()) }
            }
        }
    }

    fun setModel(option: ModelOption) {
        scope.launch { applyModel(option) }
    }

    fun rename(title: String) {
        val sid = _state.value.sessionId ?: return
        _state.update { it.copy(title = title) }
        scope.launch {
            runCatching { api.rename(sid, title) }.onFailure { e -> _state.update { it.copy(error = e.friendlyMessage()) } }
        }
    }

    fun dismissError() = _state.update { it.copy(error = null) }

    /** Whether this chat can be filed under a project: it is saved and on the desktop gateway connection. */
    val canMoveToProject: Boolean get() = transport.supportsProjects && _state.value.sessionId != null

    /** Files this chat under [projectId] (null: no project). Throws when the gateway refuses. */
    suspend fun moveToProject(projectId: String?) = transport.setProjectMembership(projectId)

    /** Whether this chat can be branched: it is saved, idle and on the desktop gateway connection. */
    val canBranch: Boolean get() = transport.supportsBranching && _state.value.sessionId != null

    /**
     * Makes a new chat holding this one's history up to and including [item] (the whole chat
     * when [item] is null or its last reply). The gateway copies the history; this chat is
     * left as it is. A [pinned] branch (queued while the chat was busy) always cuts through
     * [item], never the whole chat. Throws with a message the UI can show.
     */
    suspend fun branch(item: TranscriptItem.Message?, pinned: Boolean = false): BranchResult {
        val sid = _state.value.sessionId ?: throw IllegalStateException("Send a message before branching.")
        // A pinned reply may have been re-keyed by its stored row since it was pinned.
        val at = if (pinned) pinnedReply(_state.value.items, item) ?: item else item
        var cutoff = branchCutoff(_state.value.items, at, pinned)
        if (cutoff == BranchCutoff.NeedsRefresh && at != null) {
            // A reply that streamed in this session has no stored id yet: find its row in saved history.
            val saved = HistoryMapper.map(historySource.rows(sid))
            val row = saved.lastOrNull { it is TranscriptItem.Message && it.role == Role.Assistant && it.text == at.text }?.key?.let(::storedRowId)
            cutoff = row?.let { BranchCutoff.Through(it) } ?: throw IllegalStateException("This reply is not saved yet. Try again in a moment.")
        }
        val child = transport.branch((cutoff as? BranchCutoff.Through)?.rowId)
            ?: throw IllegalStateException("The gateway did not return the new chat.")
        // Stock's branch receipt names no title; the new chat takes its parent's until it is renamed.
        return BranchResult(child, null)
    }

    private fun reduce(event: ChatEvent) {
        when (event) {
            ChatEvent.MessageStart -> _state.update { it.copy(running = true, turnStartedAt = it.turnStartedAt ?: System.currentTimeMillis(), paused = null) }
            is ChatEvent.TextDelta -> appendText(event.text)
            is ChatEvent.Interim -> {
                event.text?.let { replaceCurrentText(it) }
                sealMessage()
            }
            is ChatEvent.MessageComplete -> {
                if (!event.text.isNullOrBlank()) replaceCurrentText(event.text)
                event.answeredBy?.let { by -> if (currentMessageKey != null) updateCurrent { it.copy(answeredBy = by) } else markLastReply(by) }
                sealMessage()
            }
            ChatEvent.TurnEnd -> finishTurnAfterRecovery(null)
            is ChatEvent.TurnError -> finishTurnAfterRecovery(event.message)
            is ChatEvent.Status -> _state.update { it.copy(status = event.text) }
            is ChatEvent.Reasoning -> updateCurrent { m ->
                m.copy(reasoning = if (event.replace) event.text else (m.reasoning.orEmpty() + event.text))
            }
            is ChatEvent.ToolStarted -> {
                sealMessage()
                val toolsKey = currentToolsKey ?: "live-tools-${UUID.randomUUID()}".also {
                    currentToolsKey = it
                    _state.update { s -> s.copy(items = s.items + TranscriptItem.Tools(it, emptyList())) }
                }
                updateTools(toolsKey) { tools ->
                    if (tools.any { it.id == event.tool.id }) tools.map { if (it.id == event.tool.id) event.tool else it }
                    else tools + event.tool
                }
                _state.update { it.copy(status = null) }
            }
            is ChatEvent.ToolUpdated -> updateAnyTool(event.id) { t ->
                t.copy(preview = event.preview ?: t.preview, purpose = event.purpose ?: t.purpose)
            }
            is ChatEvent.ToolFinished -> updateAnyTool(event.id) { t ->
                t.copy(
                    summary = event.summary ?: t.summary,
                    result = event.result ?: t.result,
                    error = event.error,
                    durationSeconds = event.durationSeconds,
                    state = if (event.error.isNullOrBlank()) ToolState.Done else ToolState.Failed,
                )
            }
            is ChatEvent.Title -> _state.update { it.copy(title = event.title) }
            is ChatEvent.Usage -> _state.update { it.copy(contextUsed = event.used ?: it.contextUsed, contextMax = event.max ?: it.contextMax) }
            is ChatEvent.Request -> {
                val exists = _state.value.items.any { it is TranscriptItem.Request && it.request.requestId == event.request.requestId }
                if (!exists) {
                    sealMessage()
                    currentToolsKey = null
                    _state.update { it.copy(items = it.items + TranscriptItem.Request("req-${event.request.requestId}", event.request)) }
                    onRequest(this, event.request)
                }
            }
            is ChatEvent.RequestCancelled -> _state.update { s ->
                s.copy(items = s.items.map {
                    if (it is TranscriptItem.Request && it.answered == null && (it.request.wireId == event.wireId || it.request.requestId == event.wireId)) {
                        it.copy(answered = "Handled elsewhere")
                    } else it
                })
            }
            is ChatEvent.Notice -> _state.update {
                it.copy(items = it.items + TranscriptItem.Notice("notice-${UUID.randomUUID()}", event.text, event.isError))
            }
            is ChatEvent.Bound -> _state.update { it.copy(sessionId = event.storedSessionId) }
            ChatEvent.Detached -> onDetached()
            is ChatEvent.Reattached -> onReattached(event)
            is ChatEvent.Paused -> onPaused(event.lost)
            is ChatEvent.ThreadSignal -> if (event.type == ChatEvent.ThreadSignal.SESSION_BOUND) {
                val sid = (event.payload["session_id"] as? kotlinx.serialization.json.JsonPrimitive)?.content
                _gatewayBinding.update { GatewayBinding(sid, event.payload["info"], (it?.generation ?: 0) + 1) }
            } else {
                _threadSignals.tryEmit(event)
            }
            is ChatEvent.Surface -> {
                // A new surface takes its place after what the turn has shown so far.
                val id = surfaces.apply(event.type, event.payload) ?: return
                if (_state.value.items.none { it is TranscriptItem.Surface && it.surfaceId == id }) {
                    sealMessage()
                    currentToolsKey = null
                    _state.update { it.copy(items = it.items + TranscriptItem.Surface("surface-$id", id)) }
                }
            }
        }
    }

    private fun appendText(text: String) {
        currentToolsKey = null
        val key = currentMessageKey
        if (key == null) {
            val newKey = "live-${UUID.randomUUID()}"
            currentMessageKey = newKey
            _state.update {
                it.copy(
                    items = it.items + TranscriptItem.Message(newKey, Role.Assistant, text, streaming = true, timestamp = System.currentTimeMillis()),
                    status = null,
                )
            }
        } else {
            updateCurrent { it.copy(text = it.text + text) }
        }
    }

    private fun replaceCurrentText(text: String) {
        if (currentMessageKey == null) appendText(text) else updateCurrent { it.copy(text = text) }
    }

    private fun updateCurrent(block: (TranscriptItem.Message) -> TranscriptItem.Message) {
        val key = currentMessageKey ?: run {
            appendText("")
            currentMessageKey!!
        }
        _state.update { s ->
            s.copy(items = s.items.map { if (it.key == key && it is TranscriptItem.Message) block(it) else it })
        }
    }

    /** The reply was already sealed (an interim came first): the route goes on the turn's last reply. */
    private fun markLastReply(by: com.ryderdavid.hermes.core.model.AnsweredBy) {
        _state.update { s ->
            val last = s.items.lastOrNull { it is TranscriptItem.Message && it.role == Role.Assistant } ?: return@update s
            s.copy(items = s.items.map { if (it.key == last.key) (it as TranscriptItem.Message).copy(answeredBy = by) else it })
        }
    }

    private fun sealMessage() {
        val key = currentMessageKey ?: return
        currentMessageKey = null
        _state.update { s ->
            s.copy(items = s.items.mapNotNull {
                if (it.key == key && it is TranscriptItem.Message) {
                    if (it.text.isBlank() && it.reasoning.isNullOrBlank()) null else it.copy(streaming = false)
                } else it
            })
        }
    }

    private fun updateTools(key: String, block: (List<com.ryderdavid.hermes.core.model.ToolActivity>) -> List<com.ryderdavid.hermes.core.model.ToolActivity>) {
        _state.update { s -> s.copy(items = s.items.map { if (it.key == key && it is TranscriptItem.Tools) it.copy(tools = block(it.tools)) else it }) }
    }

    private fun updateAnyTool(id: String, block: (com.ryderdavid.hermes.core.model.ToolActivity) -> com.ryderdavid.hermes.core.model.ToolActivity) {
        _state.update { s ->
            s.copy(items = s.items.map { item ->
                if (item is TranscriptItem.Tools && item.tools.any { it.id == id }) {
                    item.copy(tools = item.tools.map { if (it.id == id) block(it) else it })
                } else item
            })
        }
    }

    private fun finishTurn(error: String?) {
        sealMessage()
        currentToolsKey = null
        settleRecovery()
        val wasRunning = _state.value.running
        _state.update { s ->
            val items = s.items.map { item ->
                when (item) {
                    is TranscriptItem.Tools -> item.copy(tools = item.tools.map {
                        if (it.state == ToolState.Running) it.copy(state = if (error == null) ToolState.Done else ToolState.Failed) else it
                    })
                    is TranscriptItem.Message -> if (item.streaming) item.copy(streaming = false) else item
                    else -> item
                }
            }
            val withError = if (error != null) {
                items + TranscriptItem.Notice("notice-${UUID.randomUUID()}", if (error == "Stopped") "Stopped" else error, isError = error != "Stopped")
            } else items
            s.copy(items = withError, running = false, status = null, turnStartedAt = null, recovering = false, triaging = false)
        }
        if (wasRunning && error == null) captureRound(assistOptions())
        if (wasRunning) {
            val s = _state.value
            val preview = s.items.lastOrNull { it is TranscriptItem.Message && it.role == Role.Assistant }
                ?.let { (it as TranscriptItem.Message).text.take(200) }
            onTurnFinished(TurnOutcome(key, s.sessionId, s.title, preview, error))
            // The gateway names new chats after the first turn.
            val sid = s.sessionId
            if (sid != null && s.title.isNullOrBlank()) {
                scope.launch {
                    runCatching { historySource.title(sid) }.getOrNull()?.let { t -> _state.update { it.copy(title = t) } }
                }
            }
            // Keep the recovery watermark current without touching the transcript.
            if (sid != null && recoveryEnabled) scope.launch { runCatching { historySource.rows(sid) }.onSuccess { lastRows = it } }
        }
    }

    fun close() {
        resyncJob?.cancel()
        transport.close()
    }

    // ---- A turn lost across a gateway restart (hermes-app-awg) ----

    /**
     * The gateway's word on a lost turn. Paused: no agent runs, so the turn this chat thought was
     * running stops (no working line, no timer, no "finished" notification) and the paused card shows
     * instead; what was sent stays saved on the gateway. Not paused: only a pause shown here clears.
     */
    private fun onPaused(lost: LostTurn?) {
        if (lost == null) {
            if (_state.value.paused != null) _state.update { it.copy(paused = null) }
            return
        }
        sealMessage()
        currentToolsKey = null
        settleRecovery()
        _state.update {
            it.copy(paused = lost, running = false, turnStartedAt = null, status = null, recovering = false, triaging = false)
        }
    }

    /**
     * Drops the lost turn (`prompt.resolve_unknown`; it is never re-run). The messages held behind it
     * then run, so the chat shows working until their turn ends. A refusal keeps the pause and says why.
     */
    fun discardLostTurn() {
        val lost = _state.value.paused ?: return
        if (_state.value.discarding) return
        _state.update { it.copy(discarding = true) }
        scope.launch {
            try {
                transport.resolveLostTurn(lost)
            } catch (e: Throwable) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                _state.update { it.copy(discarding = false, error = "Could not discard the lost turn: ${e.friendlyMessage()}") }
                return@launch
            }
            val runsNext = lost.held > 0
            _state.update {
                it.copy(
                    paused = null, discarding = false,
                    running = it.running || runsNext,
                    turnStartedAt = if (runsNext) it.turnStartedAt ?: clock() else it.turnStartedAt,
                )
            }
        }
    }

    // ---- Turn recovery ----

    /** Write-ahead: record the turn before the prompt leaves, so a crash mid-send can still settle it. */
    private suspend fun journalTurn() {
        if (!recoveryEnabled) return
        val sid = _state.value.sessionId ?: return
        val turn = JournaledTurn(
            connectionId = connectionId!!,
            sessionId = sid,
            submittedAt = clock(),
            watermark = TurnRecovery.highestRowId(lastRows),
            legacyTerminalCount = TurnRecovery.legacyTerminalCount(lastRows),
        )
        activeTurn = turn
        runCatching { journal!!.put(turn) }
    }

    private fun dropJournaledTurn() {
        val turn = activeTurn ?: pending ?: return
        activeTurn = null
        pending = null
        scope.launch { runCatching { journal?.remove(turn.connectionId, turn.sessionId) } }
    }

    /** A restarted app finds a turn it sent before it died: show it running and settle it once resumed. */
    private suspend fun restoreJournaledTurn(sessionId: String) {
        if (!recoveryEnabled) return
        val turn = runCatching { journal!!.find(connectionId!!, sessionId) }.getOrNull() ?: return
        activeTurn = turn
        pending = turn
        _state.update {
            it.copy(running = true, recovering = true, turnStartedAt = turn.submittedAt, status = "Recovering the reply")
        }
    }

    /** The send was written but never answered (Flutter `_holdUnconfirmedSend`): keep the bubble, settle from history. */
    private fun holdUnconfirmedSend() {
        val turn = (activeTurn ?: return).copy(awaitingUserTurn = true)
        activeTurn = turn
        val alreadyRecovering = pending != null
        pending = turn
        scope.launch { runCatching { journal?.put(turn) } }
        _state.update { s ->
            val withNotice = if (alreadyRecovering) s.items
            else s.items + TranscriptItem.Notice("notice-${UUID.randomUUID()}", "Sent. Waiting for Hermes to confirm.")
            s.copy(items = withNotice, running = true, recovering = true, status = "Waiting for Hermes to confirm")
        }
        requestResync()
    }

    private fun onDetached() {
        connected = false
        resyncJob?.cancel()
        val turn = activeTurn ?: return
        if (!_state.value.running) return
        val newlyPending = pending == null
        pending = pending ?: turn
        _state.update { s ->
            val withNotice = if (newlyPending) {
                s.items + TranscriptItem.Notice(
                    "notice-${UUID.randomUUID()}",
                    "Connection lost. The reply continues on the server and appears here when Hermes reconnects.",
                )
            } else s.items
            s.copy(items = withNotice, recovering = true, status = "Reconnecting")
        }
    }

    private fun onReattached(event: ChatEvent.Reattached) {
        connected = true
        if (pending == null) return
        // An inflight error was already reported as TurnError, which settled the turn.
        if (event.error != null) return
        _state.update { it.copy(status = if (event.running) "Reconnected, still working" else "Fetching the reply") }
        requestResync()
    }

    /** Terminal events: while recovering, a success means history now holds the reply, so it replaces the transcript. */
    private fun finishTurnAfterRecovery(error: String?) {
        val wasPending = pending
        if (wasPending == null) {
            finishTurn(error)
            return
        }
        if (error != null) {
            finishTurn(if (error == "Stopped") error else "The detached reply failed: $error")
            return
        }
        finishTurn(null)
        val sid = _state.value.sessionId ?: return
        scope.launch {
            val rows = runCatching { historySource.rows(sid) }.getOrNull() ?: return@launch
            if (TurnRecovery.hasTerminalAssistantAfter(rows, wasPending.watermark, wasPending.legacyTerminalCount) && !_state.value.running) {
                lastRows = rows
                _state.update { it.copy(items = HistoryMapper.map(rows)) }
            }
        }
    }

    /** Clears recovery bookkeeping when a turn ends, however it ends. */
    private fun settleRecovery() {
        resyncJob?.cancel()
        resyncJob = null
        dropJournaledTurn()
    }

    private fun requestResync() {
        if (!connected || pending == null) return
        resyncJob?.cancel()
        resyncJob = scope.launch {
            var attempt = 0
            while (pending != null && connected) {
                if (resyncOnce()) return@launch
                kotlinx.coroutines.delay(TurnRecovery.retryDelayMs(attempt++))
            }
        }
    }

    /** One look at stored history; true when the turn settled. Failures and gaps retry; nothing is resent. */
    private suspend fun resyncOnce(): Boolean {
        var turn = pending ?: return true
        val sid = _state.value.sessionId ?: turn.sessionId
        val rows = try {
            historySource.rows(sid)
        } catch (e: Throwable) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            return false // A 404 or network blip is not an empty transcript.
        }
        if (pending == null) return true
        if (turn.awaitingUserTurn) {
            // The gateway has not recorded the unconfirmed prompt (yet): keep the bubble and look again.
            if (!TurnRecovery.hasUserTurnAfter(rows, turn.watermark)) return false
            turn = turn.copy(awaitingUserTurn = false)
            pending = turn
            activeTurn = turn
            runCatching { journal?.put(turn) }
            _state.update { it.copy(status = "Hermes is working") }
        }
        if (!TurnRecovery.hasTerminalAssistantAfter(rows, turn.watermark, turn.legacyTerminalCount)) return false
        lastRows = rows
        currentMessageKey = null
        currentToolsKey = null
        _state.update { it.copy(items = HistoryMapper.map(rows)) }
        resyncJob = null // finishTurn must not cancel the coroutine running it
        finishTurn(null)
        return true
    }
}


/** [item] placed straight after the row keyed [key], or at the end when that row is gone. */
internal fun List<TranscriptItem>.insertAfter(key: String, item: TranscriptItem): List<TranscriptItem> {
    val at = indexOfFirst { it.key == key }
    return if (at < 0) this + item else subList(0, at + 1) + item + subList(at + 1, size)
}

/**
 * Whether the round that just ended could have taught something: its reply is more than a
 * few lines, or it used tools. Short answers and acknowledgements are not worth a model call.
 */
internal fun roundWorthCapturing(items: List<TranscriptItem>): Boolean {
    val start = items.indexOfLast { it is TranscriptItem.Message && it.role == Role.User }
    if (start < 0) return false
    val round = items.subList(start + 1, items.size)
    val replied = round.filterIsInstance<TranscriptItem.Message>().sumOf { it.text.length }
    val usedTools = round.any { it is TranscriptItem.Tools && it.tools.isNotEmpty() }
    return replied >= 600 || (usedTools && replied >= 200)
}
