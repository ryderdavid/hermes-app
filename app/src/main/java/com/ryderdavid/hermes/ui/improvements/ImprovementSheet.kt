package com.ryderdavid.hermes.ui.improvements

import android.content.ClipData
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.toClipEntry
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.NavKey
import androidx.window.core.layout.WindowSizeClass
import com.ryderdavid.hermes.core.network.friendlyMessage
import com.ryderdavid.hermes.data.selfbuild.Build
import com.ryderdavid.hermes.data.selfbuild.Channel
import com.ryderdavid.hermes.data.selfbuild.BuildTarget
import com.ryderdavid.hermes.data.selfbuild.Run
import com.ryderdavid.hermes.data.selfbuild.RunAction
import com.ryderdavid.hermes.data.selfbuild.RunState
import com.ryderdavid.hermes.data.selfbuild.SelfBuildWire
import com.ryderdavid.hermes.ui.chat.MarkdownText
import com.ryderdavid.hermes.ui.components.TooltipIconButton
import com.ryderdavid.hermes.ui.navigation.ChatRoute
import com.ryderdavid.hermes.ui.theme.LocalHermesColors
import com.ryderdavid.hermes.ui.util.LocalHaptics
import com.ryderdavid.hermes.ui.util.LocalWorkspace
import com.ryderdavid.hermes.ui.util.relativeTime
import kotlinx.coroutines.launch

/**
 * Everything about one run and everything that can be done to it: a bottom sheet on a narrow
 * window, a dialog in the middle of a wide one. It reads the run from the repository, so it
 * follows the run while it is open.
 */
@Composable
fun ImprovementSheet(runId: String, actions: ImprovementActions, onNavigate: (NavKey) -> Unit, onDismiss: () -> Unit) {
    val workspace = LocalWorkspace.current
    val runs by workspace.selfBuild.runs.collectAsStateWithLifecycle()
    val run = runs.firstOrNull { it.id == runId }
    if (run == null) {
        // The run left the list (the gateway dropped it): nothing to show.
        LaunchedEffect(runId) { onDismiss() }
        return
    }
    val wide = currentWindowAdaptiveInfo().windowSizeClass.isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_EXPANDED_LOWER_BOUND)
    if (wide) {
        Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Surface(
                shape = MaterialTheme.shapes.extraLarge,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                tonalElevation = 6.dp,
                modifier = Modifier.padding(24.dp).widthIn(max = 640.dp).heightIn(max = 760.dp),
            ) {
                Box {
                    Column(Modifier.verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 24.dp)) {
                        SheetBody(run, actions, onNavigate, onDismiss)
                    }
                    // TooltipIconButton puts its modifier on the inner button, not on the
                    // TooltipBox that is this Box's child, so the alignment lives on a wrapper.
                    Box(Modifier.align(Alignment.TopEnd).padding(12.dp)) {
                        TooltipIconButton(Icons.Rounded.Close, "Close", onDismiss)
                    }
                }
            }
        }
    } else {
        ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).navigationBarsPadding().padding(bottom = 20.dp)) {
                SheetBody(run, actions, onNavigate, onDismiss)
            }
        }
    }
}

