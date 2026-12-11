package com.ryderdavid.hermes.service

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build as OsBuild
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import com.ryderdavid.hermes.AppContainer
import com.ryderdavid.hermes.MainActivity
import com.ryderdavid.hermes.R
import com.ryderdavid.hermes.data.prefs.ClientPreferences
import com.ryderdavid.hermes.data.prefs.NotificationKind
import com.ryderdavid.hermes.data.selfbuild.Build
import com.ryderdavid.hermes.data.selfbuild.NoticeKind
import com.ryderdavid.hermes.data.selfbuild.Run
import com.ryderdavid.hermes.data.selfbuild.RunAction
import com.ryderdavid.hermes.data.selfbuild.SelfBuildNotice
import com.ryderdavid.hermes.data.selfbuild.SelfBuildStores
import com.ryderdavid.hermes.data.update.ApkInstaller
import com.ryderdavid.hermes.data.update.InstallState
import com.ryderdavid.hermes.data.workspace.Workspace
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** What a notification says and offers for one run state; plain data, so it can be tested. */
data class ImprovementNotification(
    val title: String,
    val text: String,
    val bigText: String,
    val actions: List<Action>,
    /** Questions and failures want the person now; a ready build can wait. */
    val urgent: Boolean,
) {
    data class Action(val label: String, val op: String, val optionId: String? = null, val opensApp: Boolean = false)
}

object ImprovementNotifications {
    const val OP_INSTALL = "install"
    const val OP_REVIEW = "review"
    const val OP_RETRY = "retry"
    const val OP_ANSWER = "answer"
    const val OP_ROLLBACK_MAIN = "rollback_main"

    /**
     * The notification for [notice]. [silentInstall] is whether Install can run without a
     * screen; [mainBehind] is whether the main app on this phone is older than the promoted
     * build. With [hideContent] the words that came from the run are left out.
     */
    fun describe(notice: SelfBuildNotice, silentInstall: Boolean, mainBehind: Boolean, hideContent: Boolean): ImprovementNotification {
        val run = notice.run
        val title = run.displayTitle
        val from = run.beadId?.let { "From $it" }
        fun body(shown: String) = if (hideContent) "Open Hermes to see it." else shown
        return when (notice.kind) {
            NoticeKind.Ready -> {
                val notes = run.build?.notes?.trim().orEmpty()
                ImprovementNotification(
                    title = "Update ready on dev",
                    text = body(title),
                    bigText = body(listOfNotNull(title, notes.takeIf { it.isNotEmpty() }, from).joinToString("\n\n")),
                    actions = listOfNotNull(
                        if (run.build?.installable == true) ImprovementNotification.Action("Install", OP_INSTALL, opensApp = !silentInstall) else null,
                        ImprovementNotification.Action("Review", OP_REVIEW, opensApp = true),
                    ),
                    urgent = false,
                )
            }
            NoticeKind.Failed -> {
                val summary = run.error?.summary?.takeIf { it.isNotBlank() } ?: "The attempt did not finish. Nothing was published."
                ImprovementNotification(
                    title = (if (run.promoteFailed) "Promotion failed" else if (run.interrupted) "Interrupted by a restart" else "Improvement failed") +
                        if (hideContent) "" else " · $title",
                    text = body(summary),
                    bigText = body(listOfNotNull(summary, from).joinToString("\n\n")),
                    actions = listOfNotNull(
                        // A failed promote is tried again in the app, where promoting asks first.
                        if (run.can(RunAction.RETRY) && !run.promoteFailed) ImprovementNotification.Action("Retry", OP_RETRY) else null,
                        ImprovementNotification.Action("Details", OP_REVIEW, opensApp = true),
                    ),
                    urgent = true,
                )
            }
            NoticeKind.NeedsInput -> {
                val question = run.question?.text?.takeIf { it.isNotBlank() } ?: "Hermes needs an answer to go on."
                val options = run.question?.options.orEmpty().filter { it.id.isNotBlank() && it.label.isNotBlank() }
                ImprovementNotification(
                    title = "Hermes has a question",
                    text = body(question),
                    bigText = body(listOfNotNull(question, "About: $title", from).joinToString("\n\n")),
                    // Android shows three buttons at most; more options than that are answered in the app.
                    // With content hidden nobody should answer a question they cannot read.
                    actions = if (hideContent || options.isEmpty() || options.size > 3 || !run.can(RunAction.ANSWER)) {
                        listOf(ImprovementNotification.Action("Answer", OP_REVIEW, opensApp = true))
                    } else options.map { ImprovementNotification.Action(it.label, OP_ANSWER, optionId = it.id) },
                    urgent = true,
                )
            }
            NoticeKind.Promoted -> {
                val version = run.build?.version?.takeIf { it.isNotBlank() }?.let { "Version $it" }
                ImprovementNotification(
                    title = if (hideContent) "An improvement is now on main" else "Now on main: $title",
                    text = body(version ?: "It is on the main channel."),
                    bigText = body(listOfNotNull(version, run.build?.notes?.trim()?.takeIf { it.isNotEmpty() }, from).joinToString("\n\n").ifEmpty { "It is on the main channel." }),
                    actions = listOfNotNull(
                        if (mainBehind && run.build?.installable == true) ImprovementNotification.Action("Install", OP_INSTALL, opensApp = !silentInstall) else null,
                        // Rolling main back is disruptive: it is confirmed in the app, never from the shade.
                        if (run.can(RunAction.ROLLBACK)) ImprovementNotification.Action("Roll back", OP_ROLLBACK_MAIN, opensApp = true) else null,
                    ),
                    urgent = false,
                )
            }
        }
    }

