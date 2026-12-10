package com.ryderdavid.hermes.ui.threads

import com.ryderdavid.hermes.ui.components.belowHeader
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ryderdavid.hermes.core.model.Role
import com.ryderdavid.hermes.core.model.TranscriptItem
import com.ryderdavid.hermes.core.network.friendlyMessage
import com.ryderdavid.hermes.data.threads.AgentThreadsController
import com.ryderdavid.hermes.data.threads.KanbanThread
import com.ryderdavid.hermes.data.threads.KanbanThreadStatus
import com.ryderdavid.hermes.data.threads.KanbanTranscriptSnapshot
import com.ryderdavid.hermes.data.workspace.Workspace
import com.ryderdavid.hermes.ui.chat.AssistantMessage
import com.ryderdavid.hermes.ui.components.HermesScaffold
import com.ryderdavid.hermes.ui.components.MessageState
import com.ryderdavid.hermes.ui.components.ReadableWidth
import com.ryderdavid.hermes.ui.navigation.KanbanThreadRoute
import com.ryderdavid.hermes.ui.util.LocalWorkspace
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** A chat-launched Kanban card and its worker's replies, read only, polled while the card runs. */
class KanbanThreadViewModel(workspace: Workspace, chatKey: String, private val cardKey: String) : ViewModel() {
    private val controller: AgentThreadsController? = workspace.threads.byChatKey(chatKey)

    val card: StateFlow<KanbanThread?> = (controller?.state?.map { s -> s.kanban.firstOrNull { it.key == cardKey } } ?: flowOf(null))
        .stateIn(viewModelScope, SharingStarted.Eagerly, controller?.kanbanThread(cardKey))

    private val _transcript = MutableStateFlow<KanbanTranscriptSnapshot?>(null)
    val transcript: StateFlow<KanbanTranscriptSnapshot?> = _transcript.asStateFlow()
    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    init {
        viewModelScope.launch {
            while (isActive) {
                val c = card.value
                if (c != null && controller != null) {
                    try {
                        _transcript.value = controller.kanbanTranscript(c, c.transcriptRun?.runId)
                        _error.value = null
                    } catch (e: Exception) {
                        if (e is kotlinx.coroutines.CancellationException) throw e
                        _error.value = e.friendlyMessage()
                    }
                }
                if (c != null && c.status == KanbanThreadStatus.Done) break
                delay(5_000)
            }
        }
    }
}

@Composable
fun KanbanThreadScreen(route: KanbanThreadRoute, onBack: () -> Unit) {
    val workspace = LocalWorkspace.current
    val vm = viewModel(key = "kanban-${route.chatKey}-${route.cardKey}") { KanbanThreadViewModel(workspace, route.chatKey, route.cardKey) }
    val card by vm.card.collectAsStateWithLifecycle()
    val transcript by vm.transcript.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    val c = card
    HermesScaffold(title = c?.title ?: "Kanban card", subtitle = c?.let { "Kanban · ${it.board}" }, onBack = onBack) { padding ->
        if (c == null) {
            MessageState(Icons.Rounded.Info, "Card not found", body = "This chat no longer lists the card.", modifier = Modifier.padding(padding))
            return@HermesScaffold
        }
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp).belowHeader(),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val m = Modifier.widthIn(max = ReadableWidth.dp).fillMaxWidth()
            item(key = "status") {
                Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainer, modifier = m) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            KanbanStateMark(c.status, size = 32.dp)
                            Spacer(Modifier.width(12.dp))
                            val runs = if (c.runsTotal > 1) " · ${c.runsTotal} runs" else ""
                            Text(kanbanStatusLabel(c.status) + runs, style = MaterialTheme.typography.titleMedium)
                        }
                        c.update?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        Text("Read-only here · no Steer or Stop", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.outline)
                    }
                }
            }
            val t = transcript
            when {
                t == null && error == null -> item(key = "loading") { Box(m.padding(24.dp), contentAlignment = Alignment.Center) { LoadingIndicator() } }
                t == null || !t.available -> item(key = "none") {
                    Row(m.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Info, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.width(8.dp))
                        Text(error ?: "No worker transcript for this card yet.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                else -> {
                    if (t.truncated) item(key = "truncated") { Text("Earlier replies are not shown.", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.outline, modifier = m) }
                    itemsIndexed(t.replies, key = { i, _ -> "reply-$i" }) { i, reply ->
                        AssistantMessage(TranscriptItem.Message("reply-$i", Role.Assistant, reply, streaming = t.running && i == t.replies.lastIndex), showReasoning = false, modifier = m)
                    }
                }
            }
        }
    }
}
