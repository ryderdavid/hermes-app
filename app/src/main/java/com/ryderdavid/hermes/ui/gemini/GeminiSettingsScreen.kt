package com.ryderdavid.hermes.ui.gemini

import com.ryderdavid.hermes.ui.theme.LocalHermesColors
import com.ryderdavid.hermes.ui.components.belowHeader
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.HelpOutline
import androidx.compose.material.icons.rounded.Login
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ryderdavid.hermes.core.network.friendlyMessage
import com.ryderdavid.hermes.data.gemini.AntigravityRoute
import com.ryderdavid.hermes.data.gemini.BudgetLevel
import com.ryderdavid.hermes.data.gemini.DashboardGeminiRoutesSource
import com.ryderdavid.hermes.data.gemini.GeminiApiRoute
import com.ryderdavid.hermes.data.gemini.GeminiAtLimit
import com.ryderdavid.hermes.data.gemini.GeminiBudget
import com.ryderdavid.hermes.data.gemini.GeminiKeyState
import com.ryderdavid.hermes.data.gemini.GeminiKeyTestResult
import com.ryderdavid.hermes.data.gemini.GeminiRoutes
import com.ryderdavid.hermes.data.gemini.GeminiRoutesSource
import com.ryderdavid.hermes.data.gemini.RouteLabel
import com.ryderdavid.hermes.data.gemini.isOnePasswordReference
import com.ryderdavid.hermes.data.gemini.parseBudget
import com.ryderdavid.hermes.ui.components.GroupRow
import com.ryderdavid.hermes.ui.components.HermesScaffold
import com.ryderdavid.hermes.ui.components.LeadingIcon
import com.ryderdavid.hermes.ui.components.ListGroup
import com.ryderdavid.hermes.ui.components.LoadingState
import com.ryderdavid.hermes.ui.components.MessageState
import com.ryderdavid.hermes.ui.components.ReadableWidth
import com.ryderdavid.hermes.ui.components.SwitchRow
import com.ryderdavid.hermes.ui.components.TooltipIconButton
import com.ryderdavid.hermes.ui.util.LocalWorkspace
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.text.NumberFormat
import java.util.Currency
import java.util.Locale

data class GeminiUiState(
    val routes: GeminiRoutes? = null,
    val loading: Boolean = true,
    val loadError: String? = null,
    val saving: Boolean = false,
    val saveError: String? = null,
    val testing: Boolean = false,
    val test: GeminiKeyTestResult? = null,
)

class GeminiViewModel(private val source: GeminiRoutesSource) : ViewModel() {
    private val _state = MutableStateFlow(GeminiUiState())
    val state: StateFlow<GeminiUiState> = _state.asStateFlow()

    init { load() }

    fun load() {
        _state.update { it.copy(loading = true, loadError = null) }
        viewModelScope.launch {
            try {
                val routes = source.getRoutes()
                _state.update { it.copy(routes = routes, loading = false) }
            } catch (e: Throwable) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                _state.update { it.copy(loading = false, loadError = e.friendlyMessage()) }
            }
        }
    }

    /** Sends one `gemini.routes.set` body; the page then shows what the gateway stored, or why it refused. */
    suspend fun apply(changes: JsonObject): Boolean {
        _state.update { it.copy(saving = true, saveError = null) }
        return try {
            val routes = source.setRoutes(changes)
            _state.update { it.copy(routes = routes, saving = false) }
            true
        } catch (e: Throwable) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            _state.update { it.copy(saving = false, saveError = e.message ?: e.friendlyMessage()) }
            false
        }
    }

    fun setApi(build: kotlinx.serialization.json.JsonObjectBuilder.() -> Unit) {
        viewModelScope.launch { apply(buildJsonObject { putJsonObject("gemini_api", build) }) }
    }

    fun setAntigravity(build: kotlinx.serialization.json.JsonObjectBuilder.() -> Unit) {
        viewModelScope.launch { apply(buildJsonObject { putJsonObject("antigravity", build) }) }
    }

    /** Saves a changed reference first, then asks the gateway to try the key; the routes are reread after. */
    fun testKey(ref: String, refChanged: Boolean) {
        viewModelScope.launch {
            if (refChanged && !apply(buildJsonObject { putJsonObject("gemini_api") { put("key_ref", ref) } })) return@launch
            _state.update { it.copy(testing = true, test = null) }
            val result = try {
                source.testKey()
            } catch (e: Throwable) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                GeminiKeyTestResult(false, GeminiKeyState.Unknown, e.friendlyMessage())
            }
            _state.update { it.copy(testing = false, test = result) }
            runCatching { source.getRoutes() }.onSuccess { r -> _state.update { it.copy(routes = r) } }
        }
    }

    fun clearTest() = _state.update { it.copy(test = null) }
}

