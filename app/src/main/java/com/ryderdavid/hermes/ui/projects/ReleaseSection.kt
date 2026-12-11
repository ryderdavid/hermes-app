package com.ryderdavid.hermes.ui.projects

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.PauseCircleOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ryderdavid.hermes.core.network.friendlyMessage
import com.ryderdavid.hermes.data.selfbuild.Build
import com.ryderdavid.hermes.data.selfbuild.BuildTarget
import com.ryderdavid.hermes.data.selfbuild.Channels
import com.ryderdavid.hermes.data.selfbuild.ReleaseAction
import com.ryderdavid.hermes.data.selfbuild.ReleaseBranch
import com.ryderdavid.hermes.data.selfbuild.ReleaseCommit
import com.ryderdavid.hermes.data.selfbuild.ReleaseCutOff
import com.ryderdavid.hermes.data.selfbuild.ReleaseStatus
import com.ryderdavid.hermes.data.selfbuild.Run
import com.ryderdavid.hermes.data.selfbuild.RunAction
import com.ryderdavid.hermes.data.selfbuild.RunState
import com.ryderdavid.hermes.data.selfbuild.SelfBuildRefused
import com.ryderdavid.hermes.data.selfbuild.SelfBuildRepository
import com.ryderdavid.hermes.ui.boards.InlineNote
import com.ryderdavid.hermes.ui.boards.SectionHeader
import com.ryderdavid.hermes.ui.improvements.ChipAction
import com.ryderdavid.hermes.ui.improvements.ImprovementActions
import com.ryderdavid.hermes.ui.improvements.ImprovementChip
import com.ryderdavid.hermes.ui.improvements.PROMOTE_AGAIN_LABEL
import com.ryderdavid.hermes.ui.improvements.PROMOTE_LABEL
import com.ryderdavid.hermes.ui.util.Haptics
import com.ryderdavid.hermes.ui.util.LocalHaptics
import com.ryderdavid.hermes.ui.util.LocalWorkspace
import com.ryderdavid.hermes.ui.util.relativeTime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** A release command waiting for its one confirmation. Each names exactly what will happen. */
sealed interface ReleaseConfirm {
    data class Deploy(val count: Int) : ReleaseConfirm
    data class ReleaseApp(val count: Int) : ReleaseConfirm
    data class Land(val branch: ReleaseBranch) : ReleaseConfirm
    data class Rollback(val target: BuildTarget, val from: Build?, val to: Build) : ReleaseConfirm
}

/**
 * What a person can do from the Release section. Every button starts the same command a terminal
 * would (`hermes release …`), on the gateway's machine; the section then shows how it goes.
 */