@Composable
private fun SheetBody(run: Run, actions: ImprovementActions, onNavigate: (NavKey) -> Unit, onDismiss: () -> Unit) {
    val workspace = LocalWorkspace.current
    val model = rememberChipModel(run)
    val colors = toneColors(model.tone)
    val channels by workspace.selfBuild.channels.collectAsStateWithLifecycle()
    val busyOp = actions.working[run.id]
    val build = run.build
    Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
        // What it is and where it stands.
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StateBadge(model, size = 32)
                Spacer(Modifier.width(10.dp))
                Text(model.headline, style = MaterialTheme.typography.labelLargeEmphasized, color = colors.accent)
            }
            Text(
                run.displayTitle, style = MaterialTheme.typography.headlineSmallEmphasized,
                modifier = Modifier.padding(end = 32.dp).semantics { heading() },
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                run.beadId?.takeIf { it.isNotBlank() }?.let { BeadPill(it) }
                run.target?.let { Pill(it.label) }
                if (run.attempt > 1) Pill("Attempt ${run.attempt}")
                run.origin?.sessionId?.let { sid ->
                    Pill(
                        run.origin.sessionTitle?.takeIf { it.isNotBlank() } ?: "Open the chat",
                        trailing = Icons.AutoMirrored.Rounded.ArrowForward,
                        label = "Open the chat this came from",
                        onClick = { onDismiss(); onNavigate(ChatRoute(sessionId = sid)) },
                    )
                }
            }
            // Where the request came from and what the fix is built on (§11, §12).
            listOfNotNull(sentFromLine(run), builtOnLine(run)).forEach {
                Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        // The one thing to do next, then the rest.
        if (model.asks) {
            Surface(color = LocalHermesColors.current.warningContainer, contentColor = LocalHermesColors.current.onWarningContainer, shape = MaterialTheme.shapes.large) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(model.detail.orEmpty(), style = MaterialTheme.typography.bodyLarge)
                    QuestionAnswers(run, enabled = busyOp == null, onAnswer = { o, t -> actions.answer(run, o, t) })
                }
            }
        } else if (run.build != null) {
            // Install progress, a needed permission or an install failure shows here in words.
            val installLine = model.installNote
            if (installLine != null) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(installLine, style = MaterialTheme.typography.bodyMedium, color = if (model.tone == ChipTone.Error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                    if (model.progress != null && !model.installBusy) LinearWavyProgressIndicator(progress = { model.progress }, modifier = Modifier.fillMaxWidth())
                    else if (model.installBusy) LinearWavyProgressIndicator(Modifier.fillMaxWidth())
                }
            }
        }
        ActionRow(run, model, channels.of(run.target ?: BuildTarget.App).let { if (build?.channel == SelfBuildWire.CHANNEL_STABLE) it.stable else it.dev }, actions, busyOp)
        // Where Promote would be: a fix that goes to main with others, or one the main gateway promotes.
        ElsewhereNotes(run, actions)

        if (run.beads.isNotEmpty()) {
            // A bead that waits for an answer opens the chat the epic run was started in.
            val openChat: (() -> Unit)? = run.origin?.sessionId?.let { sid -> { onDismiss(); onNavigate(ChatRoute(sessionId = sid)) } }
            Section("In this epic") { EpicBeadsList(run.beads, onOpenChat = openChat) }
        }

        rememberProgressMarks(run)?.let { marks ->
            Section("How far it has got") { ProgressMarksList(marks) }
        }

        run.error?.let { error ->
            Section("What went wrong") {
                Text(error.summary.ifBlank { "The attempt did not finish." }, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.error)
                error.plainReason?.let { Text(it, style = MaterialTheme.typography.bodyMedium, maxLines = 4, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) }
                error.next?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                Text(
                    when {
                        run.promoteFailed -> "Main did not change. The dev build is still there, and you can promote it again."
                        run.state == RunState.Promoted -> "The rollback did not finish. Main still runs this build."
                        run.interrupted -> "The gateway restarted before this finished. Nothing was published."
                        else -> "Nothing was published. The build you had is untouched."
                    },
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                error.logTail?.takeIf { it.isNotBlank() }?.let { Mono(it) }
            }
        }

        build?.notes?.takeIf { it.isNotBlank() }?.let { notes ->
            Section("What changed") { MarkdownText(notes) }
        }

        if (build != null) {
            Section("On the test device") { DeviceCheckLine(build) }
            Section("Build") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Fact("Version", build.version)
                    build.tag?.let { Fact("Tag", it) }
                    build.shortCommit?.let { Fact("Commit", it) }
                    build.apk?.size?.takeIf { it > 0 }?.let { Fact("Size", sizeLabel(it)) }
                    build.createdAt?.let { Fact("Built", relativeTime(it)) }
                    build.gateway?.url?.let { Fact("Dev gateway", it) }
                    build.gateway?.healthy?.let { Fact("Health", if (it) "Healthy" else "Not answering") }
                }
            }
        }

        Section("Progress") {
            Timeline(run)
            // The protocol keeps no history of attempts: say there were earlier ones, and where they are.
            earlierAttempts(run)?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
            }
        }

        Section("You asked") {
            SelectionContainer { Text(run.request, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }

        LogSection(run, actions)
    }
}

/**
 * The filled button is the model's next step (install, open, and promote only once this phone
 * runs the build). Promote is tonal until then, rolling back outlined, stopping a text button.
 * Only what the gateway accepts now is offered.
 */