/** Settings → Gemini: Antigravity on the subscription and the metered Gemini API (openspec gemini-chat-routes). */
@Composable
fun GeminiSettingsScreen(onBack: () -> Unit) {
    val workspace = LocalWorkspace.current
    val vm = viewModel(key = "gemini-${workspace.connection.id}") { GeminiViewModel(DashboardGeminiRoutesSource(workspace.dashboard)) }
    val state by vm.state.collectAsStateWithLifecycle()

    HermesScaffold(
        title = "Gemini",
        subtitle = "Antigravity and the Gemini API",
        onBack = onBack,
        collapsible = false,
        actions = { TooltipIconButton(Icons.Rounded.Refresh, "Refresh", vm::load, enabled = !state.loading) },
    ) { padding ->
        val routes = state.routes
        when {
            routes == null && state.loading -> LoadingState(Modifier.padding(padding))
            routes == null -> MessageState(
                Icons.Rounded.ErrorOutline, "Couldn't load Gemini settings", body = state.loadError,
                actionLabel = "Try again", onAction = vm::load, isError = true, modifier = Modifier.padding(padding),
            )
            else -> LazyColumn(
                Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 32.dp).belowHeader(),
                verticalArrangement = Arrangement.spacedBy(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                item(key = "agy") { AntigravityGroup(routes.antigravity, state.saving, vm, Modifier.widthIn(max = ReadableWidth.dp)) }
                item(key = "api") { GeminiApiGroup(routes.geminiApi, state, vm, Modifier.widthIn(max = ReadableWidth.dp)) }
            }
        }
    }
}

@Composable
private fun AntigravityGroup(route: AntigravityRoute, saving: Boolean, vm: GeminiViewModel, modifier: Modifier) {
    var picking by remember { mutableStateOf<String?>(null) }
    val scheme = MaterialTheme.colorScheme
    data class Status(val title: String, val detail: String?, val icon: androidx.compose.ui.graphics.vector.ImageVector, val fill: Color, val ink: Color)
    val status = when {
        !route.found -> Status("Not installed", "Install Antigravity CLI on the Mac", Icons.Rounded.Download, scheme.errorContainer, scheme.onErrorContainer)
        route.signedIn == false -> Status(
            "Not signed in",
            route.error?.takeIf { "API key" in it } ?: "Run `agy` once on the Mac to sign in",
            Icons.Rounded.Login, scheme.errorContainer, scheme.onErrorContainer,
        )
        route.signedIn == true -> Status("Ready", route.version?.let { "agy $it" }, Icons.Rounded.CheckCircle, scheme.primaryContainer, scheme.onPrimaryContainer)
        else -> Status(
            "Not checked yet", "Hermes learns this when an Antigravity chat starts or the model list is refreshed.",
            Icons.Rounded.HelpOutline, scheme.surfaceContainerHighest, scheme.onSurfaceVariant,
        )
    }
    val minutes = (route.idleTimeoutSeconds / 60.0).let { Math.round(it).toInt() }
    ListGroup(modifier, title = "Antigravity") {
        item { LabelsHeader(route.labels, "Gemini through the agy CLI on the Mac, paid by your Antigravity subscription.") }
        item { StatusRow(status.title, status.detail, status.icon, status.fill, status.ink) }
        item {
            GroupRow(
                "Default model", supporting = route.defaultModel.ifEmpty { "Antigravity’s own default" }, icon = Icons.Rounded.SmartToy,
                onClick = if (!saving && route.models.isNotEmpty()) ({ picking = "model" }) else null,
            )
        }
        item {
            GroupRow("Close an idle session after", supporting = "$minutes min", icon = Icons.Rounded.Timer, onClick = if (!saving) ({ picking = "idle" }) else null)
        }
    }
    when (picking) {
        "model" -> PickDialog("Default model", route.models.map { it to it }, route.defaultModel, onDismiss = { picking = null }) { picked ->
            picking = null
            if (picked != route.defaultModel) vm.setAntigravity { put("default_model", picked) }
        }
        "idle" -> PickDialog("Close an idle session after", listOf(10, 30, 60, 120, 240).map { "$it" to "$it min" }, "$minutes", onDismiss = { picking = null }) { picked ->
            picking = null
            if (picked != "$minutes") vm.setAntigravity { put("idle_timeout_seconds", picked.toInt() * 60) }
        }
    }
}

