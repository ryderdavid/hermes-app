package com.ryderdavid.hermes.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.HelpOutline
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RocketLaunch
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.ryderdavid.hermes.core.model.Role
import com.ryderdavid.hermes.core.model.TranscriptItem
import com.ryderdavid.hermes.data.autopilot.Autopilot
import com.ryderdavid.hermes.data.autopilot.AutopilotCard
import com.ryderdavid.hermes.data.autopilot.AutopilotPhase
import com.ryderdavid.hermes.data.devloop.OfferCard
import com.ryderdavid.hermes.data.devloop.OfferProgress
import com.ryderdavid.hermes.ui.theme.LocalHermesColors

/** The board a new project chat's Autopilot sends to: its slug, display name, and the project's name. */
data class AutopilotTarget(val slug: String, val name: String, val project: String?, val folder: String? = null)

/**
 * [projectId]'s own board ([Autopilot.boardFor]) as an Autopilot target; null when it has none or
 * the lookup fails. Used by a new project chat and by the project page's message box.
 */
suspend fun autopilotTargetFor(workspace: com.ryderdavid.hermes.data.workspace.Workspace, projectId: String): AutopilotTarget? = try {
    val project = workspace.projects()?.firstOrNull { it.id == projectId }
    if (project == null) {
        null
    } else {
        val boards = com.ryderdavid.hermes.data.kanban.KanbanClient(workspace.dashboard).boards()
        Autopilot.boardFor(projectId, project.primaryPath, boards)?.let { s ->
            AutopilotTarget(s, boards.boards.firstOrNull { it.slug == s }?.name ?: s, project.name, project.primaryPath)
        }
    }
} catch (e: kotlinx.coroutines.CancellationException) {
    throw e
} catch (e: Exception) {
    null
}

/** What a Needs you row says for an autopilot chat (Home, Chats). */
fun autopilotNeedLine(phase: AutopilotPhase?): String = when (phase) {
    is AutopilotPhase.ReadyToTest -> "Ready to test" + (phase.version?.let { ": $it" } ?: "")
    is AutopilotPhase.NeedsInput -> phase.question.lineSequence().firstOrNull()?.take(120) ?: "The worker has a question"
    else -> "Autopilot"
}

/** The live card's title and subtitle for [phase]. */
internal fun autopilotHeading(phase: AutopilotPhase): String = when (phase) {
    AutopilotPhase.Queued -> "Sent to a worker"
    is AutopilotPhase.Working -> "Sent to a worker"
    is AutopilotPhase.NeedsInput -> "The worker needs you"
    is AutopilotPhase.ReadyToTest -> "Ready to test"
    is AutopilotPhase.Blocked -> "The worker stopped"
    AutopilotPhase.Stopped -> "Stopped"
    is AutopilotPhase.Done -> "Finished"
}

/**
 * An autopilot chat's transcript: the owner's request and later notes as their messages, then
 * the card: live steps with Worker thread and Stop; Ready to test with the calls, Install and
 * Send back; or the worker's question with an answer field.
 */
@Composable
fun AutopilotThread(
    card: AutopilotCard,
    busy: Boolean,
    offer: OfferCard?,
    onInstall: (OfferCard) -> Unit,
    onOpenThread: () -> Unit,
    onStop: () -> Unit,
    onAnswer: (String) -> Unit,
    onSendBack: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        UserMessage(TranscriptItem.Message(key = "autopilot-request", role = Role.User, text = card.link.request, timestamp = card.link.createdAt))
        card.link.notes.forEachIndexed { i, note ->
            UserMessage(TranscriptItem.Message(key = "autopilot-note-$i", role = Role.User, text = note))
        }
        AutopilotStateCard(card, busy, offer, onInstall, onOpenThread, onStop, onAnswer, onSendBack)
    }
}

