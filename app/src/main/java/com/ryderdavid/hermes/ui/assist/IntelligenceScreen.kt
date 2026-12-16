package com.ryderdavid.hermes.ui.assist

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CallSplit
import androidx.compose.material.icons.rounded.AltRoute
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Label
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ryderdavid.hermes.core.network.friendlyMessage
import com.ryderdavid.hermes.data.assist.AutoBranchMode
import com.ryderdavid.hermes.data.assist.CaptureMode
import com.ryderdavid.hermes.ui.components.GroupRow
import com.ryderdavid.hermes.ui.components.HermesScaffold
import com.ryderdavid.hermes.ui.components.ListGroup
import com.ryderdavid.hermes.ui.components.LoadingState
import com.ryderdavid.hermes.ui.components.MessageState
import com.ryderdavid.hermes.ui.components.SwitchRow
import com.ryderdavid.hermes.ui.components.belowHeader
import com.ryderdavid.hermes.ui.util.LocalAppContainer
import com.ryderdavid.hermes.ui.util.LocalWorkspace
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** What each "eagerness to enrich" step means, in the words the gateway's guidance uses. */
internal val EagernessSteps = listOf(
    "Plain" to "Prose only. A card or chart appears only when you ask for one.",
    "Reserved" to "Prose first. Something visual only when it clearly beats a paragraph.",
    "Balanced" to "A table, chart or card when the answer has that shape. The default.",
    "Eager" to "Reaches for visuals and controls whenever they could help.",
    "Showcase" to "Uses the richest form that fits, and offers follow-up controls freely.",
)

/**
 * Intelligence (experimental): how Hermes decides things for you. Auto-route, topic
 * branches, wiki capture, and how readily answers become cards and charts. Every choice
 * applies at once; nothing here needs a Save.
 */
