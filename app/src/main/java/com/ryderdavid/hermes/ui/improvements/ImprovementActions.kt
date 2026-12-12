package com.ryderdavid.hermes.ui.improvements

import android.content.Context
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.navigation3.runtime.NavKey
import com.ryderdavid.hermes.AppContainer
import com.ryderdavid.hermes.core.network.friendlyMessage
import com.ryderdavid.hermes.data.selfbuild.Build
import com.ryderdavid.hermes.data.selfbuild.BuildTarget
import com.ryderdavid.hermes.data.selfbuild.DevGateway
import com.ryderdavid.hermes.data.selfbuild.DevGatewayServer
import com.ryderdavid.hermes.data.selfbuild.Run
import com.ryderdavid.hermes.data.selfbuild.SelfBuildRefused
import com.ryderdavid.hermes.ui.navigation.ServerEditRoute
import kotlinx.coroutines.flow.first
import com.ryderdavid.hermes.data.selfbuild.SelfBuildWire
import com.ryderdavid.hermes.data.update.ApkInstaller
import com.ryderdavid.hermes.data.update.InstallStatus
import com.ryderdavid.hermes.data.workspace.Workspace
import com.ryderdavid.hermes.ui.util.Haptics
import com.ryderdavid.hermes.ui.util.LocalAppContainer
import com.ryderdavid.hermes.ui.util.LocalHaptics
import com.ryderdavid.hermes.ui.util.LocalWorkspace
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** A disruptive action waiting for its one confirmation. */
sealed interface ImprovementConfirm {
    data class Promote(val run: Run, val untried: Boolean = false) : ImprovementConfirm
    data class RollbackMain(val target: BuildTarget, val from: Build?, val to: Build?) : ImprovementConfirm
    /** "Release together": the ready fixes, oldest first, and the app version a release would carry. */
    data class ReleaseTogether(val ready: List<Run>, val nextApp: String?) : ImprovementConfirm
}

/**
 * Everything a person can do to a run, in one place, so the chip, the page, Home and the sheet
 * all do the same thing with the same words. Failures land in the screen's snackbar.
 */
