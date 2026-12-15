package com.ryderdavid.hermes.ui.boards

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SubdirectoryArrowRight
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ryderdavid.hermes.data.kanban.BeadBucket
import com.ryderdavid.hermes.data.kanban.BeadDagPlanner
import com.ryderdavid.hermes.data.kanban.ProjectBead
import com.ryderdavid.hermes.ui.theme.LocalHermesColors

/** Priority badge (P0..P4) using M3 tonal roles. */
@Composable
fun PriorityBadge(priority: Int, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val hermes = LocalHermesColors.current
    val (container, content) = when (priority) {
        0 -> scheme.errorContainer to scheme.onErrorContainer
        1 -> hermes.warningContainer to hermes.onWarningContainer
        2 -> scheme.primaryContainer to scheme.onPrimaryContainer
        else -> scheme.surfaceContainerHighest to scheme.onSurfaceVariant
    }
    Surface(
        shape = CircleShape,
        color = container,
        contentColor = content,
        modifier = modifier.semantics { contentDescription = "Priority P$priority" },
    ) {
        Text(
            "P$priority",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

/** OpenSpec badge shown when a bead is linked to an OpenSpec change. */
@Composable
fun OpenSpecBadge(changeName: String, modifier: Modifier = Modifier) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.tertiaryContainer,
        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
        modifier = modifier.semantics { contentDescription = "OpenSpec $changeName" },
    ) {
        Row(
            Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.Description, null, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(4.dp))
            Text(
                "OpenSpec · $changeName",
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Tappable Bead Detail Sheet:
 * - Back arrow when navigated into a child/dependency bead
 * - Description, topological build order, clickable dependencies/children, comments, OpenSpec badge
 * - Pinned footer with "Work in chat" and "Hand to a worker" actions
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun BeadDetailSheet(
    beadStack: List<String>,
    allBeads: List<ProjectBead>,
    loadDetail: suspend (String) -> ProjectBead?,
    submittingBeadId: String?,
    onNavigateBead: (String) -> Unit,
    onBackBead: () -> Unit,
    onDismiss: () -> Unit,
    onWorkInChat: (ProjectBead) -> Unit,
    onRunInKanban: (ProjectBead) -> Unit,
    openingChatBeadId: String? = null,
) {
    val currentId = beadStack.lastOrNull() ?: return
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val byId = remember(allBeads) { allBeads.associateBy { it.id } }
    val baseBead = byId[currentId] ?: ProjectBead(id = currentId, title = currentId)
    var detailed by remember(currentId) { mutableStateOf<ProjectBead?>(null) }

    LaunchedEffect(currentId) {
        detailed = loadDetail(currentId)
    }

    val bead = remember(baseBead, detailed) {
        val d = detailed ?: return@remember baseBead
        baseBead.copy(
            title = d.title.ifBlank { baseBead.title },
            status = d.status.ifBlank { baseBead.status },
            priority = d.priority,
            description = d.description ?: baseBead.description,
            assignee = d.assignee ?: baseBead.assignee,
            closeReason = d.closeReason ?: baseBead.closeReason,
            dependencies = if (d.dependencies.isNotEmpty()) d.dependencies else baseBead.dependencies,
            children = if (d.children.isNotEmpty()) d.children else baseBead.children,
            comments = if (d.comments.isNotEmpty()) d.comments else baseBead.comments,
            openspecChange = d.openspecChange ?: baseBead.openspecChange,
            linkedTaskId = d.linkedTaskId ?: baseBead.linkedTaskId,
        )
    }

    val mergedBeads = remember(allBeads, bead) {
        if (allBeads.any { it.id == bead.id }) {
            allBeads.map { if (it.id == bead.id) bead else it }
        } else {
            allBeads + bead
        }
    }
    val dagPlan = remember(bead.id, mergedBeads) { BeadDagPlanner.plan(bead.id, mergedBeads) }
    val isSubmitting = submittingBeadId == bead.id

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding(),
        ) {
            // Header row with optional Back arrow, Bead ID, Priority, OpenSpec, and Close button
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (beadStack.size > 1) {
                    IconButton(onClick = onBackBead) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Previous bead")
                    }
                }
                Text(
                    bead.id,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                PriorityBadge(bead.priority)
                Spacer(Modifier.width(8.dp))
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close")
                }
            }

            // Scrollable detail body
            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .heightIn(max = 520.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(bead.title, style = MaterialTheme.typography.titleLarge)

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    BeadChip(bead.id, bead.state, bead.status)
                    bead.openspecChange?.let { OpenSpecBadge(it) }
                }

                // Description
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        "Description",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        bead.description?.takeIf { it.isNotBlank() } ?: "No description provided.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (bead.description.isNullOrBlank()) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                    )
                }

                // Build order (topological DAG)
                if (dagPlan.ordered.size > 1) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Rounded.AccountTree,
                                null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                "Build order (${dagPlan.ordered.size} tasks)",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        dagPlan.ordered.forEachIndexed { index, step ->
                            val isCurrent = step.id == bead.id
                            Surface(
                                onClick = { if (!isCurrent) onNavigateBead(step.id) },
                                enabled = !isCurrent,
                                shape = MaterialTheme.shapes.medium,
                                color = if (isCurrent) {
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerLow
                                },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        "${index + 1}.",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.width(24.dp),
                                    )
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            step.title,
                                            style = MaterialTheme.typography.bodyMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            step.id,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    PriorityBadge(step.priority)
                                }
                            }
                        }
                    }
                }

                // Clickable dependencies & children
                if (bead.dependencies.isNotEmpty()) {
                    RelatedBeadsList(
                        heading = "Dependencies (${bead.dependencies.size})",
                        ids = bead.dependencies,
                        byId = byId,
                        onSelect = onNavigateBead,
                    )
                }
                if (bead.children.isNotEmpty()) {
                    RelatedBeadsList(
                        heading = "Children (${bead.children.size})",
                        ids = bead.children,
                        byId = byId,
                        onSelect = onNavigateBead,
                    )
                }

                // Comments
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Comments (${bead.comments.size})",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (bead.comments.isEmpty()) {
                        Text(
                            "No comments yet.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        bead.comments.forEach { comment ->
                            Surface(
                                shape = MaterialTheme.shapes.medium,
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    val meta = listOfNotNull(comment.author, comment.createdAt).joinToString(" · ")
                                    if (meta.isNotBlank()) {
                                        Text(
                                            meta,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Text(comment.text, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(4.dp))
            }

            HorizontalDivider()

            // Pinned action bar: Work in chat + Hand to a worker
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val openingChat = openingChatBeadId != null && openingChatBeadId == bead.id
                FilledTonalButton(
                    onClick = { if (openingChatBeadId == null) onWorkInChat(bead) },
                    modifier = Modifier.weight(1f),
                ) {
                    if (openingChat) {
                        Box(Modifier.size(18.dp), contentAlignment = Alignment.Center) {
                            LoadingIndicator(Modifier.size(18.dp))
                        }
                    } else {
                        Icon(Icons.AutoMirrored.Rounded.Chat, null, modifier = Modifier.size(18.dp))
                    }
                    Spacer(Modifier.width(8.dp))
                    Text("Work in chat", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Button(
                    onClick = { onRunInKanban(bead) },
                    enabled = !isSubmitting && bead.bucket != BeadBucket.Closed,
                    modifier = Modifier.weight(1f),
                ) {
                    if (isSubmitting) {
                        Box(Modifier.size(18.dp), contentAlignment = Alignment.Center) {
                            LoadingIndicator(Modifier.size(18.dp), color = MaterialTheme.colorScheme.onPrimary)
                        }
                    } else {
                        Icon(Icons.Rounded.PlayArrow, null, modifier = Modifier.size(18.dp))
                    }
                    Spacer(Modifier.width(6.dp))
                    val label = if (dagPlan.ordered.size > 1) {
                        "Hand to a worker (${dagPlan.ordered.size})"
                    } else {
                        "Hand to a worker"
                    }
                    Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun RelatedBeadsList(
    heading: String,
    ids: List<String>,
    byId: Map<String, ProjectBead>,
    onSelect: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            heading,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        ids.forEach { relId ->
            val rel = byId[relId]
            Surface(
                onClick = { onSelect(relId) },
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Rounded.SubdirectoryArrowRight,
                        null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            rel?.title ?: relId,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            relId,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    rel?.let { PriorityBadge(it.priority) }
                }
            }
        }
    }
}
