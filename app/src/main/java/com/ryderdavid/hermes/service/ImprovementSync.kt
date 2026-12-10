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
        // A live workspace hears the socket, or lists again itself; its notices post as usual.
        container.workspace.value?.let { ws ->
            runCatching { ws.selfBuild.refresh() }
            return Result.success()
        }
        val connectionId = container.connections.lastConnectionId.first() ?: return Result.success()
        val store = SelfBuildStores.installed
        if (!store.supported(connectionId)) return Result.success()
        val resolved = container.connections.resolve(connectionId) ?: return Result.success()
        val listed = try {
            SelfBuildWire.list(DashboardApi(resolved).request("GET", "selfbuild/runs", mapOf("limit" to SelfBuildRepository.LIMIT), scoped = false))
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            // Unreachable now (asleep, off the network): the next period tries again.
            return Result.success()
        }
        val outcome = ImprovementSync.decide(listed.runs, store.seen(connectionId))
        outcome.notices.forEach { container.improvementNotifier.post(it, prefs.hideContent) }
        store.setSeen(connectionId, outcome.seen)
        return Result.success()
    }
}
