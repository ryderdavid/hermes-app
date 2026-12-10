package com.ryderdavid.hermes.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
                indicator = {
                    PullToRefreshDefaults.LoadingIndicator(
                        state = pull,
                        isRefreshing = state.refreshing,
                        modifier = Modifier.align(Alignment.TopCenter).belowHeader(),
                    )
                },
            ) { content(data) }
        }
    }
}