@Composable
private fun ActionRow(run: Run, model: ChipModel, slot: Channel, actions: ImprovementActions, busyOp: String?) {
    val idle = busyOp == null
    val primary = model.primary?.takeIf { it.action != ChipAction.Review && it.action != ChipAction.Details }
    val build = run.build
    val channel = build?.channel ?: SelfBuildWire.CHANNEL_DEV
    val main = channel == SelfBuildWire.CHANNEL_STABLE
    val pending by LocalWorkspace.current.selfBuild.pendingRollbacks.collectAsStateWithLifecycle()
    val rollingBack = run.target?.let { "${it.wire}:$channel" in pending } == true
    val rollbackBusy = rollingBack || run.target?.let { actions.working[ImprovementActions.rollbackKey(it, channel)] } != null
    // The gateway decides whether there is a way back; a "previous" that is what already runs is not one.
    val canRollBack = run.can(RunAction.ROLLBACK) && run.target != null && (slot.previous == null || slot.rollbackTo != null)
    val stopInstall = model.secondary?.takeIf { it.action == ChipAction.StopInstall }
    val retryElsewhere = run.can(RunAction.RETRY) && primary?.action != ChipAction.Retry
    val any = primary != null || model.tonal != null || canRollBack || retryElsewhere || run.can(RunAction.ABANDON) || stopInstall != null
    if (!any) return
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            primary?.let { button ->
                Button(onClick = { actions.perform(run, button.action) }, enabled = idle, shapes = ButtonDefaults.shapes(), modifier = Modifier.heightIn(min = 48.dp)) {
                    if ((busyOp == "retry" && button.action == ChipAction.Retry) || (busyOp == "promote" && button.action == ChipAction.Promote)) Spinner()
                    Text(button.label)
                }
            }
            model.tonal?.let { button ->
                FilledTonalButton(onClick = { actions.perform(run, button.action) }, enabled = idle, shapes = ButtonDefaults.shapes(), modifier = Modifier.heightIn(min = 48.dp)) {
                    if (busyOp == "promote" && button.action == ChipAction.Promote) Spinner()
                    Text(button.label)
                }
            }
            if (canRollBack) {
                OutlinedButton(onClick = { actions.askRollback(run.target!!, channel) }, enabled = idle && !rollbackBusy, modifier = Modifier.heightIn(min = 48.dp)) {
                    if (rollbackBusy) Spinner()
                    Text(if (rollingBack) "Rolling back…" else if (main) "Roll back main…" else "Roll back")
                }
            }
            if (retryElsewhere) {
                // After a failed promote, Retry means the whole run again: possible, never the lead.
                TextButton(onClick = { actions.retry(run) }, enabled = idle, modifier = Modifier.heightIn(min = 48.dp)) {
                    if (busyOp == "retry") Spinner()
                    Text(if (run.promoteFailed) "Start over" else "Retry")
                }
            }
            stopInstall?.let { button ->
                TextButton(onClick = { actions.perform(run, button.action) }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Stop download") }
            }
            if (run.can(RunAction.ABANDON)) {
                TextButton(onClick = { actions.abandon(run) }, enabled = idle, modifier = Modifier.heightIn(min = 48.dp)) {
                    if (busyOp == "abandon") Spinner()
                    Text(if (run.state == RunState.Ready) "Abandon" else "Stop")
                }
            }
        }
        if (canRollBack) {
            Text(
                slot.rollbackTo?.version?.takeIf { it.isNotBlank() }?.let { "Rolling back returns ${if (main) "main" else "dev"} to $it." }
                    ?: if (main && run.target == BuildTarget.App) "Rolling back releases a new version without this change." else "Rolling back returns to the build before this one.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * What stands where Promote would be when this fix cannot be promoted from here by itself: it
 * goes to main with the fixes it was built on (§13), or this is a dev gateway (§10).
 */
@Composable
private fun ElsewhereNotes(run: Run, actions: ImprovementActions) {
    val repo = LocalWorkspace.current.selfBuild
    val runs by repo.runs.collectAsStateWithLifecycle()
    val listActions by repo.listActions.collectAsStateWithLifecycle()
    waitsLine(run)?.let { line ->
        val together = remember(runs) { readyTogether(runs) }
        val offered = offersReleaseTogether(together.size, listActions) && together.any { it.id == run.id }
        GatewaySwitchNote(line, "Release together".takeIf { offered }, onClick = actions::askReleaseTogether)
    }
    mainOnlyLine(run)?.let { line ->
        GatewaySwitchNote(line, OPEN_MAIN_GATEWAY.takeIf { actions.knowsMainGateway }, onClick = actions::openMainGateway)
    }
}

@Composable
private fun Spinner() {
    LoadingIndicator(Modifier.size(20.dp), color = MaterialTheme.colorScheme.onSurface)
    Spacer(Modifier.width(8.dp))
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.labelLargeEmphasized, color = MaterialTheme.colorScheme.primary, modifier = Modifier.semantics { heading() })
        content()
    }
}

@Composable
private fun Fact(label: String, value: String) {
    Row {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(104.dp))
        SelectionContainer(Modifier.weight(1f)) { Text(value, style = MaterialTheme.typography.bodyMedium) }
    }
}

