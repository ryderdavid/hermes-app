package com.ryderdavid.hermes.ui.extensions

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.ryderdavid.hermes.data.extensions.StarterEntry
import com.ryderdavid.hermes.data.extensions.renderTemplate
import com.ryderdavid.hermes.ui.components.GroupRow
import com.ryderdavid.hermes.ui.components.ListGroup
import com.ryderdavid.hermes.ui.components.TooltipIconButton
import kotlinx.coroutines.launch

/** The prompt a starter with no fields makes. */
fun StarterEntry.plainPrompt(): String = renderTemplate(starter.prompt, variables)

/**
 * The ways to begin that the packs in force offer, grouped by pack. A starter with fields
 * opens a short form; [onUse] receives the finished prompt and whether to send it at once
 * or leave it in the chat box to edit.
 */
@Composable
fun StartersSheet(
    starters: List<StarterEntry>,
    onUse: (prompt: String, send: Boolean) -> Unit,
    onManage: () -> Unit,
    onDismiss: () -> Unit,
    initial: StarterEntry? = null,
) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    var filling by remember { mutableStateOf(initial) }
    fun close(then: () -> Unit) {
        scope.launch { sheet.hide() }.invokeOnCompletion { onDismiss(); then() }
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet) {
        AnimatedContent(filling, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "starter") { entry ->
            if (entry == null) {
                Column(
                    Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).navigationBarsPadding().padding(bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text("Starters", style = MaterialTheme.typography.titleLargeEmphasized, modifier = Modifier.padding(start = 8.dp, bottom = 4.dp))
                    val groups = remember(starters) { starters.distinctBy { it.extension.id }.size }
                    starters.groupBy { it.extension }.forEach { (ext, entries) ->
                        ListGroup(title = ext.manifest.name.takeIf { groups > 1 }) {
                            entries.forEach { e ->
                                item {
                                    GroupRow(
                                        e.starter.label,
                                        supporting = e.starter.description.takeIf { it.isNotBlank() },
                                        icon = extensionIcon(e.starter.icon ?: ext.manifest.icon),
                                        onClick = {
                                            if (e.starter.fields.isEmpty()) close { onUse(e.plainPrompt(), e.starter.send) } else filling = e
                                        },
                                    )
                                }
                            }
                        }
                    }
                    TextButton(onClick = { close(onManage) }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                        Icon(Icons.Rounded.Extension, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Manage extensions")
                    }
                }
            } else {
                StarterForm(
                    entry,
                    onBack = if (initial == null) { { filling = null } } else null,
                    onUse = { prompt, send -> close { onUse(prompt, send) } },
                )
            }
        }
    }
}

@Composable
private fun StarterForm(entry: StarterEntry, onBack: (() -> Unit)?, onUse: (String, Boolean) -> Unit) {
    val values = remember(entry.key) { mutableStateMapOf<String, String>() }
    val fields = entry.starter.fields
    val ready = fields.all { !it.required || !values[it.id].isNullOrBlank() }
    val firstField = remember(entry.key) { FocusRequester() }
    LaunchedEffect(entry.key) {
        // Let the sheet settle before the keyboard rises, or the two animations fight.
        kotlinx.coroutines.delay(250)
        runCatching { firstField.requestFocus() }
    }
    fun prompt() = renderTemplate(entry.starter.prompt, entry.variables + fields.associate { it.id to values[it.id].orEmpty().trim() })
    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).navigationBarsPadding().padding(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = if (onBack != null) 0.dp else 0.dp)) {
            if (onBack != null) {
                TooltipIconButton(Icons.AutoMirrored.Rounded.ArrowBack, "All starters", onBack, modifier = Modifier.padding(end = 4.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(entry.starter.label, style = MaterialTheme.typography.titleLargeEmphasized)
                if (entry.starter.description.isNotBlank()) {
                    Text(entry.starter.description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        fields.forEachIndexed { index, f ->
            OutlinedTextField(
                value = values[f.id].orEmpty(),
                onValueChange = { values[f.id] = it.take(4000) },
                label = { Text(f.label) },
                placeholder = if (f.placeholder.isNotBlank()) { { Text(f.placeholder) } } else null,
                singleLine = !f.multiline,
                minLines = if (f.multiline) 2 else 1,
                maxLines = if (f.multiline) 6 else 1,
                shape = MaterialTheme.shapes.large,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Sentences,
                    imeAction = if (f.multiline) ImeAction.Default else if (index == fields.lastIndex) ImeAction.Done else ImeAction.Next,
                ),
                modifier = Modifier.fillMaxWidth().then(if (index == 0) Modifier.focusRequester(firstField) else Modifier),
            )
        }
        // Send is the point of the form; "Edit first" leaves the finished prompt in the chat box to read or change.
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { onUse(prompt(), false) }, enabled = ready) { Text("Edit first") }
            Button(onClick = { onUse(prompt(), true) }, enabled = ready) { Text("Send") }
        }
    }
}
