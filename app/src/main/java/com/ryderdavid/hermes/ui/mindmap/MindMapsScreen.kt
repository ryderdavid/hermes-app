package com.ryderdavid.hermes.ui.mindmap

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.Add
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import com.ryderdavid.hermes.data.mindmap.MindMapChanges
import com.ryderdavid.hermes.data.mindmap.MindMapInfo
import com.ryderdavid.hermes.data.mindmap.uniqueMindMapName
import com.ryderdavid.hermes.ui.components.GroupRow
import com.ryderdavid.hermes.ui.components.HermesExtendedFab
import com.ryderdavid.hermes.ui.components.HermesScaffold
import com.ryderdavid.hermes.ui.components.ListGroup
import com.ryderdavid.hermes.ui.components.LoadingState
import com.ryderdavid.hermes.ui.components.MessageState
import com.ryderdavid.hermes.ui.components.ReadableWidth
import com.ryderdavid.hermes.ui.components.belowHeader
import com.ryderdavid.hermes.ui.navigation.MindMapRoute
import com.ryderdavid.hermes.ui.util.LocalAppContainer
import com.ryderdavid.hermes.ui.util.relativeTime
import kotlinx.coroutines.launch

/** The list of mind maps: open one, or start a new one in a single tap. */
@Composable
fun MindMapsScreen(onNavigate: (NavKey) -> Unit, onBack: () -> Unit) {
    val store = LocalAppContainer.current.mindMaps
    val scope = rememberCoroutineScope()
    var maps by remember { mutableStateOf<List<MindMapInfo>?>(null) }

    LaunchedEffect(store) {
        maps = runCatching { store.list() }.getOrDefault(emptyList())
        MindMapChanges.events.collect { maps = runCatching { store.list() }.getOrDefault(emptyList()) }
    }

    val newMap: () -> Unit = {
        scope.launch {
            val taken = runCatching { store.list() }.getOrDefault(emptyList()).map { it.name }
            onNavigate(MindMapRoute(uniqueMindMapName(UntitledMap, taken)))
        }
    }

    val list = maps
    HermesScaffold(
        title = "Mind maps",
        subtitle = "Ideas as branches, kept as Markdown notes",
        onBack = onBack,
        floatingActionButton = { if (!list.isNullOrEmpty()) HermesExtendedFab("New map", Icons.Rounded.Add, newMap) },
    ) { padding ->
        when {
            list == null -> LoadingState(Modifier.padding(padding).belowHeader())
            list.isEmpty() -> MessageState(
                icon = Icons.Rounded.AccountTree,
                title = "No mind maps yet",
                body = "Start with one idea and branch out from it.",
                actionLabel = "New map",
                onAction = newMap,
                modifier = Modifier.padding(padding).belowHeader(),
            )
            else -> LazyColumn(
                Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp).belowHeader(),
                verticalArrangement = Arrangement.spacedBy(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                item(key = "maps") {
                    ListGroup(Modifier.widthIn(max = ReadableWidth.dp)) {
                        list.forEach { info ->
                            item {
                                val nodes = if (info.nodeCount == 1) "1 node" else "${info.nodeCount} nodes"
                                GroupRow(
                                    info.title,
                                    supporting = listOf(nodes, relativeTime(info.modified / 1000.0)).filter { it.isNotEmpty() }.joinToString(" · "),
                                    icon = Icons.Rounded.AccountTree,
                                    onClick = { onNavigate(MindMapRoute(info.name)) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
