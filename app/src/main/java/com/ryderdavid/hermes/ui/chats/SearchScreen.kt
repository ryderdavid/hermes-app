package com.ryderdavid.hermes.ui.chats

import com.ryderdavid.hermes.ui.components.belowHeader
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SearchBarDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopSearchBar
import androidx.compose.material3.rememberSearchBarState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.NavKey
import com.ryderdavid.hermes.core.model.Session
import com.ryderdavid.hermes.core.network.friendlyMessage
import com.ryderdavid.hermes.data.workspace.Workspace
import com.ryderdavid.hermes.ui.components.HermesScaffold
import com.ryderdavid.hermes.ui.components.LoadContent
import com.ryderdavid.hermes.ui.components.LoadViewModel
import com.ryderdavid.hermes.ui.components.LoadingState
import com.ryderdavid.hermes.ui.components.MessageState
import com.ryderdavid.hermes.ui.components.segmentShape
import com.ryderdavid.hermes.ui.navigation.ChatRoute
import com.ryderdavid.hermes.ui.util.LocalWorkspace
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch

data class SearchState(val query: String = "", val loading: Boolean = false, val results: List<Session> = emptyList(), val error: String? = null)

/** Full-text search on the dashboard, falling back to a title filter on the gateway. */
class SearchViewModel(private val workspace: Workspace) : ViewModel() {
    private val _state = MutableStateFlow(SearchState())
    val state: StateFlow<SearchState> = _state.asStateFlow()
    private var job: Job? = null

    fun search(query: String) {
        job?.cancel()
        if (query.isBlank()) {
            _state.value = SearchState()
            return
        }
        _state.value = _state.value.copy(query = query, loading = true, error = null)
        job = viewModelScope.launch {
            delay(300)
            val results = try {
                workspace.dashboard.search(query).map { hit ->
                    Session(hit.sessionId, hit.title, null, null, 0, hit.snippet, hit.startedAt, null, hit.startedAt, false, false, null)
                }.distinctBy { it.id }
            } catch (_: Throwable) {
                try {
                    workspace.api.sessions(limit = 50, title = query).sessions
                } catch (e: Throwable) {
                    _state.value = _state.value.copy(loading = false, error = e.friendlyMessage())
                    return@launch
                }
            }
            _state.value = SearchState(query, false, results)
        }
    }
}

@Composable
fun SearchScreen(onNavigate: (NavKey) -> Unit, onBack: () -> Unit) {
    val workspace = LocalWorkspace.current
    val vm = viewModel { SearchViewModel(workspace) }
    val state by vm.state.collectAsStateWithLifecycle()
    val field = rememberTextFieldState()
    val searchBar = rememberSearchBarState()
    LaunchedEffect(field) { snapshotFlow { field.text.toString() }.collect(vm::search) }

    Scaffold(
        topBar = {
            TopSearchBar(
                state = searchBar,
                inputField = {
                    SearchBarDefaults.InputField(
                        textFieldState = field,
                        searchBarState = searchBar,
                        onSearch = vm::search,
                        placeholder = { Text("Search chats") },
                        leadingIcon = {
                            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
                        },
                    )
                },
            )
        },
        // Results run to the bottom of the window and fade behind the system navigation area.
        contentWindowInsets = androidx.compose.foundation.layout.WindowInsets.safeDrawing.only(
            androidx.compose.foundation.layout.WindowInsetsSides.Horizontal + androidx.compose.foundation.layout.WindowInsetsSides.Top,
        ),
    ) { padding ->
        val navBottom = androidx.compose.foundation.layout.WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(padding)) {
            when {
                state.loading && state.results.isEmpty() -> LoadingState()
                state.error != null -> MessageState(Icons.Rounded.SearchOff, "Search failed", body = state.error, isError = true)
                state.query.isBlank() -> MessageState(Icons.Rounded.Search, "Search your chats", body = "Find words from any message, or a chat's title.")
                state.results.isEmpty() -> MessageState(Icons.Rounded.SearchOff, "Nothing found", body = "No chats match “${state.query}”.")
                else -> LazyColumn(contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = navBottom + com.ryderdavid.hermes.ui.components.ListEndGap)) {
                    itemsIndexed(state.results, key = { _, s -> s.id }) { i, s ->
                        SessionRow(s, segmentShape(i, state.results.size), { onNavigate(ChatRoute(sessionId = it.id)) }, null, null, Modifier.padding(bottom = 2.dp))
                    }
                }
            }
        }
        com.ryderdavid.hermes.ui.components.BottomFade(solid = navBottom, modifier = Modifier.align(Alignment.BottomCenter))
        }
    }
}

class ArchivedViewModel(private val workspace: Workspace) : LoadViewModel<List<Session>>({ workspace.dashboard.archivedSessions() }) {
    fun restore(s: Session) = mutate { workspace.api.setArchived(s.id, false) }
}

@Composable
fun ArchivedScreen(onNavigate: (NavKey) -> Unit, onBack: () -> Unit) {
    val workspace = LocalWorkspace.current
    val vm = viewModel { ArchivedViewModel(workspace) }
    val state by vm.state.collectAsStateWithLifecycle()
    HermesScaffold(title = "Archived chats", onBack = onBack) { padding ->
        LoadContent(state, vm::refresh, Modifier.padding(padding)) { sessions ->
            if (sessions.isEmpty()) {
                MessageState(Icons.Rounded.Inventory2, "Nothing archived", body = "Chats you or the server archive show up here.")
            } else {
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, top = 0.dp, end = 16.dp).belowHeader()) {
                    sessionGroups(sessions, onOpen = { onNavigate(ChatRoute(sessionId = it.id)) }, onRestore = vm::restore)
                }
            }
        }
    }
}