@Stable
class ImprovementActions(
    private val workspace: Workspace,
    private val container: AppContainer,
    private val scope: CoroutineScope,
    private val snackbar: SnackbarHostState,
    private val haptics: Haptics,
    private val context: Context,
) {
    private val repo get() = workspace.selfBuild
    private val installer get() = container.installer
    /** False when only the REST fallback answers: the page can read, not act. */
    val canAct get() = repo.canAct

    /** The run whose review sheet is open. */
    var sheetRunId by mutableStateOf<String?>(null)
    var confirm by mutableStateOf<ImprovementConfirm?>(null)
    /** Run id (or "rollback:<target>:<channel>") -> the action in flight, to show progress in place. */
    val working = mutableStateMapOf<String, String>()
    /** The runs of the last "Release together" from this screen: the page says what it came to. */
    var releasedTogether by mutableStateOf<List<String>>(emptyList())

    fun review(run: Run) {
        haptics.tick()
        sheetRunId = run.id
    }

    fun perform(run: Run, action: ChipAction) {
        when (action) {
            ChipAction.Install -> run.build?.let(::install)
            ChipAction.Open -> run.build?.apk?.packageName?.let(::open)
            ChipAction.AllowInstalls -> allowInstalls()
            ChipAction.Review, ChipAction.Details -> review(run)
            ChipAction.Retry -> retry(run)
            ChipAction.Promote -> askPromote(run)
            ChipAction.OpenGateway -> openGateway(run)
            ChipAction.StopInstall -> run.build?.let { installer.cancel(it.id) }
        }
    }

    fun install(build: Build) {
        haptics.confirm()
        installer.clear(build.id)
        installer.install(build, workspace.dashboard)
    }

    fun open(packageName: String) {
        // A dev build this app installed opens already connected to the server in use.
        if (com.ryderdavid.hermes.data.selfbuild.DevHandoff.open(context, packageName, workspace.resolved)) return
        if (!installer.open(packageName)) say("${ApkInstaller.appName(packageName)} is not installed on this phone.")
    }

    /** Opens Android's "Install unknown apps" page for this app; the install goes on when the person comes back. */
    fun allowInstalls() {
        runCatching { context.startActivity(installer.permissionIntent()) }
            .onFailure { say("Open Settings, Apps, Special app access, Install unknown apps, and allow Hermes.") }
    }

    /** Set by [ImprovementOverlays]: where "Open dev gateway" sends a new server to be checked. */
    var navigate: (NavKey) -> Unit = {}

    /**
     * Switches to the saved server for a dev gateway build, or saves one made from the server
     * in use and opens it for a look before connecting.
     */
    fun openGateway(run: Run) {
        val info = run.build?.gateway
        scope.launch {
            val saved = container.connections.connections.first()
            when (val server = DevGateway.server(info, workspace.connection, saved, java.util.UUID.randomUUID().toString())) {
                null -> snackbar.showSnackbar("This build did not say where its gateway runs.")
                is DevGatewayServer.Saved ->
                    if (server.connection.id == workspace.connection.id) snackbar.showSnackbar("You are on the dev gateway.")
                    else {
                        sheetRunId = null
                        container.open(server.connection.id)
                    }
                is DevGatewayServer.New -> {
                    container.connections.save(server.connection, container.connections.secrets(workspace.connection.id))
                    sheetRunId = null
                    navigate(ServerEditRoute(server.connection.id))
                    snackbar.showSnackbar("Added ${server.connection.label}. Check it, then connect.")
                }
            }
        }
    }

    fun retry(run: Run) = act(run.id, "retry", "Could not retry.") {
        haptics.confirm()
        repo.retry(run.id)
    }

    fun abandon(run: Run) = act(run.id, "abandon", "Could not stop it.") {
        haptics.reject()
        repo.abandon(run.id)
    }

    fun answer(run: Run, optionId: String?, text: String?) = act(run.id, "answer", "Could not send the answer.") {
        haptics.confirm()
        repo.answer(run.id, optionId, text)
    }

    fun askPromote(run: Run) {
        val build = run.build
        val untried = build != null && build.installable && installer.status(build) != InstallStatus.Installed
        confirm = ImprovementConfirm.Promote(run, untried)
    }

    fun promote(run: Run) = act(run.id, "promote", "Could not promote it.") {
        haptics.confirm()
        repo.promote(run.id)
    }

    fun askReleaseTogether() {
        val ready = readyTogether(repo.runs.value)
        if (ready.size < 2) return
        haptics.tick()
        confirm = ImprovementConfirm.ReleaseTogether(ready, nextAppVersion(repo.channels.value.app.stable.current?.version))
    }

    /** One release of the fixes [ids]: `selfbuild.promote_all` (§4). */
    fun releaseTogether(ids: List<String>) = act(RELEASE_TOGETHER, "promote", "Could not release them.") {
        haptics.confirm()
        releasedTogether = ids
        try {
            repo.promoteAll(ids)
        } catch (e: Exception) {
            if (e !is kotlinx.coroutines.CancellationException) releasedTogether = emptyList()
            throw e
        }
    }

    /** Dev rolls back at once; main asks first, since it changes what everyone runs. */
    fun askRollback(target: BuildTarget, channel: String) {
        val pair = repo.channels.value.of(target)
        if (channel == SelfBuildWire.CHANNEL_STABLE) {
            confirm = ImprovementConfirm.RollbackMain(target, pair.stable.current, pair.stable.previous)
        } else rollback(target, channel)
    }

    fun rollback(target: BuildTarget, channel: String) = act(rollbackKey(target, channel), "rollback", "Could not roll back.") {
        haptics.confirm()
        val channels = repo.rollback(target, channel)
        // A main rollback only starts here (§8): the channel card shows it until the channels change.
        if (repo.pendingRollbacks.value.containsKey(rollbackKey(target, channel).removePrefix("rollback:"))) return@act
        val now = channels.of(target).let { if (channel == SelfBuildWire.CHANNEL_STABLE) it.stable else it.dev }.current
        // A dev app rollback is a plain reinstall: every dev build carries the same versionCode.
        if (target == BuildTarget.App && channel == SelfBuildWire.CHANNEL_DEV && now != null && now.installable &&
            installer.status(now) == InstallStatus.Update
        ) {
            installer.clear(now.id)
            installer.install(now, workspace.dashboard)
        }
        say(if (now != null) "Rolled back to ${now.version}." else "Rolled back.")
    }

    fun start(text: String, target: BuildTarget?, onStarted: (Run) -> Unit) = act("new", "start", "Could not file it.") {
        haptics.confirm()
        onStarted(repo.start(text, target = target))
    }

    suspend fun log(run: Run): String = repo.log(run.id)

    fun say(message: String) {
        scope.launch { snackbar.showSnackbar(message) }
    }

    private fun act(key: String, op: String, failed: String, block: suspend () -> Unit) {
        if (working.containsKey(key)) return
        working[key] = op
        scope.launch {
            try {
                block()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: SelfBuildRefused) {
                // The gateway's own sentence for the owner, as it wrote it.
                haptics.reject()
                snackbar.showSnackbar(e.message.orEmpty())
            } catch (e: Exception) {
                haptics.reject()
                snackbar.showSnackbar("$failed ${e.friendlyMessage()}")
            } finally {
                working.remove(key)
            }
        }
    }

    companion object {
        fun rollbackKey(target: BuildTarget, channel: String) = "rollback:${target.wire}:$channel"
        const val RELEASE_TOGETHER = "release-together"
    }
}

