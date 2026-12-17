package com.ryderdavid.hermes.data.workspace

import com.ryderdavid.hermes.core.json.arrAt
import com.ryderdavid.hermes.core.json.asString
import com.ryderdavid.hermes.core.json.bool
import com.ryderdavid.hermes.core.json.obj
import com.ryderdavid.hermes.core.json.str
import com.ryderdavid.hermes.core.model.KeySlot
import com.ryderdavid.hermes.core.model.ModelProvider
import com.ryderdavid.hermes.core.model.PendingRequest
import com.ryderdavid.hermes.core.model.Project
import com.ryderdavid.hermes.core.model.ResolvedConnection
import com.ryderdavid.hermes.core.model.Session
import com.ryderdavid.hermes.core.network.DashboardApi
import com.ryderdavid.hermes.core.network.GatewayApi
import com.ryderdavid.hermes.core.network.GatewaySocket
import com.ryderdavid.hermes.core.network.RpcException
import com.ryderdavid.hermes.core.network.SocketState
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import com.ryderdavid.hermes.data.chat.ChatController
import com.ryderdavid.hermes.data.chat.SocketChatTransport
import com.ryderdavid.hermes.data.chat.SseChatTransport
import com.ryderdavid.hermes.data.chat.TurnOutcome
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.collectLatest
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.util.UUID

/**
 * Something waiting on the person, with the chat it belongs to: a gateway [request], or an
 * autopilot chat whose card came back ([autopilot]: a test build to try, or a question).
 */
data class AttentionItem(
    val chatKey: String,
    val sessionId: String?,
    val title: String?,
    val request: PendingRequest? = null,
    val autopilot: com.ryderdavid.hermes.data.autopilot.AutopilotPhase? = null,
)

/** The autopilot chats whose card needs the owner, as attention items keyed by session id. */
internal fun autopilotAttention(cards: Map<String, com.ryderdavid.hermes.data.autopilot.AutopilotCard>): List<AttentionItem> =
    cards.values.filter { it.phase.needsYou }.sortedBy { it.link.createdAt }
        .map { AttentionItem(it.link.sessionId, it.link.sessionId, it.link.title, autopilot = it.phase) }

/**
 * Everything bound to one saved server: its clients, its shared socket and
 * the chats open on it. Chats outlive their screens; the workspace is
 * closed when the person switches server.
 */
