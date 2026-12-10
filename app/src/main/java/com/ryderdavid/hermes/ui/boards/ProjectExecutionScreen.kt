package com.ryderdavid.hermes.ui.boards

import com.ryderdavid.hermes.ui.components.belowHeader
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.HelpOutline
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ryderdavid.hermes.core.network.friendlyMessage
import com.ryderdavid.hermes.data.boards.CardJourney
import com.ryderdavid.hermes.data.boards.JourneyState
import com.ryderdavid.hermes.data.boards.ProjectBoardClient
import com.ryderdavid.hermes.data.workspace.Workspace
import com.ryderdavid.hermes.ui.components.HermesScaffold
import com.ryderdavid.hermes.ui.components.Load
import com.ryderdavid.hermes.ui.components.LoadContent
import com.ryderdavid.hermes.ui.components.ReadableWidth
import com.ryderdavid.hermes.ui.navigation.ProjectExecutionRoute
import com.ryderdavid.hermes.ui.theme.LocalHermesColors
import com.ryderdavid.hermes.ui.util.LocalWorkspace
import com.ryderdavid.hermes.ui.util.relativeTime
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** One card's journey, re-read every 15 s while the card is live. A newer cursor never gives way to an older one. */
class ProjectExecutionViewModel(workspace: Workspace, private val route: ProjectExecutionRoute) : ViewModel() {
    private val client = workspace.socket?.let(::ProjectBoardClient)
    private val _state = MutableStateFlow(Load<CardJourney>())
    val state: StateFlow<Load<CardJourney>> = _state.asStateFlow()
    private var job: Job? = null

    init {
        refresh()
    }

    fun refresh() {
        job?.cancel()
        job = viewModelScope.launch {
            while (true) {
                _state.update { it.copy(refreshing = it.data != null, error = null) }
                try {
                    val c = client ?: throw IllegalStateException("Project boards need the Hermes desktop gateway.")
                    val j = c.card(route.projectId, route.runId, route.issueId)
                    _state.update { s -> Load(if (s.data != null && s.data.cursor > j.cursor) s.data else j, loading = false) }
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    _state.update { it.copy(loading = false, refreshing = false, error = "Couldn't read this card: ${e.friendlyMessage()}") }
                }
                if (_state.value.data?.card?.live != true) break
                delay(15_000)
            }
        }
    }
}

@Composable
fun ProjectExecutionScreen(route: ProjectExecutionRoute, onBack: () -> Unit) {
    val workspace = LocalWorkspace.current
    val vm = viewModel(key = "exec-${route.projectId}-${route.runId}-${route.issueId}") { ProjectExecutionViewModel(workspace, route) }
    val state by vm.state.collectAsStateWithLifecycle()
    HermesScaffold(title = "Execution", subtitle = listOfNotNull(route.issueId, route.title).joinToString(" · "), onBack = onBack) { padding ->
        LoadContent(state, onRefresh = vm::refresh, modifier = Modifier.padding(padding)) { journey -> Journey(journey) }
    }
}

private data class Step(val title: String, val state: JourneyState, val lines: List<String>)

private fun at(epochSeconds: Long?) = epochSeconds?.let { relativeTime(it.toDouble()) }

