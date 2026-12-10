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
    init { com.ryderdavid.hermes.data.chat.TurnJournals.installed = com.ryderdavid.hermes.data.chat.DataStoreTurnJournal(context) }
    /** Chats branched on this phone: which chat each came from. */
    val branchLinks = com.ryderdavid.hermes.data.chat.BranchLinks(context)
    /** Packs of starters, reply actions and link rules, and which of them are on. */
    val extensions = com.ryderdavid.hermes.data.extensions.ExtensionStore(context, appScope)
    /** This phone's assist choices; the latest value is what a send reads. */
    val assistPrefs = com.ryderdavid.hermes.data.assist.AssistPrefs(context)
    val assistChoices: StateFlow<com.ryderdavid.hermes.data.assist.AssistChoices> =
        assistPrefs.choices.stateIn(appScope, kotlinx.coroutines.flow.SharingStarted.Eagerly, com.ryderdavid.hermes.data.assist.AssistChoices())
    val surfaceSettings = com.ryderdavid.hermes.data.surfaces.SurfaceSettings(context).install()
    /** Where mind maps are kept. On this phone for now; a gateway store can take its place. */
    var mindMaps: com.ryderdavid.hermes.data.mindmap.MindMapStore = com.ryderdavid.hermes.data.mindmap.LocalMindMapStore(java.io.File(context.filesDir, "mindmaps"))
    /** The assistant's part in mind maps. None until one is wired in; the screens hide their AI controls meanwhile. */
    var mindMapAssist: com.ryderdavid.hermes.data.mindmap.MindMapAssist = com.ryderdavid.hermes.data.mindmap.NoMindMapAssist

    private val _workspace = MutableStateFlow<Workspace?>(null)
    /** The server the app is bound to, or null before one is chosen. */
    val workspace: StateFlow<Workspace?> = _workspace.asStateFlow()
    private val switchLock = Mutex()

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