/**
 * One height for every pill under the title. The pills sit side by side in one row, so a plain
 * label ("App") shorter than the tappable ones beside it looks like a mistake.
 */
internal val PILL_MIN_HEIGHT: Dp = 40.dp

@Composable
private fun Pill(
    text: String,
    trailing: androidx.compose.ui.graphics.vector.ImageVector? = null,
    label: String? = null,
    onClick: (() -> Unit)? = null,
) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.clip(CircleShape).then(
            if (onClick != null) Modifier.clickable(onClickLabel = label, role = Role.Button, onClick = onClick) else Modifier,
        ),
    ) {
        Row(Modifier.heightIn(min = PILL_MIN_HEIGHT).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(text, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 200.dp))
            if (trailing != null) {
                Spacer(Modifier.width(6.dp))
                Icon(trailing, null, Modifier.size(16.dp))
            }
        }
    }
}

/** "Bead hc-a1b"; a tap copies the id. */
@Composable
private fun BeadPill(id: String) {
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val haptics = LocalHaptics.current
    var copied by remember { mutableStateOf(false) }
    Pill(
        "Bead $id",
        trailing = if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
        label = "Copy the bead id",
        onClick = {
            haptics.tick()
            scope.launch {
                clipboard.setClipEntry(ClipData.newPlainText("Bead", id).toClipEntry())
                copied = true
                kotlinx.coroutines.delay(1400)
                copied = false
            }
        },
    )
}

@Composable
private fun Timeline(run: Run) {
    val steps = remember(run) { timeline(run) }
    val extra = LocalHermesColors.current
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        steps.forEach { step ->
            Row(Modifier.heightIn(min = 32.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
                    when (step.mark) {
                        StepMark.Done -> Icon(Icons.Rounded.Check, null, Modifier.size(18.dp), tint = extra.success)
                        StepMark.Current -> LoadingIndicator(Modifier.size(24.dp))
                        StepMark.Failed -> Icon(Icons.Rounded.ErrorOutline, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.error)
                        StepMark.Todo -> Box(Modifier.size(8.dp).background(MaterialTheme.colorScheme.outlineVariant, CircleShape))
                    }
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.padding(vertical = 4.dp)) {
                    Text(
                        step.label,
                        style = if (step.mark == StepMark.Current) MaterialTheme.typography.bodyLargeEmphasized else MaterialTheme.typography.bodyLarge,
                        color = when (step.mark) {
                            StepMark.Todo -> MaterialTheme.colorScheme.onSurfaceVariant
                            StepMark.Failed -> MaterialTheme.colorScheme.error
                            else -> MaterialTheme.colorScheme.onSurface
                        },
                    )
                    step.note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
        }
    }
}

@Composable
private fun Mono(text: String) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHighest, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth()) {
        SelectionContainer {
            Text(
                text.trimEnd(),
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                modifier = Modifier.heightIn(max = 280.dp).verticalScroll(rememberScrollState()).horizontalScroll(rememberScrollState()).padding(12.dp),
            )
        }
    }
}

/** The tail of the run's log, fetched when asked for. */
@Composable
private fun LogSection(run: Run, actions: ImprovementActions) {
    var open by remember(run.id) { mutableStateOf(false) }
    var loading by remember(run.id) { mutableStateOf(false) }
    var text by remember(run.id) { mutableStateOf<String?>(null) }
    var error by remember(run.id) { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val load: () -> Unit = {
        loading = true
        error = null
        scope.launch {
            try {
                text = actions.log(run)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.friendlyMessage()
            } finally {
                loading = false
            }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { open = !open; if (open && text == null) load() }, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(if (open) "Hide log" else "View log")
            }
            if (open) {
                if (loading) LoadingIndicator(Modifier.size(28.dp))
                else TooltipIconButton(Icons.Rounded.Refresh, "Reload the log", load)
            }
        }
        AnimatedVisibility(open) {
            when {
                error != null -> Text(error.orEmpty(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                text != null -> Mono(text.orEmpty().ifBlank { "The log is empty so far." })
                else -> Spacer(Modifier.size(1.dp))
            }
        }
    }
}
