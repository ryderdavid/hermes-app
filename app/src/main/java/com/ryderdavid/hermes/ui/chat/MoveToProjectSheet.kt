package com.ryderdavid.hermes.ui.chat

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FolderOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ryderdavid.hermes.core.model.Project
import com.ryderdavid.hermes.ui.theme.projectAccent

/** What the project sheet shows while and after it reads the projects. */
private sealed interface SheetProjects {
    data object Loading : SheetProjects
    data object Failed : SheetProjects
    data class Loaded(val projects: List<Project>) : SheetProjects
}

/**
 * "Move to project" (chat-no-project-move): the active projects and "No project", the chat's
 * current one checked. A pick ([onPick], null for no project) files the chat there; the agent's
 * working folder does not change.
 */
@OptIn(ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun MoveToProjectSheet(
    current: String?,
    load: suspend () -> List<Project>?,
    onPick: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    var projects by remember { mutableStateOf<SheetProjects>(SheetProjects.Loading) }
    LaunchedEffect(Unit) {
        projects = load()?.let { SheetProjects.Loaded(it) } ?: SheetProjects.Failed
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.navigationBarsPadding().padding(bottom = 16.dp).verticalScroll(rememberScrollState())) {
            Text("Move to project", style = MaterialTheme.typography.titleLargeEmphasized, modifier = Modifier.padding(horizontal = 24.dp))
            Text(
                "The chat shows under the project and its pill shows the folder and branch. Where the agent works in this chat doesn't change.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 4.dp, bottom = 12.dp),
            )
            when (val p = projects) {
                SheetProjects.Loading -> Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { LoadingIndicator() }
                SheetProjects.Failed -> Text(
                    "Couldn't read the projects.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
                )
                is SheetProjects.Loaded -> {
                    p.projects.forEach { project ->
                        ProjectRow(
                            name = project.name,
                            detail = project.primaryPath ?: project.description,
                            selected = project.id == current,
                            avatar = { ProjectSquare(project) },
                            onClick = { if (project.id != current) onPick(project.id) else onDismiss() },
                        )
                    }
                    ProjectRow(
                        name = "No project",
                        detail = "Lists under Home",
                        selected = current == null,
                        avatar = { IconSquare(Icons.Rounded.FolderOff) },
                        onClick = { if (current != null) onPick(null) else onDismiss() },
                    )
                }
            }
        }
    }
}

@Composable
private fun ProjectRow(name: String, detail: String?, selected: Boolean, avatar: @Composable () -> Unit, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        avatar()
        Spacer(Modifier.size(16.dp))
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!detail.isNullOrBlank()) {
                Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        RadioButton(selected = selected, onClick = null)
    }
}

/** The project's colour when it has one, else the theme's secondary container, with its initial. */
@Composable
private fun ProjectSquare(project: Project) {
    val accent = projectAccent(project.color)
    Surface(
        color = accent?.first ?: MaterialTheme.colorScheme.secondaryContainer,
        contentColor = accent?.second ?: MaterialTheme.colorScheme.onSecondaryContainer,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.size(40.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(project.name.take(1).uppercase(), style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
private fun IconSquare(icon: ImageVector) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHighest, shape = RoundedCornerShape(12.dp), modifier = Modifier.size(40.dp)) {
        Box(contentAlignment = Alignment.Center) { Icon(icon, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}
