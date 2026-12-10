package com.ryderdavid.hermes.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationManagerCompat
import com.ryderdavid.hermes.AppContainer
import com.ryderdavid.hermes.HermesApplication
import com.ryderdavid.hermes.core.model.TranscriptItem
import com.ryderdavid.hermes.core.network.friendlyMessage
import com.ryderdavid.hermes.data.chat.RequestAnswer
import com.ryderdavid.hermes.data.update.InstallState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Answers an approval, or acts on an improvement, straight from its notification. */
class NotificationActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val container = (context.applicationContext as HermesApplication).container
        when (intent.action) {
            ACTION_APPROVAL -> approval(context, container, intent)
            ACTION_IMPROVEMENT -> improvement(container, intent)
        }
    }

    private fun approval(context: Context, container: AppContainer, intent: Intent) {
        val chatKey = intent.getStringExtra(TurnNotifier.EXTRA_CHAT_KEY) ?: return
        val requestId = intent.getStringExtra(EXTRA_REQUEST_ID) ?: return
        val choice = intent.getStringExtra(EXTRA_CHOICE) ?: return
        val chat = container.workspace.value?.chatByKey(chatKey) ?: return
        val item = chat.state.value.items.filterIsInstance<TranscriptItem.Request>()
            .firstOrNull { it.request.requestId == requestId && it.answered == null } ?: return
        chat.answer(item, RequestAnswer.Approval(choice), if (choice == "deny") "Denied" else "Approved once")
        NotificationManagerCompat.from(context).cancel(intent.getIntExtra(EXTRA_NOTIFICATION_ID, 0))
    }

    /**
     * Install, Retry, or an answer to a question. The process may have been started just for
     * this, so the last-used server is opened first and the run is read fresh.
     */
    private fun improvement(container: AppContainer, intent: Intent) {
        val runId = intent.getStringExtra(ImprovementNotifier.EXTRA_RUN_ID) ?: return
        val op = intent.getStringExtra(ImprovementNotifier.EXTRA_OP) ?: return
        val optionId = intent.getStringExtra(EXTRA_CHOICE)
        val notifier = container.improvementNotifier
        val pending = goAsync()
        // Exactly once: a second finish() throws later, on Android's own thread, and takes the app down.
        val finished = java.util.concurrent.atomic.AtomicBoolean(false)
        val finish = { if (finished.compareAndSet(false, true)) pending.finish() }
        container.appScope.launch {
            try {
                val ws = container.workspace.value
                    ?: container.connections.lastConnectionId.first()?.let { container.open(it) }
                if (ws == null) {
                    notifier.showActionFailed(runId, "Could not reach Hermes", "Open the app and try again.")
                    return@launch
                }
                val repo = ws.selfBuild
                if (repo.run(runId) == null) repo.refresh()
                val run = repo.run(runId)
                if (run == null) {
                    notifier.showActionFailed(runId, "That improvement is gone", "It is no longer on the gateway.")
                    return@launch
                }
                when (op) {
                    ImprovementNotifications.OP_INSTALL -> {
                        val build = run.build ?: return@launch
                        container.installer.install(build, ws.dashboard)
                        // Follow it in the shade until it ends; an update of this app ends the process first.
                        finish()
                        container.installer.states.map { it[build.id] ?: InstallState.Idle }.takeWhile { state ->
                            notifier.showInstallProgress(run, state)
                            state.busy || state is InstallState.Idle
                        }.collect { }
                        return@launch
                    }
                    ImprovementNotifications.OP_RETRY, ImprovementNotifications.OP_ANSWER -> {
                        // Actions go over the socket; give a cold start a moment to connect.
                        withTimeoutOrNull(20_000) { runCatching { ws.socket?.awaitReady() } }
                        if (op == ImprovementNotifications.OP_RETRY) repo.retry(runId) else repo.answer(runId, optionId = optionId)
                        notifier.cancel(runId)
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                notifier.showActionFailed(runId, "That did not work", e.friendlyMessage())
            } finally {
                finish()
            }
        }
    }

    companion object {
        const val ACTION_APPROVAL = "com.ryderdavid.hermes.APPROVAL"
        const val ACTION_IMPROVEMENT = "com.ryderdavid.hermes.IMPROVEMENT"
        const val EXTRA_REQUEST_ID = "request_id"
        const val EXTRA_CHOICE = "choice"
        const val EXTRA_NOTIFICATION_ID = "notification_id"
    }
}
