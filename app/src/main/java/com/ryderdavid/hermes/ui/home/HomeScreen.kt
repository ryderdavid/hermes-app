package com.ryderdavid.hermes.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.HelpOutline
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.NavKey
import com.ryderdavid.hermes.core.model.PendingRequest
import com.ryderdavid.hermes.core.model.Session
import com.ryderdavid.hermes.core.network.SocketState
import com.ryderdavid.hermes.data.workspace.Workspace
import com.ryderdavid.hermes.ui.components.FluentIcons
import com.ryderdavid.hermes.ui.components.GroupRow
import com.ryderdavid.hermes.ui.components.HermesExtendedFab
import com.ryderdavid.hermes.ui.components.HermesScaffold
import com.ryderdavid.hermes.ui.components.ListGroup
import com.ryderdavid.hermes.ui.components.LoadContent
import com.ryderdavid.hermes.ui.components.LoadViewModel
import com.ryderdavid.hermes.ui.components.TooltipIconButton
import com.ryderdavid.hermes.ui.navigation.ChatRoute
import com.ryderdavid.hermes.ui.navigation.SearchRoute
import com.ryderdavid.hermes.ui.shell.LocalCompactFloatingNav
import com.ryderdavid.hermes.ui.shell.ServerMenuButton
import com.ryderdavid.hermes.ui.util.LocalWorkspace
import com.ryderdavid.hermes.ui.util.relativeTime

class HomeViewModel(workspace: Workspace) : LoadViewModel<List<Session>>({ workspace.api.sessions(limit = 12).sessions })

/**
 * Home is an attention digest: what needs the person, what is running, and
 * where to pick up. The FAB starts a new chat.
 */
@Composable
fun HomeScreen(onNavigate: (NavKey) -> Unit) {
    val workspace = LocalWorkspace.current
    val vm = viewModel(key = "home-${workspace.connection.id}") { HomeViewModel(workspace) }
    val state by vm.state.collectAsStateWithLifecycle()
    val attention by workspace.attention.collectAsStateWithLifecycle()
    val running by workspace.runningChats.collectAsStateWithLifecycle()
    val socket by workspace.socketState.collectAsStateWithLifecycle()
    // Refresh when the last running turn finishes, so the digest shows its result.
    var hadRunning by remember { mutableStateOf(false) }
    LaunchedEffect(running.isEmpty()) {
        if (running.isEmpty() && hadRunning) vm.refresh()
        hadRunning = running.isNotEmpty()
    }

    val compactFloatingNav = LocalCompactFloatingNav.current
    HermesScaffold(
        title = greeting(),
        subtitle = workspace.connection.label,
        enterAlways = true,
        actions = {
            if (!compactFloatingNav) {
                TooltipIconButton(FluentIcons.Search, "Search chats", { onNavigate(SearchRoute) })
            }
            ServerMenuButton(onNavigate)
        },
        floatingActionButton = {
            if (!compactFloatingNav) {
                HermesExtendedFab("New chat", FluentIcons.ChatAddFilled, { onNavigate(ChatRoute()) })
            }
        },
    ) { padding ->
        LoadContent(state, vm::refresh, Modifier.padding(padding)) { sessions ->
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 104.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                if (socket == SocketState.Failed || socket == SocketState.Reconnecting) {
                    item(key = "offline") { OfflineCard(workspace.socket?.lastError) }
                }
                if (attention.isNotEmpty()) {
                    item(key = "attention") {
                        ListGroup(title = "Needs you") {
                            attention.forEach { a ->
                                item {
                                    val (icon, text) = when (val r = a.request) {
                                        is PendingRequest.Approval -> FluentIcons.Shield to "Approve: ${r.command}"
                                        is PendingRequest.Clarify -> Icons.Rounded.HelpOutline to (r.questions.firstOrNull()?.text ?: "A question")
                                        is PendingRequest.Secret -> Icons.Rounded.Key to r.prompt
                                        is PendingRequest.Scope -> Icons.Rounded.FolderOpen to r.summary
                                    }
                                    GroupRow(
                                        headline = a.title ?: "Chat",
                                        supporting = text,
                                        icon = icon,
                                        onClick = { onNavigate(ChatRoute(sessionId = a.sessionId, chatKey = a.chatKey)) },
                                    )
                                }
                            }
                        }
                    }
                }
                val runningChats = running.mapNotNull { workspace.chatByKey(it) }
                if (runningChats.isNotEmpty()) {
                    item(key = "running") {
                        ListGroup(title = "Running") {
                            runningChats.forEach { c ->
                                item {
                                    val s by c.state.collectAsStateWithLifecycle()
                                    GroupRow(
                                        headline = s.title ?: "New chat",
                                        supporting = s.status ?: "Working…",
                                        trailing = { LoadingIndicator(Modifier.size(28.dp)) },
                                        onClick = { onNavigate(ChatRoute(sessionId = s.sessionId, chatKey = c.key)) },
                                    )
                                }
                            }
                        }
                    }
                }
                if (sessions.isEmpty() && attention.isEmpty()) {
                    item(key = "empty") { WelcomeCard { onNavigate(ChatRoute()) } }
                } else {
                    item(key = "recent") {
                        ListGroup(title = "Pick up where you left off") {
                            sessions.take(8).forEach { s ->
                                item {
                                    GroupRow(
                                        headline = s.displayTitle,
                                        supporting = listOfNotNull(relativeTime(s.sortTime), s.model).joinToString(" · "),
                                        icon = FluentIcons.ChatRegular,
                                        onClick = { onNavigate(ChatRoute(sessionId = s.id)) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun greeting(): String {
    val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
    return when (hour) {
        in 5..11 -> "Good morning"
        in 12..17 -> "Good afternoon"
        else -> "Good evening"
    }
}

@Composable
private fun OfflineCard(error: String?) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer), shape = MaterialTheme.shapes.extraLarge) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.WifiOff, null, tint = MaterialTheme.colorScheme.onErrorContainer)
            Spacer(Modifier.size(12.dp))
            Column {
                Text("Reconnecting to the gateway", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onErrorContainer)
                if (error != null) Text(error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun WelcomeCard(onStart: () -> Unit) {
    Surface(
        onClick = onStart,
        color = MaterialTheme.colorScheme.primaryContainer,
        shape = MaterialTheme.shapes.extraLarge,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(24.dp)) {
            Text("Start your first chat", style = MaterialTheme.typography.headlineSmallEmphasized, color = MaterialTheme.colorScheme.onPrimaryContainer)
            Spacer(Modifier.size(8.dp))
            Text(
                "Ask Hermes to research, write code, run commands or check on your machines.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
    }
}