class Workspace(
    val resolved: ResolvedConnection,
    /** This phone's assist choices (auto-route, auto-branch), read at every send. */
    private val assistChoices: () -> com.ryderdavid.hermes.data.assist.AssistChoices = { com.ryderdavid.hermes.data.assist.AssistChoices() },
) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val connection get() = resolved.connection
    val api = GatewayApi(resolved)
    val dashboard = DashboardApi(resolved)
    val usesSocket = resolved.usesWebSocket

    val socket: GatewaySocket? = if (usesSocket) GatewaySocket(resolved, DashboardApi(resolved)) else null

    val socketState: StateFlow<SocketState> = socket?.state ?: MutableStateFlow(SocketState.Ready)

    /**
     * Which optional backends this server has (spec app-on-stock-hermes: features without a
     * backend are hidden). The socket probes its families after every connect; the dashboard's
     * (`/api/gemini/...`) is read here. A connection without the socket has none of the socket ones.
     */
    val featureGate: com.ryderdavid.hermes.core.network.GatewayFeatures = socket?.features ?: com.ryderdavid.hermes.core.network.GatewayFeatures()
    val features: StateFlow<Map<com.ryderdavid.hermes.core.network.GatewayFeature, Boolean>> get() = featureGate.known

    /** The server's name as the person saved it, for "Reconnecting to …". */
    val serverName: String get() = connection.label.ifBlank { connection.host }

    /**
     * Reconnects the socket at once when it is down (foreground, network back,
     * "Try now"); a healthy socket is kept. No-op without the desktop gateway.
     */
    fun reconnectNow(reason: String) {
        socket?.reconnectNow(reason)
    }

    private val chats = linkedMapOf<String, ChatController>()
    private val _chatList = MutableStateFlow<List<ChatController>>(emptyList())

    private val _outcomes = MutableSharedFlow<TurnOutcome>(extraBufferCapacity = 16)
    val outcomes: SharedFlow<TurnOutcome> = _outcomes

    private val _attentionEvents = MutableSharedFlow<AttentionItem>(extraBufferCapacity = 16)
    /** Fires when a new request arrives, for notifications. */
    val attentionEvents: SharedFlow<AttentionItem> = _attentionEvents

    /** The chats open on this server, for digests that look across them (Home). */
    val openChats: StateFlow<List<ChatController>> = _chatList

    /** Keys of chats with a turn in progress. */
    val runningChats: StateFlow<Set<String>> = _chatList.flatMapLatest { list ->
        if (list.isEmpty()) flowOf(emptySet())
        else combine(list.map { c -> c.state.map { s -> if (s.running) c.key else null } }) { keys -> keys.filterNotNull().toSet() }
    }.stateIn(scope, SharingStarted.Eagerly, emptySet())

    /** The gateway's live session states (`session.active_list`); null until it answers, or on an old gateway. */
    private val gatewayLive: kotlinx.coroutines.flow.Flow<Map<String, LiveStatus>?> = kotlinx.coroutines.flow.flow {
        val s = socket ?: run { emit(null); return@flow }
        while (true) {
            val live = try {
                parseActiveList(s.call("session.active_list", timeoutMs = 10_000))
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            emit(live)
            kotlinx.coroutines.delay(LIVE_POLL_MS)
        }
    }

    /**
     * Which chats are working or waiting (live-session-status): this app's chats, by controller
     * key and session id, merged with the gateway's live states, so a turn run from another
     * client counts too. Polled only while a screen collects it.
     */
    val activity: StateFlow<SessionActivity> = combine(
        _chatList.flatMapLatest { list ->
            if (list.isEmpty()) flowOf(emptyList())
            else combine(list.map { c -> c.state.map { s -> LocalLive(c.key, s.sessionId, s.running, s.pendingRequests.isNotEmpty(), s.paused != null) } }) { it.toList() }
        },
        gatewayLive,
    ) { local, gateway ->
        val working = HashSet<String>()
        val waiting = HashSet<String>()
        val paused = HashSet<String>()
        for (c in local) {
            val ids = listOfNotNull(c.key, c.sessionId)
            if (c.asking) waiting += ids else if (c.running) working += ids
            if (c.paused) paused += ids
        }
        sessionActivity(working, waiting, gateway, paused)
    }.stateIn(scope, SharingStarted.WhileSubscribed(5_000), SessionActivity())

    /** One open chat's own live flags, for [activity]. */
    private data class LocalLive(val key: String, val sessionId: String?, val running: Boolean, val asking: Boolean, val paused: Boolean)

    /** Every unanswered request across open chats, then every autopilot chat whose card needs the owner. */
    val attention: StateFlow<List<AttentionItem>> by lazy {
        combine(
            _chatList.flatMapLatest { list ->
                if (list.isEmpty()) flowOf(emptyList())
                else combine(list.map { c ->
                    c.state.map { s -> s.pendingRequests.map { AttentionItem(c.key, s.sessionId, s.title, it.request) } }
                }) { lists -> lists.flatMap { it } }
            },
            autopilot.cards.map(::autopilotAttention),
        ) { requests, autopilots -> requests + autopilots }
            .stateIn(scope, SharingStarted.Eagerly, emptyList())
    }

    /** The needs-you plugin: chats whose last reply ended with a question (absent → none). */
    private val needsYouSource: com.ryderdavid.hermes.data.needsyou.NeedsYouSource =
        com.ryderdavid.hermes.data.needsyou.NeedsYouClient(dashboard)
    private val _questions = MutableStateFlow<List<com.ryderdavid.hermes.data.needsyou.QuestionEntry>>(emptyList())
    /** Session id → the `askedAt` the owner marked handled, so that question stays hidden until a newer one. */
    private val _handled = MutableStateFlow<Map<String, Double>>(emptyMap())

    /** Re-reads the plugin; failures keep the last answer. */
    suspend fun refreshQuestions() {
        val q = try {
            needsYouSource.questions()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            return
        }
        _questions.value = q.orEmpty()
    }

    private val questionPoll: kotlinx.coroutines.flow.Flow<Unit> = kotlinx.coroutines.flow.flow {
        while (true) {
            refreshQuestions()
            emit(Unit)
            kotlinx.coroutines.delay(LIVE_POLL_MS)
        }
    }

    /**
     * Every chat waiting on the owner (spec chat-needs-you): pending prompts, the gateway's
     * `waiting`, and finished replies that ended with a question. Polled while a screen collects it.
     */
    // Lazy: [attention] reads [autopilot], which is declared (and so initialized) further down.
    val needsYou: StateFlow<com.ryderdavid.hermes.data.needsyou.NeedsYouState> by lazy { combine(
        _questions, attention, activity, _handled, questionPoll,
    ) { questions, att, act, handled, _ ->
        com.ryderdavid.hermes.data.needsyou.mergeNeedsYou(
            questions = questions,
            // Autopilot entries carry no request: the chat still needs the owner, without prompt text.
            prompts = att.map { com.ryderdavid.hermes.data.needsyou.PromptChat(it.chatKey, it.sessionId, it.request?.let(::promptText)) },
            waiting = act.waiting,
            working = act.working - act.waiting - act.paused,
            handled = handled,
        )
    }.stateIn(scope, SharingStarted.WhileSubscribed(5_000), com.ryderdavid.hermes.data.needsyou.NeedsYouState()) }

    /** The question the chat is waiting on, if that is why it needs the owner. */
    fun questionFor(sessionId: String) = _questions.value.firstOrNull { it.sessionId == sessionId }

    /**
     * Open chats whose workers ask the owner something. Reads the same threads controllers Home
     * shows; only the session id and the question count are watched, so streaming does not recompute it.
     */
    // Lazy: [threads] is declared further down.
    val workerQuestions: StateFlow<List<com.ryderdavid.hermes.data.needsyou.WorkerAsk>> by lazy {
        _chatList.flatMapLatest { list ->
            val flows = list.mapNotNull { c ->
                val t = threads.forChat(c) ?: return@mapNotNull null
                combine(
                    t.state.map { it.needsYouCount }.distinctUntilChanged(),
                    c.state.map { it.sessionId }.distinctUntilChanged(),
                ) { n, sid -> if (n > 0) com.ryderdavid.hermes.data.needsyou.WorkerAsk(c.key, sid, n) else null }
            }
            if (flows.isEmpty()) flowOf(emptyList()) else combine(flows) { asks -> asks.filterNotNull() }
        }.distinctUntilChanged().stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())
    }

    /**
     * What Home lists under Needs you and the one count the Home tab badge and the section header
     * share (spec chat-needs-you): chats, worker questions, build offers and the pending build.
     */
    val needsYouSummary: StateFlow<com.ryderdavid.hermes.data.needsyou.NeedsYouSummary> by lazy {
        combine(needsYou, workerQuestions, devLoop.cards, devLoop.pendingNeedsYou) { chats, workers, offers, pending ->
            com.ryderdavid.hermes.data.needsyou.needsYouSummary(chats, workers, offers, pending)
        }.stateIn(scope, SharingStarted.WhileSubscribed(5_000), com.ryderdavid.hermes.data.needsyou.NeedsYouSummary())
    }

    /**
     * Hides the chat's question at once and tells the plugin; restores it and throws when the
     * plugin refuses, so the caller can say so.
     */
    suspend fun markHandled(sessionId: String) {
        val asked = questionFor(sessionId)?.askedAt ?: return
        _handled.update { it + (sessionId to asked) }
        try {
            needsYouSource.markHandled(sessionId)
        } catch (e: Exception) {
            if (e !is kotlinx.coroutines.CancellationException) _handled.update { it - sessionId }
            throw e
        }
        _questions.update { list -> list.filterNot { it.sessionId == sessionId } }
    }

    private fun promptText(r: com.ryderdavid.hermes.core.model.PendingRequest): String? = when (r) {
        is com.ryderdavid.hermes.core.model.PendingRequest.Approval -> r.description?.takeIf { it.isNotBlank() } ?: r.command
        is com.ryderdavid.hermes.core.model.PendingRequest.Clarify -> r.questions.firstOrNull()?.text
        is com.ryderdavid.hermes.core.model.PendingRequest.Secret -> r.prompt
        else -> null
    }

    /** The dev-loop plugin: development requests and build approvals (hidden when the server has none). */
    val devLoop = com.ryderdavid.hermes.data.devloop.DevLoop(
        source = com.ryderdavid.hermes.data.devloop.DevLoopClient(dashboard),
        scope = scope,
        runningPackage = com.ryderdavid.hermes.BuildConfig.APPLICATION_ID,
        deviceModel = android.os.Build.MODEL.orEmpty(),
        currentBoard = { com.ryderdavid.hermes.data.kanban.KanbanClient(dashboard).boards().current },
    )

    /** Project chats handed to autopilot Kanban cards (project-chat-autopilot). */
    val autopilot = com.ryderdavid.hermes.data.autopilot.AutopilotTracker(
        source = com.ryderdavid.hermes.data.kanban.KanbanClient(dashboard),
        connectionId = connection.id,
        store = com.ryderdavid.hermes.data.autopilot.AutopilotLinks.installed ?: com.ryderdavid.hermes.data.autopilot.MemoryAutopilotLinkStore(),
        scope = scope,
        offers = devLoop.offers,
        onUnknownOffer = { runCatching { devLoop.refreshOffers() } },
    )

    /** The gateway's assist service: settings, wiki search, and whether it exists at all. */
    val assist = com.ryderdavid.hermes.data.assist.AssistService { method, params, timeoutMs -> socket?.call(method, params, timeoutMs = timeoutMs) }

    private fun assistOptions(): com.ryderdavid.hermes.data.chat.AssistOptions {
        val choices = assistChoices()
        return com.ryderdavid.hermes.data.chat.AssistOptions(
            available = assist.available.value == true,
            autoRoute = choices.autoRoute,
            autoBranch = if (assist.settings.value.driftAvailable) choices.autoBranch else com.ryderdavid.hermes.data.assist.AutoBranchMode.Off,
            capture = if (assist.settings.value.captureAvailable) assist.settings.value.captureMode else com.ryderdavid.hermes.data.assist.CaptureMode.Off,
        )
    }

    init {
        socket?.start()
        // The assist service follows the feature gate: its settings are read when the gateway has it
        // (again after each reconnect's probe), and it is off when the gateway has none.
        if (socket != null) scope.launch {
            featureGate.known.map { it[com.ryderdavid.hermes.core.network.GatewayFeature.Assist] }
                .distinctUntilChanged()
                .collect { present ->
                    when (present) {
                        true -> runCatching { assist.refresh(force = true) }
                        false -> assist.markUnavailable()
                        null -> Unit
                    }
                }
        }
        // REST families: read once per (re)connect.
        scope.launch {
            socketState.collect { st -> if (st == SocketState.Ready) probeRestFeatures() }
        }
        // Build offers are read when the app comes back to the front (and after each probe).
        scope.launch {
            runCatching { androidx.lifecycle.ProcessLifecycleOwner.get().lifecycle.currentStateFlow }.getOrNull()
                ?.map { it.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED) }?.distinctUntilChanged()
                ?.collect { front -> if (front) devLoop.onFront()?.let { featureGate.set(com.ryderdavid.hermes.core.network.GatewayFeature.DevLoop, it) } }
        }
        // Autopilot cards are read on a timer while the app is in front (and once when it returns).
        scope.launch {
            runCatching { androidx.lifecycle.ProcessLifecycleOwner.get().lifecycle.currentStateFlow }.getOrNull()
                ?.map { it.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED) }?.distinctUntilChanged()
                ?.collectLatest { front ->
                    while (front) {
                        autopilot.refresh()
                        kotlinx.coroutines.delay(AUTOPILOT_POLL_MS)
                    }
                }
        }
        // Turn recovery: reopen chats whose turn was in flight when the app last died.
        com.ryderdavid.hermes.data.chat.recoverJournaledTurns(this)
    }

    /** The live controller for [sessionId], or a new draft chat when null (inside [projectId], if given). */
    fun chat(sessionId: String?, projectId: String? = null): ChatController {
        sessionId?.let { id -> chats.values.firstOrNull { it.state.value.sessionId == id }?.let { return it } }
        val key = sessionId ?: "draft-${UUID.randomUUID()}"
        chats[key]?.let { return it }
        val transport = socket?.let { SocketChatTransport(it) } ?: SseChatTransport(resolved)
        val controller = ChatController(
            key = key,
            initialSessionId = sessionId,
            api = api,
            transport = transport,
            scope = scope,
            onTurnFinished = {
                _outcomes.tryEmit(it)
                // The plugin records the question as the turn ends; read it shortly after.
                scope.launch { kotlinx.coroutines.delay(800); refreshQuestions() }
            },
            onRequest = { c, r -> _attentionEvents.tryEmit(AttentionItem(c.key, c.state.value.sessionId, c.state.value.title, r)) },
            supportsRequests = socket != null,
            journal = com.ryderdavid.hermes.data.chat.TurnJournals.installed,
            connectionId = connection.id,
            projectId = if (sessionId == null) projectId else null,
            assistOptions = ::assistOptions,
            drafts = com.ryderdavid.hermes.data.chat.Drafts.installed,
        )
        chats[key] = controller
        _chatList.update { it + controller }
        controller.start()
        return controller
    }

    fun chatByKey(key: String): ChatController? = chats[key]

    /** Drops idle chats the person has left, keeping running ones alive. */
    fun release(key: String) {
        val c = chats[key] ?: return
        val s = c.state.value
        if (!s.running && s.pendingRequests.isEmpty() && chats.size > 6) {
            chats.remove(key)
            c.close()
            _chatList.update { it - c }
            threads.release(key)
        }
    }

    // Models: dashboard first, then the gateway's own copy.
    suspend fun modelProviders(): List<ModelProvider> = runCatching { dashboard.modelOptions() }
        .getOrElse { DashboardApi.parseModelOptions(api.modelOptions()) }

    private val _defaultModel = MutableStateFlow<com.ryderdavid.hermes.core.model.CurrentModel?>(null)
    /** The profile's default model, which a chat without its own pick uses; null until read (or unreadable). */
    val defaultModel: StateFlow<com.ryderdavid.hermes.core.model.CurrentModel?> = _defaultModel.asStateFlow()
    private var defaultModelJob: kotlinx.coroutines.Job? = null

    /** Reads [defaultModel] once per connection; [force] reads it again (after Settings changed it). */
    fun loadDefaultModel(force: Boolean = false) {
        if (!force && (_defaultModel.value != null || defaultModelJob?.isActive == true)) return
        defaultModelJob = scope.launch {
            runCatching { dashboard.modelInfo() }.onSuccess { if (!it.model.isNullOrBlank()) _defaultModel.value = it }
        }
    }

    private val subscriptionUsageClient = com.ryderdavid.hermes.data.usage.SubscriptionUsageClient(dashboard)
    private val _subscriptionUsage = MutableStateFlow<com.ryderdavid.hermes.data.usage.SubscriptionUsageSnapshot?>(null)
    /** Subscription quota snapshot for configured providers; null when unavailable or plugin absent. */
    val subscriptionUsage: StateFlow<com.ryderdavid.hermes.data.usage.SubscriptionUsageSnapshot?> = _subscriptionUsage.asStateFlow()
    private var subscriptionUsageJob: kotlinx.coroutines.Job? = null
    private var subscriptionUsageFetchedAtMs: Long = 0L

    /** Fetches subscription usage from the host plugin, throttled to once per minute unless [force] is true. */
    fun loadSubscriptionUsage(force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!force && (subscriptionUsageJob?.isActive == true || (now - subscriptionUsageFetchedAtMs) < 60_000L)) return
        subscriptionUsageJob = scope.launch {
            val snap = subscriptionUsageClient.fetch(forceRefresh = force)
            subscriptionUsageFetchedAtMs = System.currentTimeMillis()
            _subscriptionUsage.value = snap
        }
    }

    // Projects live only on the socket.
    suspend fun projects(): List<Project>? {
        val s = socket ?: return null
        s.awaitReady()
        val result = try {
            s.call("projects.list").obj
        } catch (e: RpcException) {
            if (e.code == -32601) return null else throw e
        }
        return result?.arrAt("projects")?.mapNotNull { p ->
            val o = p.obj ?: return@mapNotNull null
            Project(
                id = o.str("id") ?: return@mapNotNull null,
                name = o.str("name") ?: "Project",
                description = o.str("description"),
                primaryPath = o.str("primary_path"),
                archived = o.bool("archived") ?: false,
                color = o.str("color"),
            )
        }.orEmpty()
    }

    suspend fun createProject(name: String, description: String?) {
        val s = socket ?: return
        s.awaitReady()
        s.call("projects.create", buildJsonObject { put("name", name); description?.let { put("description", it) } })
    }

    /** Removes the project from the list. Its folder on the server and its chats stay. */
    suspend fun deleteProject(id: String) {
        val s = socket ?: throw RpcException(-32601, "Projects need the desktop gateway")
        s.awaitReady()
        s.call("projects.delete", buildJsonObject { put("id", id) })
    }

    suspend fun archiveProject(id: String, restore: Boolean) {
        socket?.call("projects.archive", buildJsonObject { put("id", id); if (restore) put("restore", true) })
    }

    /** Project id → its session ids, filled once per connection for [projectPathFor]. */
    private var sessionProjectIndex: Map<String, String>? = null
    private var projectPaths: Map<String, String?> = emptyMap()

    /**
     * The working folder of a chat: its project's primary path. A draft started in a project
     * knows [draftProjectId]; other chats are looked up in a cached project → sessions index
     * (one `projects.list` plus one cheap `project_sessions` per project). Null for chats
     * outside any project or without the desktop gateway.
     */
    suspend fun projectPathFor(sessionId: String?, draftProjectId: String?): String? =
        (projectLookup(sessionId, draftProjectId) as? ProjectLookup.Found)?.path

    /**
     * The project of a chat ([projectPathFor]'s lookup). [ProjectLookup.None] only for a stored
     * chat when every read succeeded; a draft, a gateway without projects or a failed read is
     * [ProjectLookup.Unknown].
     */
    suspend fun projectLookup(sessionId: String?, draftProjectId: String?): ProjectLookup {
        if (socket == null) return ProjectLookup.Unknown
        if (projectPaths.isEmpty() || (sessionId != null && sessionProjectIndex?.containsKey(sessionId) != true)) {
            val all = try {
                projects()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            } ?: return draftProjectId?.let { ProjectLookup.Found(it, null) } ?: ProjectLookup.Unknown
            val projects = all.filter { !it.archived }
            projectPaths = projects.associate { it.id to it.primaryPath }
            val index = mutableMapOf<String, String>()
            var complete = true
            for (p in projects) {
                val ids = try {
                    val s = socket ?: return ProjectLookup.Unknown
                    parseProjectSessions(
                        s.call("projects.project_sessions", buildJsonObject { put("project_id", p.id); put("session_limit", 200) }).obj,
                    ).map { it.id }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    complete = false
                    emptyList()
                }
                ids.forEach { index[it] = p.id }
            }
            sessionProjectIndex = index
            indexComplete = complete
        }
        val projectId = draftProjectId ?: sessionId?.let { sessionProjectIndex?.get(it) }
        return when {
            projectId != null -> ProjectLookup.Found(projectId, projectPaths[projectId])
            sessionId != null && indexComplete -> ProjectLookup.None
            else -> ProjectLookup.Unknown
        }
    }

    /** Whether the last index read had every project's sessions. */
    private var indexComplete = false

    /**
     * Records that chat [sessionId] now belongs to [projectId] (null: no project) after an
     * accepted move, so the next [projectLookup] answers it without a stale cache. A chat moved
     * out of every project is dropped from the index, and the next lookup asks the gateway.
     */
    fun noteSessionProject(sessionId: String, projectId: String?) {
        val index = sessionProjectIndex?.toMutableMap() ?: return
        index.remove(sessionId)
        if (projectId != null && projectPaths.containsKey(projectId)) index[sessionId] = projectId
        sessionProjectIndex = index
    }

    suspend fun projectSessionIds(id: String): List<String> =
        projectSessions(id).map { it.id }

    /**
     * The project's chats from the [sessionLimit] most recently active sessions (the gateway
     * reads that window across all projects before grouping).
     */
    suspend fun projectSessions(id: String, sessionLimit: Int = 50): List<Session> {
        val s = socket ?: return emptyList()
        s.awaitReady()
        val result = s.call("projects.project_sessions", buildJsonObject { put("project_id", id); put("session_limit", sessionLimit) }).obj
        val parsed = parseProjectSessions(result)
        return parsed.map { session ->
            val isStub = session.title == null && session.preview == null && session.startedAt == null && session.lastActive == null
            if (isStub) runCatching { api.session(session.id) }.getOrNull() ?: session else session
        }
    }

    suspend fun keys(): List<KeySlot>? {
        val s = socket ?: return null
        s.awaitReady()
        return s.call("keys.list").obj?.arrAt("slots")?.mapNotNull { e ->
            val o = e.obj ?: return@mapNotNull null
            KeySlot(
                id = o.str("id") ?: return@mapNotNull null,
                name = o.str("display_name", "name") ?: "Key",
                owner = o.str("owner"),
                status = o.str("status") ?: "unknown",
                source = o.str("source"),
                last4 = o.str("last4"),
            )
        }
    }

    companion object {
        /** How often `session.active_list` is read while a screen shows live state. */
        const val LIVE_POLL_MS = 4_000L
        /** How often autopilot cards are read while the app is in front. */
        const val AUTOPILOT_POLL_MS = 15_000L

        /**
         * Extracts hydrated [Session] rows from a `projects.project_sessions` result.
         * Handles the gateway's `project.repos[*].groups[*].sessions` tree (`lanes` on older
         * gateways) as well as direct `project.sessions`, `unassigned_sessions`,
         * `preview_sessions`/`previewSessions`, bare `sessionIds`, and top-level `sessions`
         * arrays, deduped by session ID with the hydrated row preferred.
         */
        internal fun parseProjectSessions(result: kotlinx.serialization.json.JsonObject?): List<Session> {
            if (result == null) return emptyList()
            val project = result["project"].obj ?: result
            val rawObjects = buildList<kotlinx.serialization.json.JsonObject> {
                project.arrAt("repos")?.forEach { repoEl ->
                    val repo = repoEl.obj ?: return@forEach
                    // Older gateways nest chats in `lanes`; current ones call them `groups`.
                    (repo.arrAt("lanes").orEmpty() + repo.arrAt("groups").orEmpty()).forEach { laneEl ->
                        laneEl.obj?.arrAt("sessions")?.mapNotNull { it.obj }?.let(::addAll)
                    }
                    repo.arrAt("sessions")?.mapNotNull { it.obj }?.let(::addAll)
                }
                project.arrAt("sessions")?.mapNotNull { it.obj }?.let(::addAll)
                project.arrAt("unassigned_sessions")?.mapNotNull { it.obj }?.let(::addAll)
                project.arrAt("preview_sessions")?.mapNotNull { it.obj }?.let(::addAll)
                project.arrAt("previewSessions")?.mapNotNull { it.obj }?.let(::addAll)
                // Ids only, when no rows came: stubs that projectSessions() fills in with api.session.
                if (isEmpty()) {
                    project.arrAt("sessionIds")?.mapNotNull { it.asString() }?.take(50)?.forEach { add(buildJsonObject { put("id", it) }) }
                }
                if (project !== result) {
                    result.arrAt("sessions")?.mapNotNull { it.obj }?.let(::addAll)
                }
            }
            val byId = LinkedHashMap<String, Session>()
            for (o in rawObjects) {
                val parsed = Session.parse(o) ?: o.str("session_key")?.let { key ->
                    Session(
                        id = key, title = o.str("title"), model = o.str("model"), source = o.str("source"),
                        messageCount = 0, preview = o.str("preview", "snippet"),
                        startedAt = null, endedAt = null, lastActive = null,
                        pinned = false, archived = false, isActiveFlag = null,
                    )
                } ?: continue
                val existing = byId[parsed.id]
                if (existing == null || (existing.title == null && parsed.title != null) || (existing.sortTime == 0.0 && parsed.sortTime > 0.0)) {
                    byId[parsed.id] = parsed
                }
            }
            return byId.values.toList()
        }
    }

    /** Probes the dashboard's optional route families (GET; 404 means the server has none). */
    private suspend fun probeRestFeatures() {
        val gemini = com.ryderdavid.hermes.core.network.GatewayFeature.Gemini
        try {
            dashboard.request("GET", "gemini/routes")
            featureGate.set(gemini, true)
        } catch (e: com.ryderdavid.hermes.core.network.HttpException) {
            if (e.code == 404) featureGate.set(gemini, false)
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
        }
        devLoop.probe()?.let { featureGate.set(com.ryderdavid.hermes.core.network.GatewayFeature.DevLoop, it) }
    }

    /**
     * Moves chat [sessionId] to folder [cwd]: stock's `session.mutate` operation `workspace`, fenced
     * on the session's revision and generation, which a resume (without the transcript) reads first.
     */
    suspend fun moveSessionToFolder(sessionId: String, cwd: String) {
        val s = socket ?: error("Projects need the desktop gateway")
        s.awaitReady()
        val snapshot = s.call("session.resume", buildJsonObject { put("session_id", sessionId); put("omit_messages", true) }).obj
        val fences = com.ryderdavid.hermes.data.chat.SessionFences().also { f -> snapshot?.let(f::adoptSnapshot) }
        val target = snapshot?.str("session_id") ?: sessionId
        suspend fun attempt() = s.call(
            "session.mutate",
            buildJsonObject {
                put("session_id", target); put("request_id", UUID.randomUUID().toString())
                put("expected_revision", fences.revision ?: 0L); put("expected_generation", fences.generation ?: 0L)
                put("operation", "workspace"); put("payload", buildJsonObject { put("cwd", cwd) })
            },
        )
        try {
            attempt()
        } catch (e: RpcException) {
            if (e.reason !in com.ryderdavid.hermes.data.chat.SessionFences.FENCE_REASONS) throw e
            fences.adoptRefusal(e.data)
            attempt()
        }
    }

    suspend fun testKey(id: String) {
        socket?.call("keys.test", buildJsonObject { put("id", id) }, timeoutMs = 60_000)
    }

    /** Agent threads of the open chats; empty without the desktop gateway socket. */
    val threads = com.ryderdavid.hermes.data.threads.WorkspaceThreads(socket, scope)

    fun close() {
        threads.close()
        chats.values.forEach { it.close() }
        chats.clear()
        socket?.close()
        scope.cancel()
    }
}
