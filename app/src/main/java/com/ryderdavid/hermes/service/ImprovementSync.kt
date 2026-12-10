package com.ryderdavid.hermes.service

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.ryderdavid.hermes.HermesApplication
import com.ryderdavid.hermes.core.network.DashboardApi
import com.ryderdavid.hermes.data.prefs.ClientPreferences
import com.ryderdavid.hermes.data.prefs.NotificationKind
import com.ryderdavid.hermes.data.selfbuild.Run
import com.ryderdavid.hermes.data.selfbuild.SelfBuildNotice
import com.ryderdavid.hermes.data.selfbuild.SelfBuildNotices
import com.ryderdavid.hermes.data.selfbuild.SelfBuildRepository
import com.ryderdavid.hermes.data.selfbuild.SelfBuildStores
import com.ryderdavid.hermes.data.selfbuild.SelfBuildWire
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit

/**
 * The background poll for improvements, for when no process holds the socket: every 15 minutes,
 * on a network, it reads `GET /api/selfbuild/runs` for the last-used server and posts what was
 * not told yet. Scheduled only while that gateway knows self-build and the notification kind is on.
 */
object ImprovementSync {
    private const val WORK = "improvement-sync"

    fun schedule(context: Context, enabled: Boolean) {
        val work = runCatching { WorkManager.getInstance(context) }.getOrNull() ?: return
        if (!enabled) {
            work.cancelUniqueWork(WORK)
            return
        }
        val request = PeriodicWorkRequestBuilder<ImprovementSyncWorker>(15, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        work.enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    /**
     * One check now, for [connectionIds]: what a push message asks for (docs/push-protocol.md §4).
     * Several messages in a row share one run. Expedited where Android lets a worker be
     * expedited without a notification (12 and later).
     */
    fun syncNow(context: Context, connectionIds: Collection<String>) {
        if (connectionIds.isEmpty()) return
        val work = runCatching { WorkManager.getInstance(context) }.getOrNull() ?: return
        val request = androidx.work.OneTimeWorkRequestBuilder<ImprovementSyncWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setInputData(androidx.work.workDataOf(KEY_CONNECTIONS to connectionIds.distinct().toTypedArray()))
            .apply {
                if (android.os.Build.VERSION.SDK_INT >= 31) setExpedited(androidx.work.OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            }
            .build()
        work.enqueueUniqueWork(WORK_NOW, androidx.work.ExistingWorkPolicy.REPLACE, request)
    }

    const val KEY_CONNECTIONS = "connections"
    private const val WORK_NOW = "improvement-sync-now"

    /** What one poll decides: the notices to post and the seen set to store. Null [seen] is a first sync. */
    data class Outcome(val notices: List<SelfBuildNotice>, val seen: Set<String>)

    fun decide(runs: List<Run>, seen: Set<String>?): Outcome =
        if (seen == null) Outcome(SelfBuildNotices.first(runs), SelfBuildNotices.keys(runs))
        else Outcome(SelfBuildNotices.diff(runs, seen), SelfBuildNotices.nextSeen(runs, seen))
}

class ImprovementSyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val container = (applicationContext as? HermesApplication)?.container ?: return Result.success()
        val prefs = ClientPreferences(applicationContext).current().notifications
        if (!prefs.kindEnabled(NotificationKind.Improvement)) return Result.success()
        // A push message names the servers to check; the periodic check takes the last-used one.
        val asked = inputData.getStringArray(ImprovementSync.KEY_CONNECTIONS)?.toList()
        val ids = asked ?: listOfNotNull(container.workspace.value?.connection?.id ?: container.connections.lastConnectionId.first())
        ids.distinct().forEach { check(container, it, prefs) }
        return Result.success()
    }

    private suspend fun check(container: com.ryderdavid.hermes.AppContainer, connectionId: String, prefs: com.ryderdavid.hermes.data.prefs.NotificationPrefs) {
        // A live workspace hears the socket, or lists again itself; its notices post as usual.
        container.workspace.value?.takeIf { it.connection.id == connectionId }?.let { ws ->
            runCatching { ws.selfBuild.refresh() }
            return
        }
        val store = SelfBuildStores.installed
        if (!store.supported(connectionId)) return
        val resolved = container.connections.resolve(connectionId) ?: return
        val listed = try {
            SelfBuildWire.list(DashboardApi(resolved).request("GET", "selfbuild/runs", mapOf("limit" to SelfBuildRepository.LIMIT), scoped = false))
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            // Unreachable now (asleep, off the network): the next period tries again.
            return
        }
        val outcome = ImprovementSync.decide(listed.runs, store.seen(connectionId))
        outcome.notices.forEach { container.improvementNotifier.post(it, prefs.hideContent) }
        store.setSeen(connectionId, outcome.seen)
    }
}
