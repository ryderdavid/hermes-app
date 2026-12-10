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
import com.ryderdavid.hermes.data.selfbuild.Run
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
    data class Promote(val run: Run) : ImprovementConfirm
    data class RollbackMain(val target: BuildTarget, val from: Build?, val to: Build?) : ImprovementConfirm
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
        }
    }

    fun install(build: Build) {
        haptics.confirm()
        installer.clear(build.id)
        installer.install(build, workspace.dashboard)
    }

    fun open(packageName: String) {
        if (!installer.open(packageName)) say("${ApkInstaller.appName(packageName)} is not installed on this phone.")
    }

    /** Opens Android's "Install unknown apps" page for this app; the install goes on when the person comes back. */
    fun allowInstalls() {
        runCatching { context.startActivity(installer.permissionIntent()) }
            .onFailure { say("Open Settings, Apps, Special app access, Install unknown apps, and allow Hermes.") }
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
        confirm = ImprovementConfirm.Promote(run)
    }

    fun promote(run: Run) = act(run.id, "promote", "Could not promote it.") {
        haptics.confirm()
        repo.promote(run.id)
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
    }
}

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
                text = { Text("$consequence You can roll back.") },
                confirmButton = { Button(onClick = { actions.confirm = null; actions.promote(c.run) }) { Text("Promote") } },
                dismissButton = { TextButton(onClick = { actions.confirm = null }) { Text("Cancel") } },
            )
        }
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
