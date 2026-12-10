package com.ryderdavid.hermes.ui.boards

import com.ryderdavid.hermes.ui.components.belowHeader
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Timeline
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.NavKey
import com.ryderdavid.hermes.data.boards.BeadDetail
import com.ryderdavid.hermes.data.boards.BeadLink
import com.ryderdavid.hermes.data.boards.CardJourney
import com.ryderdavid.hermes.data.boards.LiveCard
import com.ryderdavid.hermes.data.boards.ProjectBoardClient
import com.ryderdavid.hermes.data.workspace.Workspace
import com.ryderdavid.hermes.ui.chat.MarkdownText
import com.ryderdavid.hermes.ui.components.GroupRow
import com.ryderdavid.hermes.ui.components.HermesScaffold
import com.ryderdavid.hermes.ui.components.ListGroup
import com.ryderdavid.hermes.ui.components.LoadContent
import com.ryderdavid.hermes.ui.components.LoadViewModel
import com.ryderdavid.hermes.ui.components.ReadableWidth
import com.ryderdavid.hermes.ui.components.TooltipIconButton
import com.ryderdavid.hermes.ui.navigation.ProjectExecutionRoute
import com.ryderdavid.hermes.ui.navigation.ProjectIssueRoute
import com.ryderdavid.hermes.ui.theme.LocalHermesColors
import com.ryderdavid.hermes.ui.util.LocalWorkspace
import kotlinx.coroutines.launch

/** One issue in full, with its live card and (while an epic run works it) the card's evidence. */
data class IssueData(val detail: BeadDetail, val card: LiveCard?, val epicTitle: String?, val journey: CardJourney?)

class ProjectIssueViewModel(workspace: Workspace, projectId: String, issueId: String) : LoadViewModel<IssueData>({
    val socket = workspace.socket ?: throw IllegalStateException("Project boards need the Hermes desktop gateway.")
    val client = ProjectBoardClient(socket)
    val detail = client.issue(projectId, issueId)
    val live = runCatching { client.live(projectId) }.getOrNull()
    val card = live?.cards?.get(issueId)
    val run = card?.let { c -> live.runs.firstOrNull { it.runId == c.runId } }
    val epicTitle = run?.let { r -> runCatching { client.issue(projectId, r.epicId).row.title }.getOrNull() ?: r.epicId }
    val journey = card?.let { runCatching { client.card(projectId, it.runId, issueId) }.getOrNull() }
    IssueData(detail, card, epicTitle, journey)
})

private fun norm(s: String) = s.lowercase().replace(Regex("[^a-z0-9]+"), " ").trim()

@Composable
fun ProjectIssueScreen(route: ProjectIssueRoute, onNavigate: (NavKey) -> Unit, onBack: () -> Unit) {
    val workspace = LocalWorkspace.current
    val vm = viewModel(key = "issue-${route.projectId}-${route.issueId}") { ProjectIssueViewModel(workspace, route.projectId, route.issueId) }
    val state by vm.state.collectAsStateWithLifecycle()
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { androidx.compose.material3.SnackbarHostState() }
    HermesScaffold(
        title = state.data?.detail?.row?.title ?: route.title ?: route.issueId,
        subtitle = route.issueId,
        onBack = onBack,
        snackbarHostState = snackbar,
        actions = {
            TooltipIconButton(Icons.Rounded.ContentCopy, "Copy issue ID", {
                scope.launch {
                    clipboard.setClipEntry(ClipEntry(android.content.ClipData.newPlainText("Issue ID", route.issueId)))
                    snackbar.showSnackbar("Issue ID copied")
                }
            })
        },
    ) { padding ->
        LoadContent(state, onRefresh = vm::refresh, modifier = Modifier.padding(padding)) { data ->
            IssueBody(data, route.projectId, onNavigate)
        }
    }
}

