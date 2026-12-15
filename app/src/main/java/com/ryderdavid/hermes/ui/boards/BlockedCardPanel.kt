package com.ryderdavid.hermes.ui.boards

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QuestionMark
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalContentColor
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ryderdavid.hermes.data.kanban.BlockedAction
import com.ryderdavid.hermes.data.kanban.BlockedKind
import com.ryderdavid.hermes.data.kanban.BlockedPanel
import com.ryderdavid.hermes.data.kanban.KanbanLinkedTask
import com.ryderdavid.hermes.ui.components.HermesTextField
import com.ryderdavid.hermes.ui.theme.LocalHermesColors

/** Label of the Needs-you button: "Send & resume" once a note is typed. */
fun resumeLabel(note: String): String = if (note.isBlank()) "Resume" else "Send & resume"

/**
 * Why a stopped card stopped, in full, and the one way to get it moving: Resume (with an optional
 * note) when it needs the owner, Retry / Retry on Opus 5.5 / Close card when its run failed, and
 * links to the parent cards when it waits on them (no button: it resumes by itself).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BlockedCardPanel(
    panel: BlockedPanel,
    acting: Boolean,
    onResume: (note: String) -> Unit,
    onRetry: () -> Unit,
    onRetryOnOpus: () -> Unit,
    onClose: () -> Unit,
    onOpenCard: (KanbanLinkedTask) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val hermes = LocalHermesColors.current
    val (markColor, markInk, icon) = when (panel.kind) {
        BlockedKind.NeedsYou -> Triple(hermes.warning, if (scheme.surface.luminance() < 0.5f) Color(0xFF2A1800) else Color.White, Icons.Rounded.QuestionMark)
        BlockedKind.Failed -> Triple(scheme.error, scheme.onError, Icons.Rounded.ErrorOutline)
        BlockedKind.Waiting -> Triple(scheme.secondaryContainer, scheme.onSecondaryContainer, Icons.Rounded.AccountTree)
    }
    Surface(shape = MaterialTheme.shapes.extraLarge, color = scheme.surfaceContainer, modifier = modifier) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(shape = CircleShape, color = markColor, contentColor = markInk, modifier = Modifier.size(40.dp)) {
                    Box(contentAlignment = Alignment.Center) { Icon(icon, null, modifier = Modifier.size(22.dp)) }
                }
                Spacer(Modifier.width(12.dp))
                Text(panel.headline, style = MaterialTheme.typography.titleMediumEmphasized, modifier = Modifier.weight(1f))
            }
            panel.reason?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
            when (panel.kind) {
                BlockedKind.NeedsYou -> NeedsYouActions(acting, onResume)
                BlockedKind.Failed -> FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    panel.actions.forEach { action ->
                        when (action) {
                            BlockedAction.Retry -> Button(onClick = onRetry, enabled = !acting, shape = CircleShape, modifier = Modifier.heightIn(min = 48.dp)) {
                                ButtonContent(Icons.Rounded.Refresh, "Retry", acting)
                            }
                            BlockedAction.RetryOnOpus -> FilledTonalButton(onClick = onRetryOnOpus, enabled = !acting, shape = CircleShape, modifier = Modifier.heightIn(min = 48.dp)) {
                                ButtonContent(Icons.Rounded.AutoAwesome, BlockedAction.RetryOnOpus.label, false)
                            }
                            BlockedAction.Close -> OutlinedButton(
                                onClick = onClose,
                                enabled = !acting,
                                shape = CircleShape,
                                modifier = Modifier.heightIn(min = 48.dp),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = LocalContentColor.current),
                            ) { ButtonContent(Icons.Rounded.Archive, "Close card", false) }
                            BlockedAction.Resume -> Unit
                        }
                    }
                }
                BlockedKind.Waiting -> {
                    Column {
                        panel.waitingOn.forEach { parent ->
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .clickable(role = Role.Button, onClickLabel = "Open card") { onOpenCard(parent) },
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(parent.title, style = MaterialTheme.typography.bodyLarge, color = scheme.primary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    Text("${parent.id} · ${statusLabel(parent.status)}", style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
                                }
                                Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, tint = scheme.primary, modifier = Modifier.size(20.dp))
                            }
                        }
                    }
                    Text("It resumes by itself when that work is done.", style = MaterialTheme.typography.labelLarge, color = scheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun NeedsYouActions(acting: Boolean, onResume: (String) -> Unit) {
    var note by rememberSaveable { mutableStateOf("") }
    HermesTextField(
        note,
        { note = it },
        label = { Text("Note for the worker (optional)") },
        modifier = Modifier.fillMaxWidth(),
        maxLines = 6,
        enabled = !acting,
        shape = MaterialTheme.shapes.extraLarge,
    )
    Button(onClick = { onResume(note) }, enabled = !acting, shape = CircleShape, modifier = Modifier.heightIn(min = 48.dp)) {
        ButtonContent(Icons.Rounded.PlayArrow, resumeLabel(note), acting)
    }
}

@Composable
private fun ButtonContent(icon: ImageVector, label: String, busy: Boolean) {
    if (busy) LoadingIndicator(Modifier.size(18.dp)) else Icon(icon, null, modifier = Modifier.size(18.dp))
    Spacer(Modifier.width(6.dp))
    Text(label)
}
