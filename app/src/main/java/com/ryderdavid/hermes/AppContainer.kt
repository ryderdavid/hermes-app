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
    /** Downloads, checks and installs the builds the gateway publishes (self-build). */
    val installer = com.ryderdavid.hermes.data.update.ApkInstaller(context, appScope)
    init {
        com.ryderdavid.hermes.data.selfbuild.SelfBuildStores.installed =
            com.ryderdavid.hermes.data.selfbuild.DataStoreSelfBuildStore(com.ryderdavid.hermes.data.prefs.ClientPreferences(context))
    }
    val improvementNotifier = com.ryderdavid.hermes.service.ImprovementNotifier(context, this)
    init { com.ryderdavid.hermes.data.chat.TurnJournals.installed = com.ryderdavid.hermes.data.chat.DataStoreTurnJournal(context) }
    /** Chats branched on this phone: which chat each came from. */
    val branchLinks = com.ryderdavid.hermes.data.chat.BranchLinks(context)
    /** Packs of starters, reply actions and link rules, and which of them are on. */
    val extensions = com.ryderdavid.hermes.data.extensions.ExtensionStore(context, appScope)
    val surfaceSettings = com.ryderdavid.hermes.data.surfaces.SurfaceSettings(context).install()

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
        val ws = Workspace(resolved)
        // Attach before publishing: publishing recomposes the UI, which can
        // cancel the caller's coroutine before anything after it runs.
        notifier.attach(ws)
        improvementNotifier.attach(ws)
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