@Composable
private fun AutopilotStateCard(
    card: AutopilotCard,
    busy: Boolean,
    offer: OfferCard?,
    onInstall: (OfferCard) -> Unit,
    onOpenThread: () -> Unit,
    onStop: () -> Unit,
    onAnswer: (String) -> Unit,
    onSendBack: (String) -> Unit,
) {
    val phase = card.phase
    val colors = LocalHermesColors.current
    val icon: ImageVector = when (phase) {
        is AutopilotPhase.ReadyToTest -> Icons.Rounded.PhoneAndroid
        is AutopilotPhase.NeedsInput -> Icons.Rounded.HelpOutline
        else -> Icons.Rounded.RocketLaunch
    }
    val subtitle = when (phase) {
        is AutopilotPhase.ReadyToTest -> phase.version ?: card.link.taskId
        is AutopilotPhase.NeedsInput -> "${card.link.taskId} · paused"
        else -> "${card.link.taskId} · ${card.link.board} board"
    }
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = MaterialTheme.shapes.extraLarge,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(40.dp).background(MaterialTheme.colorScheme.tertiaryContainer, MaterialTheme.shapes.medium),
                    contentAlignment = Alignment.Center,
                ) { Icon(icon, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onTertiaryContainer) }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(autopilotHeading(phase), style = MaterialTheme.typography.titleMedium)
                    Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                when {
                    phase.needsYou -> Chip("Needs you", colors.warningContainer, colors.onWarningContainer)
                    phase == AutopilotPhase.Queued || phase is AutopilotPhase.Working ->
                        Chip("Live", MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
                }
            }
            when (phase) {
                AutopilotPhase.Queued, is AutopilotPhase.Working -> {
                    Steps(if (phase is AutopilotPhase.Working) phase.step else 0, started = phase is AutopilotPhase.Working)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        FilledTonalButton(onClick = onOpenThread, modifier = Modifier.weight(1f), shapes = ButtonDefaults.shapes()) {
                            Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Worker thread")
                        }
                        OutlinedButton(onClick = onStop, enabled = !busy, modifier = Modifier.weight(1f), shapes = ButtonDefaults.shapes()) {
                            Icon(Icons.Rounded.Stop, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Stop")
                        }
                    }
                }
                is AutopilotPhase.ReadyToTest -> {
                    if (phase.calls.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Calls the worker made", style = MaterialTheme.typography.labelLarge)
                            phase.calls.forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium) }
                        }
                    }
                    offer?.progress?.let { p -> ProgressLine(p) }
                    var sendingBack by rememberSaveable(card.link.taskId) { mutableStateOf(false) }
                    if (sendingBack) {
                        ReplyField("What should change?", busy, onSend = { onSendBack(it); sendingBack = false })
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            Button(
                                onClick = { offer?.let(onInstall) },
                                enabled = offer != null && offer.installable && (offer.progress == OfferProgress.Idle || offer.progress is OfferProgress.Failed),
                                modifier = Modifier.weight(1f), shapes = ButtonDefaults.shapes(),
                            ) { Icon(Icons.Rounded.Download, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Install") }
                            OutlinedButton(onClick = { sendingBack = true }, enabled = !busy, modifier = Modifier.weight(1f), shapes = ButtonDefaults.shapes()) {
                                Icon(Icons.AutoMirrored.Rounded.Undo, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Send back")
                            }
                        }
                    }
                }
                is AutopilotPhase.NeedsInput -> {
                    Text(phase.question, style = MaterialTheme.typography.bodyMedium)
                    ReplyField("Reply to resume the worker…", busy, onSend = onAnswer)
                }
                is AutopilotPhase.Blocked -> {
                    phase.reason?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                    ReplyField("Reply to resume the worker…", busy, onSend = onAnswer)
                }
                AutopilotPhase.Stopped -> ReplyField("Add a note and resume…", busy, onSend = onAnswer)
                is AutopilotPhase.Done -> phase.summary?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
            }
            card.error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
        }
    }
}

@Composable
private fun Chip(text: String, container: androidx.compose.ui.graphics.Color, content: androidx.compose.ui.graphics.Color) {
    Surface(color = container, contentColor = content, shape = CircleShape) {
        Text(
            text,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

/** The five steps: done ones ticked, the current one in primary, later ones dimmed. */
@Composable
private fun Steps(current: Int, started: Boolean) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Autopilot.STEPS.forEachIndexed { i, label ->
            val done = i < current
            val now = i == current && started
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(18.dp).background(
                        when {
                            done -> MaterialTheme.colorScheme.primary
                            now -> MaterialTheme.colorScheme.primaryContainer
                            else -> MaterialTheme.colorScheme.surfaceContainerHighest
                        },
                        CircleShape,
                    ),
                    contentAlignment = Alignment.Center,
                ) { if (done) Icon(Icons.Rounded.Check, null, Modifier.size(12.dp), tint = MaterialTheme.colorScheme.onPrimary) }
                Spacer(Modifier.width(10.dp))
                Text(
                    label,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = if (now) FontWeight.SemiBold else FontWeight.Normal),
                    color = if (done || now) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun ProgressLine(p: OfferProgress) {
    val text = when (p) {
        OfferProgress.Idle -> return
        OfferProgress.Approving -> "Approving…"
        OfferProgress.Refusing -> "Sending back…"
        is OfferProgress.Downloading -> "Downloading…"
        OfferProgress.Verifying -> "Checking the download…"
        OfferProgress.HandedToInstaller -> "Approved. Android's installer asks you to confirm."
        is OfferProgress.Failed -> p.reason
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (p.busy) { LoadingIndicator(Modifier.size(20.dp)); Spacer(Modifier.width(8.dp)) }
        Text(text, style = MaterialTheme.typography.bodySmall, color = if (p is OfferProgress.Failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
    }
}

/** A one-shot reply: a field and a send button; [onSend] gets the trimmed text. */
@Composable
private fun ReplyField(placeholder: String, busy: Boolean, onSend: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    Row(verticalAlignment = Alignment.CenterVertically) {
        com.ryderdavid.hermes.ui.components.HermesTextField(
            value = text,
            onValueChange = { text = it },
            placeholder = { Text(placeholder) },
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            shape = MaterialTheme.shapes.extraLarge,
            modifier = Modifier.weight(1f),
            maxLines = 5,
        )
        Spacer(Modifier.width(8.dp))
        FilledIconButton(
            onClick = { onSend(text.trim()); text = "" },
            enabled = text.isNotBlank() && !busy,
            shapes = IconButtonDefaults.shapes(),
        ) {
            if (busy) LoadingIndicator(Modifier.size(20.dp)) else Icon(if (placeholder.contains("resume")) Icons.Rounded.PlayArrow else Icons.AutoMirrored.Rounded.Send, "Send")
        }
    }
}