/**
 * What the promote dialog says: what promoting does, whether this phone has run the build, and
 * what happened on the test device. Promoting a build nobody has run is allowed, and said out loud.
 */
internal fun promoteMessage(consequence: String, untried: Boolean, check: com.ryderdavid.hermes.data.selfbuild.DeviceCheck?): String =
    listOfNotNull(
        "$consequence You can roll back.",
        if (untried) "This phone has not run this build yet." else null,
        com.ryderdavid.hermes.data.selfbuild.DeviceCheck.lineOf(check),
    ).joinToString(" ")

@Composable
fun rememberImprovementActions(snackbar: SnackbarHostState): ImprovementActions {
    val workspace = LocalWorkspace.current
    val container = LocalAppContainer.current
    val haptics = LocalHaptics.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    return remember(workspace, snackbar, haptics) { ImprovementActions(workspace, container, scope, snackbar, haptics, context) }
}

/** The review sheet and the confirmations, for any screen that shows runs. */
@Composable
fun ImprovementOverlays(actions: ImprovementActions, onNavigate: (NavKey) -> Unit) {
    androidx.compose.runtime.SideEffect { actions.navigate = onNavigate }
    actions.sheetRunId?.let { id ->
        ImprovementSheet(runId = id, actions = actions, onNavigate = onNavigate, onDismiss = { actions.sheetRunId = null })
    }
    when (val c = actions.confirm) {
        null -> Unit
        is ImprovementConfirm.Promote -> {
            val consequence = if (c.run.target == BuildTarget.Gateway) "This deploys to the live gateway and restarts it."
                else "This builds a signed release of the app."
            AlertDialog(
                onDismissRequest = { actions.confirm = null },
                title = { Text("Promote “${c.run.displayTitle}” to main?") },
                text = { Text(promoteMessage(consequence, c.untried, c.run.build?.deviceCheck)) },
                confirmButton = { Button(onClick = { actions.confirm = null; actions.promote(c.run) }) { Text("Promote") } },
                dismissButton = { TextButton(onClick = { actions.confirm = null }) { Text("Cancel") } },
            )
        }
        is ImprovementConfirm.ReleaseTogether -> ReleaseTogetherDialog(
            ready = c.ready,
            nextApp = c.nextApp,
            onRelease = { ids -> actions.confirm = null; actions.releaseTogether(ids) },
            onDismiss = { actions.confirm = null },
        )
        is ImprovementConfirm.RollbackMain -> {
            val what = if (c.target == BuildTarget.Gateway) "the live gateway" else "the main app"
            val to = c.to?.version?.takeIf { it.isNotBlank() }
            AlertDialog(
                onDismissRequest = { actions.confirm = null },
                title = { Text(if (to != null) "Roll back main to $to?" else "Roll back main?") },
                text = {
                    Text(
                        listOfNotNull(
                            c.from?.version?.takeIf { it.isNotBlank() }?.let { "This takes $it off $what." } ?: "This changes $what.",
                            if (c.target == BuildTarget.Gateway) "The gateway restarts, and chats reconnect on their own." else "The main app updates to the earlier build.",
                        ).joinToString(" "),
                    )
                },
                confirmButton = { Button(onClick = { actions.confirm = null; actions.rollback(c.target, SelfBuildWire.CHANNEL_STABLE) }) { Text("Roll back") } },
                dismissButton = { TextButton(onClick = { actions.confirm = null }) { Text("Cancel") } },
            )
        }
    }
}