@Composable
fun IntelligenceScreen(onBack: () -> Unit) {
    val container = LocalAppContainer.current
    val assist = LocalWorkspace.current.assist
    val available by assist.available.collectAsStateWithLifecycle()
    val settings by assist.settings.collectAsStateWithLifecycle()
    val choices by container.assistChoices.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(Unit) { runCatching { assist.refresh(force = true) } }
    // A change the gateway refuses says so, and the control falls back to the stored value.
    val apply: (suspend () -> Unit) -> Unit = { block ->
        scope.launch {
            try {
                block()
            } catch (e: Throwable) {
                if (e is CancellationException) throw e
                snackbar.showSnackbar(e.friendlyMessage())
            }
        }
    }
    HermesScaffold(title = "Intelligence", onBack = onBack, snackbarHostState = snackbar) { padding ->
        when (available) {
            null -> LoadingState(Modifier.padding(padding))
            false -> MessageState(
                Icons.Rounded.CloudOff, "Not on this gateway yet",
                Modifier.padding(padding),
                body = "Auto-route, topic branches and wiki capture need a newer Hermes gateway. Chats work as before.",
                actionLabel = "Check again",
                onAction = { apply { assist.refresh(force = true) } },
            )
            true -> LazyColumn(
                Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp).belowHeader(),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                item {
                    ListGroup(title = "Answers") {
                        item {
                            var level by remember(settings.eagerness) { mutableFloatStateOf(settings.eagerness.toFloat()) }
                            val step = EagernessSteps[level.roundToInt().coerceIn(0, 4)]
                            Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                                Row {
                                    Text("Eagerness to enrich", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                                    Text(step.first, style = MaterialTheme.typography.labelLargeEmphasized, color = MaterialTheme.colorScheme.primary)
                                }
                                Slider(
                                    value = level,
                                    onValueChange = { level = it },
                                    onValueChangeFinished = { apply { assist.setEagerness(level.roundToInt()) } },
                                    valueRange = 0f..4f,
                                    steps = 3,
                                    modifier = Modifier.fillMaxWidth().semantics { stateDescription = step.first },
                                )
                                Text(step.second, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text("Experimental. Applies to chats you start from now on.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
                            }
                        }
                    }
                }
                item {
                    ListGroup(title = "Auto-route") {
                        item {
                            SwitchRow(
                                "Send easy asks to a faster model", choices.autoRoute,
                                { v -> scope.launch { container.assistPrefs.setAutoRoute(v) } },
                                supporting = "Each message is judged first. Hard ones stay on the chat's own model.",
                                icon = Icons.Rounded.AltRoute,
                            )
                        }
                        item {
                            SwitchRow(
                                "Say who answered", choices.showRouteChip,
                                { v -> scope.launch { container.assistPrefs.setShowRouteChip(v) } },
                                supporting = "A line under routed replies, with one tap to ask the main model instead.",
                                icon = Icons.Rounded.Label,
                            )
                        }
                    }
                }
                val usable = settings.candidates.filter { it.available }
                if (usable.isNotEmpty()) item {
                    ListGroup(title = "Quick model") {
                        item {
                            GroupRow(
                                "Let Hermes pick",
                                supporting = settings.effectiveQuick?.takeIf { settings.quickModel == null }?.let { "Now: ${it.label}" }
                                    ?: "The fastest model your subscriptions cover",
                                icon = Icons.Rounded.AutoAwesome,
                                trailing = if (settings.quickModel == null) { { Icon(Icons.Rounded.Check, "Selected", tint = MaterialTheme.colorScheme.primary) } } else null,
                                onClick = { apply { assist.setQuickModel(null) } },
                            )
                        }
                        usable.forEach { c ->
                            val picked = settings.quickModel?.let { it.id == c.model.id && it.provider == c.model.provider } == true
                            item {
                                GroupRow(
                                    c.model.label,
                                    supporting = listOf(if (c.subscription) "Subscription" else "Pay per use", c.speed.replaceFirstChar { it.uppercase() }).joinToString(" · "),
                                    icon = Icons.Rounded.Bolt,
                                    trailing = if (picked) { { Icon(Icons.Rounded.Check, "Selected", tint = MaterialTheme.colorScheme.primary) } } else null,
                                    onClick = { apply { assist.setQuickModel(c.model) } },
                                )
                            }
                        }
                    }
                }
                if (settings.driftAvailable) item {
                    ListGroup(title = "Topic branches") {
                        item {
                            ChoiceBlock(
                                Icons.AutoMirrored.Rounded.CallSplit, "When a chat moves to a new topic",
                                when (choices.autoBranch) {
                                    AutoBranchMode.Off -> "Nothing happens. Branch by hand from any reply."
                                    AutoBranchMode.Suggest -> "The message is answered here, with an offer to branch it."
                                    AutoBranchMode.Auto -> "A clear change of topic opens its own chat, linked back here. Undo is one tap."
                                },
                                AutoBranchMode.entries.map { it.label }, choices.autoBranch.ordinal,
                            ) { i -> scope.launch { container.assistPrefs.setAutoBranch(AutoBranchMode.entries[i]) } }
                        }
                    }
                }
                if (settings.captureAvailable) item {
                    ListGroup(title = "Wiki") {
                        item {
                            ChoiceBlock(
                                Icons.Rounded.BookmarkAdd, "Keep what a round taught",
                                when (settings.captureMode) {
                                    CaptureMode.Off -> "Nothing is written to your wiki."
                                    CaptureMode.Suggest -> "After a round worth keeping, a card offers its notes. One tap saves them."
                                    CaptureMode.Auto -> "Notes are saved as soon as a round ends. The card shows what was kept."
                                } + (settings.wikiPath?.let { "\nWiki: $it" } ?: ""),
                                CaptureMode.entries.map { it.label }, settings.captureMode.ordinal,
                            ) { i -> apply { assist.setCaptureMode(CaptureMode.entries[i]) } }
                        }
                    }
                }
                item {
                    Text(
                        "Experimental. These settings change how Hermes decides things for you, and may change between releases.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }
            }
        }
    }
}

/** A titled three-way choice inside a list group: what it is, the choice, what the choice does. */
@Composable
private fun ChoiceBlock(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    explanation: String,
    options: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            com.ryderdavid.hermes.ui.components.LeadingIcon(icon)
            Text(title, style = MaterialTheme.typography.titleMedium)
        }
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            options.forEachIndexed { i, label ->
                SegmentedButton(
                    selected = i == selected,
                    onClick = { onSelect(i) },
                    shape = SegmentedButtonDefaults.itemShape(i, options.size),
                ) { Text(label, maxLines = 1) }
            }
        }
        Text(explanation, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