    /** One notification per run, updated in place as the run moves on. */
    fun idFor(runId: String): Int = ("selfbuild:" + runId).hashCode()
}

/**
 * Notifications for Hermes improving itself: a dev build is ready, an attempt failed, Hermes
 * has a question, a build reached main. Unlike turn notifications they post while the app is
 * open too, unless the Improvements page or the run's own chat is on screen; then the page
 * updates and [cues] carries a snackbar-sized mention instead.
 */
class ImprovementNotifier(private val context: Context, private val container: AppContainer) {
    private val manager = NotificationManagerCompat.from(context)
    private val clientPrefs = ClientPreferences(context)
    private var jobs: List<Job> = emptyList()

    private val _cues = MutableSharedFlow<SelfBuildNotice>(extraBufferCapacity = 8)
    /** Notices that were not posted because their run is on screen. */
    val cues: SharedFlow<SelfBuildNotice> = _cues

    /** Set by the Improvements page while it is in front. */
    @Volatile var improvementsVisible: Boolean = false
    private val visibleSessions = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    init {
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL_UPDATES, "Improvements", NotificationManager.IMPORTANCE_DEFAULT)
                .apply { description = "Builds Hermes made of itself: ready to try, failed, or waiting on you" },
        )
        // A progress notification from before this process started has nothing updating it.
        manager.cancel(INSTALL_PROGRESS_ID)
    }

    private val inFront: Boolean
        get() = ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)

    /** A chat screen tells which session it shows, so its own run's news stays in the chat. */
    fun chatVisible(sessionId: String, visible: Boolean) {
        if (visible) visibleSessions += sessionId else visibleSessions -= sessionId
    }

    fun attach(workspace: Workspace) {
        jobs.forEach { it.cancel() }
        val scope = workspace.scope
        val repo = workspace.selfBuild
        jobs = listOf(
            scope.launch {
                repo.notices.collect { notice ->
                    val prefs = clientPrefs.current().notifications
                    if (!prefs.kindEnabled(NotificationKind.Improvement)) return@collect
                    val onScreen = inFront && (improvementsVisible || notice.run.origin?.sessionId?.let { it in visibleSessions } == true)
                    if (onScreen) _cues.tryEmit(notice) else post(notice, prefs.hideContent)
                }
            },
            // The background poll runs only where it can find something: a gateway that knows
            // self-build, with this kind of notification switched on.
            scope.launch {
                combine(repo.supported, clientPrefs.settings.map { it.notifications.kindEnabled(NotificationKind.Improvement) }) { _, enabled ->
                    enabled && SelfBuildStores.installed.supported(workspace.connection.id)
                }.distinctUntilChanged().collect { ImprovementSync.schedule(context, it) }
            },
            // A run that moved on (answered, retried, installed) takes its notification with it.
            scope.launch {
                repo.runs.collect { runs ->
                    runs.forEach { run ->
                        if (com.ryderdavid.hermes.data.selfbuild.SelfBuildNotices.kindOf(run) == null) manager.cancel(ImprovementNotifications.idFor(run.id))
                    }
                }
            },
        )
        container.installer.onNeedsConfirmation = { build -> postFinishInstall(build) }
    }

    fun cancel(runId: String) = manager.cancel(ImprovementNotifications.idFor(runId))

    /** Posts only with the notification permission; a refusal is never an error to the person. */
    @android.annotation.SuppressLint("MissingPermission") // mayPost() checks POST_NOTIFICATIONS
    private fun show(id: Int, notification: android.app.Notification) {
        if (!mayPost()) return
        runCatching { manager.notify(id, notification) }
    }

    private fun mayPost(): Boolean =
        (OsBuild.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) &&
            manager.areNotificationsEnabled()

    fun post(notice: SelfBuildNotice, hideContent: Boolean) {
        if (!mayPost()) return
        val run = notice.run
        val build = run.build
        val installer = container.installer
        val mainBehind = build?.apk?.packageName?.let { pkg -> installer.installedVersion(pkg).let { it != null && it != build.version } } == true
        val n = ImprovementNotifications.describe(notice, build?.let(installer::silentPossible) == true, mainBehind, hideContent)
        val id = ImprovementNotifications.idFor(run.id)
        val builder = NotificationCompat.Builder(context, CHANNEL_UPDATES)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(n.title)
            .setContentText(n.text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(n.bigText))
            .setContentIntent(openIntent(id, 0, run.id, null))
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setPriority(if (n.urgent) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(if (n.urgent) NotificationCompat.CATEGORY_REMINDER else NotificationCompat.CATEGORY_STATUS)
        n.actions.forEachIndexed { i, a ->
            val intent = if (a.opensApp) {
                openIntent(id, i + 1, run.id, a.op.takeIf { it != ImprovementNotifications.OP_REVIEW })
            } else {
                PendingIntent.getBroadcast(
                    context, id * 10 + i + 1,
                    Intent(context, NotificationActionReceiver::class.java).apply {
                        action = NotificationActionReceiver.ACTION_IMPROVEMENT
                        putExtra(EXTRA_RUN_ID, run.id)
                        putExtra(EXTRA_OP, a.op)
                        putExtra(NotificationActionReceiver.EXTRA_CHOICE, a.optionId)
                        putExtra(NotificationActionReceiver.EXTRA_NOTIFICATION_ID, id)
                    },
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
            }
            builder.addAction(0, a.label, intent)
        }
        show(id, builder.build())
    }

    private fun openIntent(id: Int, slot: Int, runId: String?, op: String?): PendingIntent = PendingIntent.getActivity(
        context, id * 10 + slot,
        Intent(context, MainActivity::class.java).apply {
            action = ACTION_OPEN_IMPROVEMENT
            // Distinct data keeps Android from folding two runs' intents into one.
            data = android.net.Uri.parse("hermes://improvement/${runId.orEmpty()}?op=${op.orEmpty()}")
            putExtra(EXTRA_RUN_ID, runId)
            putExtra(EXTRA_OP, op)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        },
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    /** The one line that follows an install started from the shade: progress, then how it ended. */
    fun showInstallProgress(run: Run, state: InstallState) {
        if (!mayPost()) return
        val id = ImprovementNotifications.idFor(run.id)
        val title = run.displayTitle
        val builder = NotificationCompat.Builder(context, CHANNEL_UPDATES)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentIntent(openIntent(id, 0, run.id, null))
            .setOnlyAlertOnce(true)
        when (state) {
            is InstallState.Downloading -> builder.setContentTitle("Downloading the build").setContentText(title)
                .setOngoing(true).setProgress(100, ((state.fraction ?: 0f) * 100).toInt(), state.fraction == null)
            InstallState.Verifying -> builder.setContentTitle("Checking the build").setContentText(title).setOngoing(true).setProgress(0, 0, true)
            InstallState.AwaitingConfirmation -> builder.setContentTitle("Installing").setContentText(title).setOngoing(true).setProgress(0, 0, true)
            InstallState.Installed -> builder.setContentTitle("Installed").setContentText(title).setAutoCancel(true)
            InstallState.NeedsPermission -> builder.setContentTitle("Allow Hermes to install updates")
                .setContentText("Open Hermes to allow it, then the install goes on.").setAutoCancel(true)
                .setContentIntent(openIntent(id, 9, run.id, ImprovementNotifications.OP_INSTALL))
            is InstallState.Failed -> builder.setContentTitle("Could not install the build").setContentText(state.reason)
                .setStyle(NotificationCompat.BigTextStyle().bigText(state.reason)).setAutoCancel(true)
                .setContentIntent(openIntent(id, 9, run.id, ImprovementNotifications.OP_INSTALL))
            InstallState.Idle -> return
        }
        show(id, builder.build())
    }

    /** A plain result line for an action taken from the shade that did not work. */
    fun showActionFailed(runId: String, title: String, reason: String) {
        if (!mayPost()) return
        val id = ImprovementNotifications.idFor(runId)
        val builder = NotificationCompat.Builder(context, CHANNEL_UPDATES)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(title).setContentText(reason)
            .setStyle(NotificationCompat.BigTextStyle().bigText(reason))
            .setContentIntent(openIntent(id, 0, runId, null))
            .setAutoCancel(true)
        show(id, builder.build())
    }

    /** Android wants a confirmation the app cannot show from the background. */
    private fun postFinishInstall(build: Build) {
        if (!mayPost()) return
        val run = container.workspace.value?.selfBuild?.runs?.value?.firstOrNull { it.build?.id == build.id }
        val id = run?.let { ImprovementNotifications.idFor(it.id) } ?: INSTALL_PROGRESS_ID
        val builder = NotificationCompat.Builder(context, CHANNEL_UPDATES)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle("Tap to finish installing")
            .setContentText("Android asks you to confirm ${ApkInstaller.appName(build.apk?.packageName)} ${build.version}.")
            .setContentIntent(openIntent(id, 9, run?.id, ImprovementNotifications.OP_INSTALL))
            .setAutoCancel(true)
        show(id, builder.build())
    }

    /** After this app replaced itself with a build it installed: say so, since the app had to close. */
    fun postSelfUpdated(versionName: String) {
        manager.cancel(INSTALL_PROGRESS_ID)
        if (!mayPost()) return
        val builder = NotificationCompat.Builder(context, CHANNEL_UPDATES)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle("${context.applicationInfo.loadLabel(context.packageManager)} is updated")
            .setContentText("Now on $versionName. Tap to open.")
            .setContentIntent(openIntent(INSTALL_PROGRESS_ID, 0, null, null))
            .setAutoCancel(true)
        show(INSTALL_PROGRESS_ID, builder.build())
    }

    /** What the gateway says about the server itself (docs/push-protocol.md §4.2), in its own words. */
    fun postServerNotice(notice: com.ryderdavid.hermes.data.push.ServerNotice) {
        if (!mayPost()) return
        val id = ("server:" + notice.key).hashCode()
        val builder = NotificationCompat.Builder(context, CHANNEL_UPDATES)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(notice.title)
            .setContentText(notice.body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(notice.body))
            .setContentIntent(openIntent(id, 0, null, null))
            .setAutoCancel(true)
        show(id, builder.build())
    }

    companion object {
        const val CHANNEL_UPDATES = "hermes_updates"
        const val ACTION_OPEN_IMPROVEMENT = "com.ryderdavid.hermes.OPEN_IMPROVEMENT"
        const val EXTRA_RUN_ID = "run_id"
        const val EXTRA_OP = "improvement_op"
        const val INSTALL_PROGRESS_ID = 0x5B01
    }
}
