package com.ryderdavid.hermes

import android.content.Context
import com.ryderdavid.hermes.data.connections.ConnectionRepository
import com.ryderdavid.hermes.data.prefs.AppPreferences
import com.ryderdavid.hermes.data.workspace.Workspace
import com.ryderdavid.hermes.service.TurnNotifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.withLock

/** Manual dependency container: one instance per process, owned by [HermesApplication]. */
class AppContainer(val context: Context) {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val preferences = AppPreferences(context)
    val connections = ConnectionRepository(context)
    val notifier = TurnNotifier(context, this)
    /** Notices about the server itself, from push (docs/push-protocol.md §4.2). */
    val serverNotices = com.ryderdavid.hermes.service.ServerNoticeNotifier(context)
    init { com.ryderdavid.hermes.data.chat.TurnJournals.installed = com.ryderdavid.hermes.data.chat.DataStoreTurnJournal(context) }
    init { com.ryderdavid.hermes.data.chat.Drafts.installed = com.ryderdavid.hermes.data.chat.SharedPrefsDraftStore(context) }
    init { com.ryderdavid.hermes.data.autopilot.AutopilotLinks.installed = com.ryderdavid.hermes.data.autopilot.SharedPrefsAutopilotLinkStore(context) }
    init { com.ryderdavid.hermes.data.models.ModelPins.installed = com.ryderdavid.hermes.data.models.SharedPrefsModelPinStore(context) }
    init { com.ryderdavid.hermes.data.projects.ProjectFavorites.installed = com.ryderdavid.hermes.data.projects.SharedPrefsProjectFavoriteStore(context) }
    init { com.ryderdavid.hermes.data.chat.BeadChatLinks.installed = com.ryderdavid.hermes.data.chat.SharedPrefsBeadChatLinkStore(context) }
    init {
        com.ryderdavid.hermes.data.devloop.PendingBuildMemories.installed = com.ryderdavid.hermes.data.devloop.SharedPrefsPendingBuildMemory(context)
        com.ryderdavid.hermes.data.devloop.InstalledVersions.installed = com.ryderdavid.hermes.data.devloop.AndroidOfferDevice(context)::installedVersionCode
    }
    /** Chats branched on this phone: which chat each came from. */
    val branchLinks = com.ryderdavid.hermes.data.chat.BranchLinks(context)
    /** Packs of starters, reply actions and link rules, and which of them are on. */
    val extensions = com.ryderdavid.hermes.data.extensions.ExtensionStore(context, appScope)
    /** This phone's assist choices; the latest value is what a send reads. */
    val assistPrefs = com.ryderdavid.hermes.data.assist.AssistPrefs(context)
    val assistChoices: StateFlow<com.ryderdavid.hermes.data.assist.AssistChoices> =
        assistPrefs.choices.stateIn(appScope, kotlinx.coroutines.flow.SharingStarted.Eagerly, com.ryderdavid.hermes.data.assist.AssistChoices())
    val surfaceSettings = com.ryderdavid.hermes.data.surfaces.SurfaceSettings(context).install()
    /** "Deliver updates": the keep-alive service and the optional push extension. */
    val push by lazy { com.ryderdavid.hermes.data.push.PushController(context, this) }
    private val _workspace = MutableStateFlow<Workspace?>(null)
    /** The server the app is bound to, or null before one is chosen. */
    val workspace: StateFlow<Workspace?> = _workspace.asStateFlow()
    private val switchLock = Mutex()

    private val mindMapRpc: com.ryderdavid.hermes.data.mindmap.MindMapRpc = { method, params, timeoutMs ->
        _workspace.value?.assist?.call(method, params, timeoutMs)
    }
    private val wikiKeepsMaps = { _workspace.value?.assist?.let { it.available.value == true && it.settings.value.mindmapAvailable } == true }
    /** Where mind maps are kept: the wiki when the gateway keeps them there, this phone otherwise. */
    val mindMaps: com.ryderdavid.hermes.data.mindmap.MindMapStore = com.ryderdavid.hermes.data.mindmap.RoutedMindMapStore(
        com.ryderdavid.hermes.data.mindmap.LocalMindMapStore(java.io.File(context.filesDir, "mindmaps")),
        com.ryderdavid.hermes.data.mindmap.GatewayMindMapStore(mindMapRpc), wikiKeepsMaps,
    )
    /** The assistant's part in mind maps; the screens hide their AI controls while the gateway has none. */
    val mindMapAssist: com.ryderdavid.hermes.data.mindmap.MindMapAssist =
        com.ryderdavid.hermes.data.mindmap.GatewayMindMapAssist(mindMapRpc) { _workspace.value?.assist?.available?.value == true }

    /** Foreground and network-change hooks that reconnect the current socket at once. */
    val reconnectTriggers = ReconnectTriggers(context) { _workspace.value }

    suspend fun open(connectionId: String): Workspace? = switchLock.withLock {
        _workspace.value?.let { if (it.connection.id == connectionId) return it }
        val resolved = connections.resolve(connectionId) ?: return null
        _workspace.value?.close()
        val ws = Workspace(resolved) { assistChoices.value }
        // Attach before publishing: publishing recomposes the UI, which can
        // cancel the caller's coroutine before anything after it runs.
        notifier.attach(ws)
        // A pending build that ends off screen: the updates channel that once carried self-build news.
        ws.scope.launch {
            ws.devLoop.buildNotices.collect { n ->
                serverNotices.post(com.ryderdavid.hermes.data.push.ServerNotice("dev-loop:pending-build", n.title, n.body))
            }
        }
        _workspace.value = ws
        withContext(NonCancellable) { connections.setLast(connectionId) }
        ws
    }

    /** Re-opens the current server after its settings changed. */
    suspend fun reopen(connectionId: String) {
        switchLock.withLock {
            if (_workspace.value?.connection?.id == connectionId) {
                _workspace.value?.close()
                _workspace.value = null
            }
        }
        open(connectionId)
    }

    suspend fun closeWorkspace() = switchLock.withLock {
        _workspace.value?.close()
        _workspace.value = null
    }
}
