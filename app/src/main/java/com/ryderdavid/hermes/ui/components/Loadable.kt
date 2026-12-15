package com.ryderdavid.hermes.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ryderdavid.hermes.core.network.friendlyMessage
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Data loaded from the server, with the last good value kept through refreshes and failures. */
data class Load<T>(
    val data: T? = null,
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    val error: String? = null,
)

/** A screen model that loads one thing and can refresh it. */
open class LoadViewModel<T>(private val loader: suspend () -> T) : ViewModel() {
    private val _state = MutableStateFlow(Load<T>())
    val state: StateFlow<Load<T>> = _state.asStateFlow()
    private var job: Job? = null

    init {
        load(initial = true)
    }

    fun refresh() = load(initial = false)

    private fun load(initial: Boolean) {
        job?.cancel()
        // With nothing to show yet, any load (even a refresh) is the first load.
        _state.update { it.copy(loading = it.data == null, refreshing = !initial && it.data != null, error = null) }
        job = viewModelScope.launch {
            try {
                val data = loader()
                _state.value = Load(data, loading = false, refreshing = false)
            } catch (e: Throwable) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                _state.update { it.copy(loading = false, refreshing = false, error = e.friendlyMessage()) }
            }
        }
    }

    /** Runs a change, then refreshes; failures land in the error field. */
    fun mutate(block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
                load(initial = false)
            } catch (e: Throwable) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                _state.update { it.copy(error = e.friendlyMessage()) }
            }
        }
    }

    fun clearError() = _state.update { it.copy(error = null) }
}

/** Loading → error → content, with pull to refresh using the expressive loading indicator. */
@Composable
fun <T> LoadContent(
    state: Load<T>,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable (T) -> Unit,
) {
    val data = state.data
    when {
        data == null && (state.loading || state.error == null) -> LoadingState(modifier.belowHeader())
        data == null -> MessageState(
            icon = Icons.Rounded.CloudOff,
            title = "Couldn't load",
            body = state.error,
            actionLabel = "Try again",
            onAction = onRefresh,
            isError = true,
            modifier = modifier.belowHeader(),
        )
        else -> {
            val pull = rememberPullToRefreshState()
            PullToRefreshBox(
                isRefreshing = state.refreshing,
                onRefresh = onRefresh,
                state = pull,
                modifier = modifier.fillMaxSize(),
                indicator = { HeaderRefreshIndicator(pull, state.refreshing) },
            ) { content(data) }
        }
    }
}

/**
 * The expressive pull-to-refresh indicator for a [PullToRefreshBox] whose content runs under
 * the floating header: its slot starts at [LocalHeaderInset], so it slides out from under the
 * header and rests fully below the top-edge fade ([headerFadeBottom]). With no floating header
 * the inset is 0 and it sits at the top of the box, as before. A box that already starts below
 * the header (the full project board) keeps the plain indicator so the offset is not doubled.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BoxScope.HeaderRefreshIndicator(state: PullToRefreshState, isRefreshing: Boolean) {
    Box(Modifier.align(Alignment.TopCenter).padding(top = LocalHeaderInset.current)) {
        PullToRefreshDefaults.LoadingIndicator(
            state = state,
            isRefreshing = isRefreshing,
            modifier = Modifier.testTag(RefreshIndicatorTag),
        )
    }
}

/** Test tag on the pull-to-refresh loading indicator. */
const val RefreshIndicatorTag = "refresh-indicator"