@Composable
private fun StatusRow(title: String, detail: String?, icon: androidx.compose.ui.graphics.vector.ImageVector, fill: Color, ink: Color) {
    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        LeadingIcon(icon, tint = ink, container = fill)
        Spacer(Modifier.size(16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (detail != null) Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun GeminiApiGroup(route: GeminiApiRoute, state: GeminiUiState, vm: GeminiViewModel, modifier: Modifier) {
    val saving = state.saving
    var keyRef by rememberSaveable(route.keyRef) { mutableStateOf(route.keyRef) }
    var refError by remember { mutableStateOf<String?>(null) }
    var picking by remember { mutableStateOf(false) }
    val refChanged = keyRef.trim() != route.keyRef

    /** The typed reference, or null with the field's error set. A pasted key never leaves the phone. */
    fun validReference(): String? {
        val ref = keyRef.trim()
        refError = when {
            ref.isEmpty() -> "Enter the key’s 1Password reference first"
            !isOnePasswordReference(ref) -> "A reference starts with op://. The key itself is never accepted."
            else -> null
        }
        return ref.takeIf { refError == null }
    }

    ListGroup(modifier, title = "Gemini API") {
        item { LabelsHeader(route.labels, "Paid per call from your Google developer credit. Spend shown here is Hermes’ estimate, not Google’s bill.") }
        item {
            SwitchRow(
                "Use the Gemini API",
                checked = route.enabled,
                enabled = !saving,
                supporting = route.unavailableReason?.takeIf { route.enabled },
                icon = Icons.Rounded.AutoAwesome,
                onCheckedChange = { on ->
                    if (!on) vm.setApi { put("enabled", false) }
                    else validReference()?.let { ref -> vm.setApi { if (refChanged) put("key_ref", ref); put("enabled", true) } }
                },
            )
        }
        item {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                state.saveError?.let { ErrorLine(it) }
                OutlinedTextField(
                    value = keyRef,
                    onValueChange = { keyRef = it; refError = null; vm.clearTest() },
                    enabled = !saving,
                    singleLine = true,
                    label = { Text("1Password reference") },
                    placeholder = { Text("op://vault/item/field") },
                    supportingText = { Text(refError ?: "Hermes reads the key from 1Password and keeps it in memory only.") },
                    isError = refError != null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { validReference()?.let { ref -> if (refChanged) vm.setApi { put("key_ref", ref) } } }),
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End), verticalAlignment = Alignment.CenterVertically) {
                    if (state.testing) LoadingIndicator(Modifier.size(32.dp))
                    TextButton(onClick = { validReference()?.let { ref -> if (refChanged) vm.setApi { put("key_ref", ref) } } }, enabled = !saving && refChanged) { Text("Save") }
                    FilledTonalButton(
                        onClick = { validReference()?.let { vm.testKey(it, refChanged) } },
                        enabled = !saving && !state.testing,
                        shapes = ButtonDefaults.shapes(),
                    ) { Text("Test") }
                }
                state.test?.let { test ->
                    if (test.ok) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.CheckCircle, null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.size(8.dp))
                            Text("Key works", style = MaterialTheme.typography.bodyMedium)
                        }
                    } else {
                        ErrorLine(
                            when (test.state) {
                                GeminiKeyState.Refused -> "The Gemini API key from 1Password was refused"
                                GeminiKeyState.Unreachable -> "Cannot reach 1Password Connect"
                                else -> test.message.ifBlank { "The key could not be checked" }
                            },
                        )
                    }
                }
            }
        }
        item {
            GroupRow(
                "Default model", supporting = route.defaultModel.ifEmpty { "Not set" }, icon = Icons.Rounded.SmartToy,
                onClick = if (!saving && route.models.isNotEmpty()) ({ picking = true }) else null,
            )
        }
        item {
            Column {
                Text(
                    "Use the Gemini API for",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(start = 16.dp, top = 16.dp, end = 16.dp).semantics { heading() },
                )
                val on = route.enabled && !saving
                SwitchRow("Chats", route.allow.chat, { v -> vm.setApi { putJsonObject("allow") { put("chat", v) } } }, supporting = "A chat you set to a Gemini API model", enabled = on)
                SwitchRow("Delegated tasks", route.allow.delegation, { v -> vm.setApi { putJsonObject("allow") { put("delegation", v) } } }, supporting = "Threads and workers asked to run on a Gemini API model", enabled = on)
                SwitchRow("Background tasks", route.allow.background, { v -> vm.setApi { putJsonObject("allow") { put("background", v) } } }, supporting = "Titles, summaries, compression and other side calls", enabled = on)
            }
        }
        item { BudgetSection(route.budget, saving, vm) }
    }
    if (picking) {
        PickDialog("Default model", route.models.map { it to it }, route.defaultModel, onDismiss = { picking = false }) { picked ->
            picking = false
            if (picked != route.defaultModel) vm.setApi { put("default_model", picked) }
        }
    }
}

