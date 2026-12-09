package com.ryderdavid.hermes.data.threads

import com.ryderdavid.hermes.core.network.GatewaySocket
import com.ryderdavid.hermes.data.chat.ChatController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * The threads controllers of one workspace, one per open chat. A controller
 * lives as long as its chat does (in the workspace scope, not a screen), so a
 * chat's threads keep updating while the person is elsewhere. Threads exist
 * only on the desktop gateway's socket: without one, [forChat] is null.
 */
class WorkspaceThreads(private val socket: GatewaySocket?, private val scope: CoroutineScope) {
    private class Entry(val controller: AgentThreadsController, val jobs: List<Job>)

    private val entries = LinkedHashMap<String, Entry>()

    /** The threads controller of [chat], created on first use. */
    fun forChat(chat: ChatController): AgentThreadsController? {
        val socket = socket ?: return null
        entries[chat.key]?.let { return it.controller }
        val gateway = SocketThreadsGateway(socket) { chat.gatewayBinding.value?.sessionId }
        val controller = AgentThreadsController(gateway, scope)
        val jobs = listOf(
            // Every bind (open, and each resume after a reconnect) seeds the roster.
            scope.launch { chat.gatewayBinding.filterNotNull().collect { controller.onSessionBound(it.info) } },
            scope.launch { chat.threadSignals.collect { controller.applyEvent(it.type, it.payload) } },
            // A finished turn may have launched a Kanban card: read the cards again.
            scope.launch {
                chat.state.map { it.running }.distinctUntilChanged().drop(1).filter { !it }.collect { controller.refreshKanban() }
            },
        )
        entries[chat.key] = Entry(controller, jobs)
        return controller
    }

    /** The controller of the chat keyed [chatKey], if one was made. */
    fun byChatKey(chatKey: String): AgentThreadsController? = entries[chatKey]?.controller

    /** Drops the controller of a chat the workspace closed. */
    fun release(chatKey: String) {
        entries.remove(chatKey)?.let { e ->
            e.jobs.forEach { it.cancel() }
            e.controller.close()
        }
    }

    fun close() {
        entries.keys.toList().forEach(::release)
    }
}