@Composable
private fun IssueBody(data: IssueData, projectId: String, onNavigate: (NavKey) -> Unit) {
    val detail = data.detail
    val row = detail.row
    val open: (BeadLink) -> Unit = { onNavigate(ProjectIssueRoute(projectId, it.id, it.title)) }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp).belowHeader(),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val m = Modifier.widthIn(max = ReadableWidth.dp).fillMaxWidth()
        item(key = "id") {
            Row(m, verticalAlignment = Alignment.CenterVertically) {
                Icon(typeIcon(row.issueType), null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("${issueIdLine(row)} · ${columnLabel(row.column)}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        val card = data.card
        if (card != null) {
            item(key = "now") {
                Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer, modifier = m) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Now · ${data.epicTitle ?: card.runId}", style = MaterialTheme.typography.titleSmall)
                        PhaseChip(card)
                        card.detail?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                        card.route?.let { Text("${it.provider} · ${it.model}", style = MaterialTheme.typography.labelMedium) }
                        FilledTonalButton(onClick = { onNavigate(ProjectExecutionRoute(projectId, card.runId, row.id, row.title)) }) {
                            Icon(Icons.Rounded.Timeline, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Open execution")
                        }
                    }
                }
            }
        }
        if (detail.acceptanceItems.isNotEmpty()) item(key = "acceptance") { Acceptance(detail.acceptanceItems, data.journey, m) }
        detail.description?.let { item(key = "description") { Folded("Description", it, m) } }
        detail.design?.let { item(key = "design") { Folded("Design", it, m) } }
        detail.notes?.let { item(key = "notes") { Folded("Notes", it, m) } }
        if (detail.waitingOnIssues.isNotEmpty()) item(key = "waiting") { Links("Waiting on", Icons.Rounded.HourglassTop, detail.waitingOnIssues, open, m) }
        if (detail.unlocksIssues.isNotEmpty()) item(key = "unlocks") { Links("Unlocks", Icons.Rounded.LockOpen, detail.unlocksIssues, open, m) }
        detail.parent?.let { parent -> item(key = "parent") { Links("Part of", typeIcon("epic"), listOf(parent), open, m) } }
        item(key = "details") {
            ListGroup(m, title = "Details") {
                item { GroupRow("Assignee", supporting = row.assignee ?: "Unassigned", icon = Icons.Rounded.Person) }
                detail.createdAt?.let { created -> item { GroupRow("Created", supporting = created, icon = Icons.Rounded.CalendarToday) } }
                item { GroupRow("Comments", supporting = "${detail.commentCount}", icon = Icons.Rounded.ChatBubbleOutline) }
                if (row.labels.isNotEmpty()) item { GroupRow("Labels", supporting = row.labels.joinToString(", "), icon = typeIcon(null)) }
                detail.closeReason?.let { reason -> item { GroupRow("Closed: $reason", icon = Icons.Rounded.CheckCircle) } }
            }
        }
    }
}

@Composable
private fun Acceptance(items: List<String>, journey: CardJourney?, modifier: Modifier) {
    val evidence = journey?.evidence.orEmpty().associate { norm(it.criterion) to it.evidence }
    val probes = journey?.probes.orEmpty().associate { norm(it.first) to it.second }
    val met = items.count { norm(it) in evidence }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(Modifier.padding(start = 16.dp, bottom = 8.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Acceptance", style = MaterialTheme.typography.labelLargeEmphasized, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
            if (journey != null) Text("$met of ${items.size} shown met", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(end = 16.dp))
        }
        items.forEachIndexed { i, item ->
            val proof = evidence[norm(item)]
            val probe = probes[norm(item)]
            val supporting = if (journey == null) {
                null
            } else {
                listOfNotNull(
                    if (proof != null) "Handoff evidence · $proof" else "No evidence yet",
                    when (probe) {
                        true -> "Verified by Hermes's check"
                        false -> "Hermes's check failed"
                        null -> null
                    },
                ).joinToString("\n")
            }
            Surface(shape = com.ryderdavid.hermes.ui.components.segmentShape(i, items.size), color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.Top) {
                    Icon(
                        if (proof != null) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                        contentDescription = if (proof != null) "Met" else "Not met yet",
                        tint = if (probe == false) MaterialTheme.colorScheme.error else if (proof != null) LocalHermesColors.current.success else MaterialTheme.colorScheme.outline,
                        modifier = Modifier.size(22.dp),
                    )
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(item, style = MaterialTheme.typography.bodyLarge)
                        if (supporting != null) Text(supporting, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun Folded(title: String, text: String, modifier: Modifier) {
    var expanded by rememberSaveable(title) { mutableStateOf(false) }
    val long = text.length > 400 || text.lines().size > 8
    Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = modifier) {
        Column(Modifier.padding(16.dp).animateContentSize()) {
            Text(title, style = MaterialTheme.typography.labelLargeEmphasized, color = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.size(8.dp))
            if (!long || expanded) {
                MarkdownText(text)
            } else {
                Text(text, style = MaterialTheme.typography.bodyMedium, maxLines = 6, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            }
            if (long) {
                TextButton(onClick = { expanded = !expanded }, modifier = Modifier.align(Alignment.End)) { Text(if (expanded) "Show less" else "Show more") }
            }
        }
    }
}

@Composable
private fun Links(title: String, icon: androidx.compose.ui.graphics.vector.ImageVector, links: List<BeadLink>, onOpen: (BeadLink) -> Unit, modifier: Modifier) {
    ListGroup(modifier, title = title) {
        links.forEach { link ->
            item {
                GroupRow(
                    link.title ?: link.id,
                    supporting = listOfNotNull(link.id, link.status).joinToString(" · "),
                    icon = icon,
                    trailing = { Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
                    onClick = { onOpen(link) },
                )
            }
        }
    }
}