@Composable
private fun BudgetSection(budget: GeminiBudget?, saving: Boolean, vm: GeminiViewModel) {
    var text by rememberSaveable(budget?.monthlyUsd) { mutableStateOf(budget?.monthlyUsd?.let { "%.2f".format(Locale.US, it) }.orEmpty()) }
    fun save() {
        val value = parseBudget(text) ?: return
        if (value != budget?.monthlyUsd) vm.setApi { put("monthly_usd", value) }
    }
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            enabled = !saving,
            singleLine = true,
            label = { Text("Monthly budget (USD)") },
            supportingText = { Text("From your stated Google developer credit; not checked") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { save() }),
            shape = MaterialTheme.shapes.large,
            modifier = Modifier.fillMaxWidth().onFocusChanged { if (!it.isFocused) save() },
        )
        if (budget != null) {
            BudgetMeter(budget)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("At the limit", style = MaterialTheme.typography.titleSmall)
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    val options = listOf(GeminiAtLimit.Stop to "Stop", GeminiAtLimit.Fallback to "Fall back")
                    options.forEachIndexed { i, (value, label) ->
                        SegmentedButton(
                            selected = budget.atLimit == value,
                            onClick = { if (budget.atLimit != value) vm.setApi { put("at_limit", value.wire) } },
                            enabled = !saving,
                            shape = SegmentedButtonDefaults.itemShape(i, options.size),
                        ) { Text(label) }
                    }
                }
                if (budget.fallbackModel.isNotEmpty()) {
                    Text(
                        "Fall back moves the chat to ${budget.fallbackModel} (${budget.fallbackProvider})",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

private fun usd(value: Double): String = NumberFormat.getCurrencyInstance(Locale.getDefault()).apply { currency = Currency.getInstance("USD") }.format(value)

/** This month's estimated spend against the budget; colour changes at 80 % and 100 %, always with words beside it. */
@Composable
private fun BudgetMeter(budget: GeminiBudget) {
    val scheme = MaterialTheme.colorScheme
    val color = when (budget.level) {
        BudgetLevel.Normal -> scheme.primary
        BudgetLevel.Warning -> LocalHermesColors.current.warning
        BudgetLevel.Reached -> scheme.error
    }
    val spent = usd(budget.spentUsd)
    val total = usd(budget.monthlyUsd)
    val percent = Math.round(budget.fraction * 100).toInt()
    Column(
        Modifier.clearAndSetSemantics {
            contentDescription = "Gemini API budget, $spent of $total used this month (estimate)"
            stateDescription = "$percent%"
        },
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        LinearProgressIndicator(progress = { budget.fraction.toFloat() }, color = color, modifier = Modifier.fillMaxWidth())
        Text("$spent of $total this month (estimate)", style = MaterialTheme.typography.bodyMedium)
        when (budget.level) {
            BudgetLevel.Reached -> Text("Budget reached", style = MaterialTheme.typography.labelLarge, color = scheme.error)
            BudgetLevel.Warning -> Text("$percent% of this month’s budget used", style = MaterialTheme.typography.labelLarge, color = LocalHermesColors.current.warning)
            BudgetLevel.Normal -> Unit
        }
        Text(
            "${NumberFormat.getIntegerInstance().format(budget.totalTokens)} tokens · ${budget.calls} calls this month",
            style = MaterialTheme.typography.bodySmall,
            color = scheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun LabelsHeader(labels: List<RouteLabel>, summary: String) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            labels.forEach { RouteLabelChip(it) }
        }
        Text(summary, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** A route's billing label: non-interactive. The text carries the meaning; colour is the second cue. */
@Composable
fun RouteLabelChip(label: RouteLabel) {
    val scheme = MaterialTheme.colorScheme
    val (fill, ink, outline) = when (label) {
        RouteLabel.Subscription -> Triple(scheme.secondaryContainer, scheme.onSecondaryContainer, null)
        RouteLabel.Metered -> Triple(LocalHermesColors.current.warningContainer, LocalHermesColors.current.onWarningContainer, null)
        RouteLabel.Experimental -> Triple(scheme.surfaceContainerHigh, scheme.onSurfaceVariant, scheme.outline)
    }
    Surface(color = fill, contentColor = ink, shape = MaterialTheme.shapes.small, border = outline?.let { BorderStroke(1.dp, it) }) {
        Text(label.label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
    }
}

@Composable
private fun ErrorLine(message: String) {
    Surface(color = MaterialTheme.colorScheme.errorContainer, contentColor = MaterialTheme.colorScheme.onErrorContainer, shape = MaterialTheme.shapes.medium) {
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.ErrorOutline, null)
            Spacer(Modifier.size(8.dp))
            Text(message, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun PickDialog(title: String, options: List<Pair<String, String>>, selected: String, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            LazyColumn {
                items(options.size) { i ->
                    val (value, label) = options[i]
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            .selectable(selected = value == selected, role = Role.RadioButton, onClick = { onPick(value) })
                            .padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = value == selected, onClick = null)
                        Spacer(Modifier.size(12.dp))
                        Text(label, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