@Stable
class ReleaseUi(
    private val repo: SelfBuildRepository,
    private val scope: CoroutineScope,
    private val snackbar: SnackbarHostState,
    private val haptics: Haptics,
) {
    var confirm by mutableStateOf<ReleaseConfirm?>(null)
    /** True from the tap until the gateway has answered, so a second tap cannot start a second command. */
    var starting by mutableStateOf(false)
        private set
    val canAct get() = repo.canAct

    fun start(kind: String, whenIdle: Boolean = false, force: Boolean = false, branch: String? = null) {
        if (starting) return
        starting = true
        haptics.confirm()
        scope.launch {
            try {
                repo.releaseAction(kind, whenIdle, force, branch)
                repo.refreshRelease()
            } catch (e: CancellationException) {
                throw e
            } catch (e: SelfBuildRefused) {
                haptics.reject()
                snackbar.showSnackbar(e.message.orEmpty())
            } catch (e: Exception) {
                haptics.reject()
                snackbar.showSnackbar("That did not start. ${e.friendlyMessage()}")
            } finally {
                starting = false
            }
        }
    }

    fun buildDevVersion(branch: ReleaseBranch) {
        if (starting) return
        starting = true
        scope.launch {
            try {
                val target = if (branch.halves == listOf(BuildTarget.App.wire)) BuildTarget.App else BuildTarget.Gateway
                repo.start(devVersionRequest(branch.branch), target = target)
                snackbar.showSnackbar("Asked for a dev version of ${branch.branch}. It shows up under Improvements.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                haptics.reject()
                snackbar.showSnackbar(e.message?.takeIf { it.isNotBlank() } ?: "That did not start. ${e.friendlyMessage()}")
            } finally {
                starting = false
            }
        }
    }

    companion object {
        fun devVersionRequest(branch: String) =
            "Build a dev version of the branch $branch exactly as it is: bring its commits into this run and change nothing else."
    }
}

@Composable
fun rememberReleaseUi(snackbar: SnackbarHostState): ReleaseUi {
    val workspace = LocalWorkspace.current
    val haptics = LocalHaptics.current
    val scope = rememberCoroutineScope()
    return remember(workspace, snackbar, haptics) { ReleaseUi(workspace.selfBuild, scope, snackbar, haptics) }
}

/** What each command is called while it runs and after it stopped. */
internal fun actionLabel(kind: String): String = when (kind) {
    ReleaseAction.DEPLOY_GATEWAY -> "Deploying the gateway"
    ReleaseAction.ROLLBACK_GATEWAY -> "Rolling the gateway back"
    ReleaseAction.RELEASE_APP -> "Releasing the app"
    ReleaseAction.ROLLBACK_APP -> "Rolling the app back"
    ReleaseAction.LAND -> "Merging a branch"
    ReleaseAction.RECORD -> "Recording what is live"
    ReleaseAction.RESTART_DASHBOARD -> "Restarting the dashboard"
    ReleaseAction.START_DEV_GATEWAY -> "Starting the dev gateway"
    else -> "Working"
}

/** "3 changes · live is 02fcaf34ca, deployed 5 min ago". */
internal fun gatewayLiveLine(status: ReleaseStatus): String {
    val live = status.gateway.live ?: return status.gateway.problem ?: "Nothing is known about the live gateway."
    val tag = live.tags.firstOrNull()?.let { " ($it)" }.orEmpty()
    val time = relativeTime(live.deployedAt?.toDouble()).takeIf { it.isNotBlank() }?.let { ", deployed ${it.replaceFirstChar(Char::lowercase)}" }.orEmpty()
    return "${live.short}$tag$time"
}

internal fun appLiveLine(status: ReleaseStatus): String {
    val release = status.app.latestRelease ?: return status.app.problem ?: "No release yet."
    val time = relativeTime(release.at?.toDouble()).takeIf { it.isNotBlank() }?.let { ", released ${it.replaceFirstChar(Char::lowercase)}" }.orEmpty()
    return "${release.version}$time"
}

/**
 * The Release section of the project whose folder is the self-build repository: what is live and
 * what waits, for the gateway and for the app, each with its one button; branches not merged
 * yet; improvements ready to promote; roll back; and health with its repairs. It shows the same
 * object `hermes release status` prints.
 */
/** Every gateway deploy from this section waits until Hermes is idle; the labels say so. */
internal const val DEPLOY_WHEN_IDLE = "Deploy when idle"
internal const val NOT_MERGED_HEADING = "Not merged"

/**
 * The run behind a "Not merged" row that its card in a chat would offer to promote, or null. The
 * row then shows that card's Promote button, which opens the same confirmation.
 */
internal fun promotableRun(branch: ReleaseBranch, runs: List<Run>): Run? {
    val id = branch.run?.id?.takeIf { it.isNotBlank() } ?: return null
    return runs.firstOrNull { it.id == id }?.takeIf { it.can(RunAction.PROMOTE) }
}

/** The words on that button: the same the run's card uses. */
internal fun promoteLabel(run: Run): String = if (run.promoteFailed) PROMOTE_AGAIN_LABEL else PROMOTE_LABEL

fun LazyListScope.releaseSection(
    status: ReleaseStatus,
    channels: Channels,
    runs: List<Run>,
    ui: ReleaseUi,
    improvements: ImprovementActions,
    onContinueChat: (ReleaseCutOff) -> Unit,
) {
    val running = status.runningAction
    val busy = running != null || ui.starting || !ui.canAct
    item(key = "release-head", contentType = "header") {
        SectionHeader("Release", relativeTime(status.generatedAt).takeIf { it.isNotBlank() }?.let { "Checked ${it.replaceFirstChar(Char::lowercase)}" })
    }
    if (running != null) {
        item(key = "release-running") { RunningAction(running, Modifier.padding(bottom = 8.dp)) }
    } else {
        status.lastTrouble?.let { trouble ->
            item(key = "release-trouble") {
                val deploy = trouble.kind == ReleaseAction.DEPLOY_GATEWAY || trouble.kind == ReleaseAction.ROLLBACK_GATEWAY
                InlineNote(
                    Icons.Rounded.ErrorOutline,
                    if (trouble.held) "Not deployed: Hermes was working. Nothing was changed." else "${actionLabel(trouble.kind)} did not finish.",
                    Modifier.padding(bottom = 8.dp),
                    detail = trouble.text,
                    isError = !trouble.held,
                    actionLabel = if (trouble.held && deploy) DEPLOY_WHEN_IDLE else null,
                    onAction = { ui.start(trouble.kind, whenIdle = true) },
                )
            }
        }
    }
    status.paused?.let { paused ->
        item(key = "release-paused") {
            InlineNote(Icons.Rounded.PauseCircleOutline, "Self-build is paused: new requests are refused.", Modifier.padding(bottom = 8.dp), detail = paused.reason)
        }
    }
    item(key = "release-gateway") {
        HalfCard(
            title = "Gateway",
            live = gatewayLiveLine(status),
            waiting = status.gateway.waiting,
            waitingCount = status.gateway.waitingCount,
            waitingNoun = "waiting for a deploy",
            nothing = "Live is up to date.",
            button = DEPLOY_WHEN_IDLE,
            enabled = !busy && status.gateway.waitingCount > 0 && status.gateway.problem == null,
            onClick = { ui.confirm = ReleaseConfirm.Deploy(status.gateway.waitingCount) },
            modifier = Modifier.padding(bottom = 8.dp),
        )
    }
    item(key = "release-app") {
        HalfCard(
            title = "App",
            live = appLiveLine(status),
            waiting = status.app.waiting,
            waitingCount = status.app.waitingCount,
            waitingNoun = "waiting for a release",
            nothing = "Everything is released.",
            button = "Release…",
            enabled = !busy && status.app.waitingCount > 0 && status.app.problem == null,
            onClick = { ui.confirm = ReleaseConfirm.ReleaseApp(status.app.waitingCount) },
            note = if (status.app.runnerKnows == false) "This release was made outside Hermes, so Roll back does not know it yet." else null,
            noteAction = if (status.app.runnerKnows == false && !busy) "Record it" to { ui.start(ReleaseAction.RECORD) } else null,
        )
    }
    if (status.notMerged.branches.isNotEmpty()) {
        item(key = "release-branches-head", contentType = "subheader") {
            SubHeader(NOT_MERGED_HEADING, ReleaseStatus.countOf(status.notMerged.count, "branch").replace("branchs", "branches"))
        }
        items(status.notMerged.branches.size, key = { "release-branch-${status.notMerged.branches[it].branch}" }, contentType = { "branch" }) { index ->
            val branch = status.notMerged.branches[index]
            BranchRow(branch, promotableRun(branch, runs), busy, ui, improvements, Modifier.padding(bottom = 8.dp))
        }
    }
    val ready = runs.filter { it.state == RunState.Ready || it.state == RunState.NeedsInput || it.state.inProgress }
    if (ready.isNotEmpty()) {
        item(key = "release-runs-head", contentType = "subheader") { SubHeader("Improvements", null) }
        items(ready.size, key = { "release-run-${ready[it].id}" }, contentType = { "run" }) { index ->
            ImprovementChip(ready[index], improvements, Modifier.padding(bottom = 8.dp))
        }
    }
    val backGateway = channels.gateway.stable.rollbackTo
    val backApp = channels.app.stable.rollbackTo
    if (backGateway != null || backApp != null) {
        item(key = "release-rollback") {
            RollbackRow(channels, backGateway, backApp, busy, ui)
        }
    }
    item(key = "release-health") { HealthCard(status, busy, ui, Modifier.padding(top = 8.dp)) }
    if (status.cutOff.isNotEmpty()) {
        items(status.cutOff.size, key = { "release-cut-${status.cutOff[it].sessionId}" }, contentType = { "cutoff" }) { index ->
            val cut = status.cutOff[index]
            InlineNote(
                Icons.Rounded.CloudOff,
                cutOffLine(cut),
                Modifier.padding(top = 8.dp),
                detail = "The chat's last turn did not finish.",
                actionLabel = "Continue",
                onAction = { onContinueChat(cut) },
            )
        }
    }
}

/** "Cut off by a restart at 22:07", with the day when it was not today. */
internal fun cutOffLine(cut: ReleaseCutOff, now: Long = System.currentTimeMillis(), zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): String {
    val why = when (cut.reason) {
        null, "", "shutdown", "restart" -> "a restart"
        else -> cut.reason
    }
    val at = cut.at?.takeIf { it > 0 }?.let { java.time.Instant.ofEpochMilli((it * 1000).toLong()).atZone(zone) } ?: return "Cut off by $why"
    val today = java.time.Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    val pattern = if (at.toLocalDate() == today) "HH:mm" else "d MMM, HH:mm"
    return "Cut off by $why at " + at.format(java.time.format.DateTimeFormatter.ofPattern(pattern, java.util.Locale.getDefault()))
}

/** What the person is told to send to a chat that was cut off. */
const val CONTINUE_AFTER_RESTART = "You were cut off by a restart. Continue from where you stopped."

@Composable
private fun SubHeader(title: String, detail: String?) {
    Row(Modifier.fillMaxWidth().padding(start = 4.dp, top = 12.dp, bottom = 8.dp).semantics { heading() }, verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        if (detail != null) Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun RunningAction(action: ReleaseAction, modifier: Modifier = Modifier) {
    Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.secondaryContainer, modifier = modifier.fillMaxWidth()) {
        Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
            LoadingIndicator(Modifier.size(32.dp))
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(actionLabel(action.kind) + if (action.whenIdle) " when Hermes is idle" else "", style = MaterialTheme.typography.titleMedium)
                if (action.text.isNotBlank()) {
                    Text(action.text, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun HalfCard(
    title: String,
    live: String,
    waiting: List<ReleaseCommit>,
    waitingCount: Int,
    waitingNoun: String,
    nothing: String,
    button: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    note: String? = null,
    noteAction: Pair<String, () -> Unit>? = null,
) {
    Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleMedium)
                    Text("Live: $live", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (waitingCount > 0) {
                    Button(onClick = onClick, enabled = enabled) { Text(button) }
                }
            }
            if (waitingCount == 0) {
                Text(nothing, style = MaterialTheme.typography.bodyMedium)
            } else {
                Text("Waiting: ${ReleaseStatus.countOf(waitingCount, "change")} $waitingNoun", style = MaterialTheme.typography.labelLarge)
                waiting.take(SHOWN_COMMITS).forEach { commit ->
                    Text("• ${commit.subject}", style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                if (waitingCount > SHOWN_COMMITS) {
                    Text("and ${waitingCount - SHOWN_COMMITS} more", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (note != null) {
                Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                noteAction?.let { (label, act) -> TextButton(onClick = act) { Text(label) } }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BranchRow(
    branch: ReleaseBranch,
    promotable: Run?,
    busy: Boolean,
    ui: ReleaseUi,
    improvements: ImprovementActions,
    modifier: Modifier = Modifier,
) {
    val halves = branch.halves.joinToString(" and ").ifBlank { "no file change" }
    val pushed = when (branch.pushed) {
        "yes" -> "pushed"
        "behind" -> "pushed, but behind"
        else -> "not pushed"
    }
    val facts = listOfNotNull(
        branch.ahead?.let { ReleaseStatus.countOf(it, "commit") },
        halves,
        pushed,
        relativeTime(branch.at.toDouble()).takeIf { it.isNotBlank() }?.replaceFirstChar(Char::lowercase),
        branch.run?.let { "improvement ${it.state.replace('_', ' ')}" },
    ).joinToString(" · ")
    Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(branch.branch, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(branch.subject, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(facts, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (promotable != null) {
                // Exactly the run card's button: same action, same confirmation.
                FilledTonalButton(
                    onClick = { improvements.perform(promotable, ChipAction.Promote) },
                    enabled = improvements.working[promotable.id] == null,
                    modifier = Modifier.padding(top = 4.dp),
                ) { Text(promoteLabel(promotable)) }
            } else if (branch.run == null && branch.halves.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
                    FilledTonalButton(onClick = { ui.confirm = ReleaseConfirm.Land(branch) }, enabled = !busy) { Text("Merge and release…") }
                    OutlinedButton(onClick = { ui.buildDevVersion(branch) }, enabled = !busy) { Text("Build a dev version") }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RollbackRow(channels: Channels, gateway: Build?, app: Build?, busy: Boolean, ui: ReleaseUi) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
        if (gateway != null) {
            TextButton(onClick = { ui.confirm = ReleaseConfirm.Rollback(BuildTarget.Gateway, channels.gateway.stable.current, gateway) }, enabled = !busy) {
                Text("Roll back gateway…")
            }
        }
        if (app != null) {
            TextButton(onClick = { ui.confirm = ReleaseConfirm.Rollback(BuildTarget.App, channels.app.stable.current, app) }, enabled = !busy) {
                Text("Roll back app…")
            }
        }
    }
}

@Composable
private fun HealthCard(status: ReleaseStatus, busy: Boolean, ui: ReleaseUi, modifier: Modifier = Modifier) {
    val health = status.health
    Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Health", style = MaterialTheme.typography.titleMedium)
            HealthLine("Live gateway", health.gateway, null, busy) {}
            HealthLine("Live dashboard", health.dashboard, "Restart", busy) { ui.start(ReleaseAction.RESTART_DASHBOARD) }
            HealthLine("Dev gateway", health.devGateway, "Start", busy) { ui.start(ReleaseAction.START_DEV_GATEWAY) }
            HealthLine("Ready to build", health.buildReady, null, busy, okText = "Yes") {}
            if (!status.mainCheckout.ok) {
                Text(
                    "The main checkout is on ${status.mainCheckout.branch ?: "no branch"}" +
                        (if (status.mainCheckout.dirty > 0) " with ${ReleaseStatus.countOf(status.mainCheckout.dirty, "changed file")}" else "") +
                        ". Releases need it on ${status.mainCheckout.expected} and clean.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            status.deployWaiting?.let {
                Text(
                    "A deploy of ${it.sha.orEmpty().take(10)} is waiting for Hermes to be idle.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun HealthLine(name: String, state: String, repair: String?, busy: Boolean, okText: String = "Running", onRepair: () -> Unit) {
    val ok = state == ReleaseStatus.OK
    val unknown = state == ReleaseStatus.UNKNOWN
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
            Text(name, style = MaterialTheme.typography.bodyLarge)
            Text(
                if (ok) okText else if (unknown) "Not checked" else state.replaceFirstChar(Char::uppercase),
                style = MaterialTheme.typography.bodySmall,
                color = if (ok || unknown) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
        }
        if (!ok && !unknown && repair != null) {
            FilledTonalButton(onClick = onRepair, enabled = !busy) { Text(repair) }
        }
    }
}

/** The confirmations. Each says what will happen in the words the terminal command uses. */
@Composable
fun ReleaseOverlays(ui: ReleaseUi) {
    val confirm = ui.confirm ?: return
    val dismiss = { ui.confirm = null }
    when (confirm) {
        is ReleaseConfirm.Deploy -> AlertDialog(
            onDismissRequest = dismiss,
            title = { Text("Deploy ${ReleaseStatus.countOf(confirm.count, "change")} to the live gateway?") },
            text = { Text("The gateway and the dashboard restart, and chats reconnect on their own. If a chat or an improvement is working, the deploy waits until it is done. You can roll back.") },
            confirmButton = { Button(onClick = { dismiss(); ui.start(ReleaseAction.DEPLOY_GATEWAY, whenIdle = true) }) { Text(DEPLOY_WHEN_IDLE) } },
            dismissButton = { TextButton(onClick = dismiss) { Text("Cancel") } },
        )
        is ReleaseConfirm.ReleaseApp -> AlertDialog(
            onDismissRequest = dismiss,
            title = { Text("Release the app with ${ReleaseStatus.countOf(confirm.count, "change")}?") },
            text = { Text("This runs the checks, builds and signs the next version, publishes it, and files the APK. The app then offers the update. It takes a few minutes.") },
            confirmButton = { Button(onClick = { dismiss(); ui.start(ReleaseAction.RELEASE_APP) }) { Text("Release") } },
            dismissButton = { TextButton(onClick = dismiss) { Text("Cancel") } },
        )
        is ReleaseConfirm.Land -> {
            val then = when {
                confirm.branch.halves.size > 1 -> "then deploys the gateway when Hermes is idle and releases the app"
                confirm.branch.halves == listOf(BuildTarget.App.wire) -> "then releases the app"
                else -> "then deploys the gateway when Hermes is idle"
            }
            AlertDialog(
                onDismissRequest = dismiss,
                title = { Text("Merge ${confirm.branch.branch}?") },
                text = { Text("This runs the checks on the merge, merges it into the release branch with a merge commit, $then. Nothing moves if a check fails.") },
                confirmButton = { Button(onClick = { dismiss(); ui.start(ReleaseAction.LAND, whenIdle = true, branch = confirm.branch.branch) }) { Text("Merge and release") } },
                dismissButton = { TextButton(onClick = dismiss) { Text("Cancel") } },
            )
        }
        is ReleaseConfirm.Rollback -> {
            val gateway = confirm.target == BuildTarget.Gateway
            val to = confirm.to.version.ifBlank { confirm.to.shortCommit.orEmpty() }
            AlertDialog(
                onDismissRequest = dismiss,
                title = { Text(if (gateway) "Roll the live gateway back to $to?" else "Roll the app back to $to?") },
                text = {
                    Text(
                        listOfNotNull(
                            confirm.from?.version?.takeIf { it.isNotBlank() }?.let { "This takes $it off." },
                            if (gateway) "The gateway restarts when Hermes is idle, and chats reconnect on their own."
                            else "A new version is released whose content is $to; version numbers only go up.",
                            confirm.to.notes?.takeIf { it.isNotBlank() }?.let { "What you go back to:\n$it" },
                        ).joinToString("\n\n"),
                    )
                },
                confirmButton = {
                    Button(onClick = {
                        dismiss()
                        ui.start(if (gateway) ReleaseAction.ROLLBACK_GATEWAY else ReleaseAction.ROLLBACK_APP, whenIdle = gateway)
                    }) { Text("Roll back") }
                },
                dismissButton = { TextButton(onClick = dismiss) { Text("Cancel") } },
            )
        }
    }
}

private const val SHOWN_COMMITS = 4