private fun steps(j: CardJourney): List<Step> {
    val attempts = j.attempts.map { a ->
        val outcome = a.outcome ?: if (a.endedAt == null) "running" else a.status
        listOfNotNull("Attempt ${a.n} · $outcome", a.route?.let { "${it.provider} · ${it.model}" }, a.error).joinToString(" · ")
    }
    val verified = j.verification == JourneyState.Done
    return listOf(
        Step("Picked up", j.pickedUp, listOfNotNull(at(j.pickedUpAt), j.baseSha?.let { "from ${it.take(10)}" })),
        Step("Worked", if (j.attempts.isEmpty()) j.pickedUp.takeIf { it == JourneyState.NotReported } ?: JourneyState.Pending else workState(j), attempts),
        Step(
            "Handed off",
            j.handoff,
            listOfNotNull(
                at(j.handoffAt),
                j.handoffSummary,
                j.changedPaths?.let { "$it files changed" },
                j.evidence.takeIf { it.isNotEmpty() }?.let { "${it.size} criteria with evidence" },
            ),
        ),
        Step(
            if (verified) "Verified" else "Verifying",
            j.verification,
            j.checks.map { (name, passed) -> (if (passed) "Passed: " else "Failed: ") + name } +
                j.probes.map { (criterion, passed) -> (if (passed == true) "Met: " else if (passed == false) "Not met: " else "Not run: ") + criterion } +
                listOfNotNull(j.verificationReason),
        ),
        Step("Landed", j.landing, listOfNotNull(j.landedSha?.let { "as ${it.take(10)}" })),
        Step(
            "Closed in Beads",
            j.closed,
            if (j.closed == JourneyState.Pending || j.closed == JourneyState.NotReported) listOf("Hermes closes the issue in Beads only after it lands") else emptyList(),
        ),
    )
}

private fun workState(j: CardJourney): JourneyState {
    val last = j.attempts.last()
    return when {
        last.endedAt == null && j.card.live -> JourneyState.Active
        j.handoff == JourneyState.Done || last.status == "done" -> JourneyState.Done
        last.status == "failed" && j.handoff != JourneyState.Active -> JourneyState.Failed
        else -> JourneyState.Done
    }
}

@Composable
private fun Journey(j: CardJourney) {
    val steps = steps(j)
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp).belowHeader(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        item(key = "card") {
            Row(Modifier.widthIn(max = ReadableWidth.dp).fillMaxWidth().padding(bottom = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                PhaseChip(j.card)
                Spacer(Modifier.width(12.dp))
                val attempts = j.attempts.size
                if (attempts > 0) Text("$attempts ${if (attempts == 1) "attempt" else "attempts"} so far", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        itemsIndexed(steps, key = { _, s -> s.title }) { i, step ->
            StepRow(step, last = i == steps.lastIndex, Modifier.widthIn(max = ReadableWidth.dp).fillMaxWidth())
        }
    }
}

/** One step on the rail: its mark, a line down to the next, and what the run reported. */
@Composable
private fun StepRow(step: Step, last: Boolean, modifier: Modifier) {
    val stateText = when (step.state) {
        JourneyState.Done -> "Done"
        JourneyState.Active -> "Now"
        JourneyState.Pending -> "Not yet"
        JourneyState.Failed -> "Failed"
        JourneyState.NotReported -> "Not reported"
    }
    Row(modifier.height(IntrinsicSize.Min).semantics(mergeDescendants = true) { contentDescription = "${step.title}: $stateText" }) {
        Column(Modifier.width(40.dp).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(32.dp), contentAlignment = Alignment.Center) { StepMark(step.state) }
            if (!last) {
                Surface(
                    color = if (step.state == JourneyState.Done) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                    modifier = Modifier.width(2.dp).weight(1f),
                ) {}
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f).padding(top = 4.dp, bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(step.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Text(stateText, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            step.lines.forEach { line -> Text(line, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

@Composable
private fun StepMark(state: JourneyState) {
    when (state) {
        JourneyState.Active -> LoadingIndicator(Modifier.size(32.dp))
        JourneyState.Done -> Icon(Icons.Rounded.CheckCircle, null, tint = LocalHermesColors.current.success, modifier = Modifier.size(26.dp))
        JourneyState.Failed -> Icon(Icons.Rounded.Cancel, null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(26.dp))
        JourneyState.Pending -> Icon(Icons.Rounded.RadioButtonUnchecked, null, tint = MaterialTheme.colorScheme.outline, modifier = Modifier.size(26.dp))
        JourneyState.NotReported -> Icon(Icons.Rounded.HelpOutline, null, tint = MaterialTheme.colorScheme.outline, modifier = Modifier.size(26.dp))
    }
}
