package com.ryderdavid.hermes.ui.extensions

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.NavKey
import com.ryderdavid.hermes.data.extensions.Extension
import com.ryderdavid.hermes.data.extensions.ExtensionException
import com.ryderdavid.hermes.data.extensions.ExtensionManifest
import com.ryderdavid.hermes.data.extensions.ExtensionParser
import com.ryderdavid.hermes.ui.components.GroupRow
import com.ryderdavid.hermes.ui.components.HermesScaffold
import com.ryderdavid.hermes.ui.components.LeadingIcon
import com.ryderdavid.hermes.ui.components.ListGroup
import com.ryderdavid.hermes.ui.components.MessageState
import com.ryderdavid.hermes.ui.components.SwitchRow
import com.ryderdavid.hermes.ui.components.TooltipIconButton
import com.ryderdavid.hermes.ui.components.belowHeader
import com.ryderdavid.hermes.ui.navigation.ExtensionRoute
import com.ryderdavid.hermes.ui.util.LocalAppContainer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** "3 starters · 1 reply action · links" for a pack's row. */
internal fun ExtensionManifest.summary(): String = listOfNotNull(
    starters.size.takeIf { it > 0 }?.let { if (it == 1) "1 starter" else "$it starters" },
    replyActions.size.takeIf { it > 0 }?.let { if (it == 1) "1 reply action" else "$it reply actions" },
    links.size.takeIf { it > 0 }?.let { if (it == 1) "1 link rule" else "$it link rules" },
).joinToString(" · ").ifEmpty { "Adds nothing yet" }

/**
 * Extensions: packs of starters, reply actions and link rules. A pack is a file of prompts
 * and patterns, never code, so the page can show everything a pack does before it is on.
 */
@Composable
fun ExtensionsScreen(onNavigate: (NavKey) -> Unit, onBack: () -> Unit) {
    val store = LocalAppContainer.current.extensions
    val state by store.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    var reviewing by remember { mutableStateOf<Pair<String, ExtensionManifest>?>(null) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            try {
                val raw = readPack(context, uri)
                reviewing = raw to ExtensionParser.parse(raw)
            } catch (e: ExtensionException) {
                snackbar.showSnackbar(e.message ?: "That file is not an extension.")
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                snackbar.showSnackbar("Couldn't read that file.")
            }
        }
    }
    HermesScaffold(
        title = "Extensions",
        onBack = onBack,
        snackbarHostState = snackbar,
    ) { padding ->
        LazyColumn(
            // On a wide window the rows keep a readable measure instead of stretching edge to edge.
            Modifier.padding(padding).widthIn(max = com.ryderdavid.hermes.ui.components.ReadableWidth.dp).fillMaxSize(),
            contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 32.dp).belowHeader(),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            item {
                Text(
                    "A pack adds ways to start a chat, follow-ups on a reply, and links in replies. Packs are prompts and patterns, never code: open one to read everything it does.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
            val (builtIn, added) = state.extensions.partition { it.builtIn }
            if (builtIn.isNotEmpty()) item { PackGroup("Included", builtIn, state::isEnabled, { id, on -> scope.launch { store.setEnabled(id, on) } }, onNavigate) }
            if (added.isNotEmpty()) item { PackGroup("Added by you", added, state::isEnabled, { id, on -> scope.launch { store.setEnabled(id, on) } }, onNavigate) }
            item {
                ListGroup {
                    item {
                        GroupRow(
                            "Add from a file", supporting = "A pack someone shared with you, or one you wrote",
                            icon = Icons.Rounded.Add, onClick = { pick.launch(arrayOf("application/json", "text/*", "application/octet-stream")) },
                        )
                    }
                }
            }
        }
    }
    reviewing?.let { (raw, manifest) ->
        AlertDialog(
            onDismissRequest = { reviewing = null },
            icon = { Icon(extensionIcon(manifest.icon, Icons.Rounded.Extension), null) },
            title = { Text("Add ${manifest.name}?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (manifest.description.isNotBlank()) Text(manifest.description)
                    Text(manifest.summary(), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    val opens = manifest.links.mapNotNull { it.url?.substringBefore(':') }.distinct()
                    if (opens.isNotEmpty()) Text("Its links open ${opens.joinToString(", ") { "$it:" }} addresses.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("You can read every prompt on the pack's page.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    reviewing = null
                    scope.launch {
                        try {
                            store.import(raw)
                            onNavigate(ExtensionRoute(manifest.id))
                        } catch (e: ExtensionException) {
                            snackbar.showSnackbar(e.message ?: "Couldn't add that pack.")
                        }
                    }
                }) { Text("Add") }
            },
            dismissButton = { TextButton(onClick = { reviewing = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun PackGroup(title: String, packs: List<Extension>, isOn: (String) -> Boolean, onToggle: (String, Boolean) -> Unit, onNavigate: (NavKey) -> Unit) {
    ListGroup(title = title) {
        packs.forEach { ext ->
            item { PackRow(ext, isOn(ext.id), { onToggle(ext.id, it) }, { onNavigate(ExtensionRoute(ext.id)) }) }
        }
    }
}

/** A pack: the row opens its page; the switch at the end turns it on or off without leaving the list. */
@Composable
private fun PackRow(ext: Extension, on: Boolean, onToggle: (Boolean) -> Unit, onOpen: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 72.dp).clickable(onClickLabel = "Open ${ext.manifest.name}", role = Role.Button, onClick = onOpen).padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LeadingIcon(
            extensionIcon(ext.manifest.icon, Icons.Rounded.Extension),
            tint = if (on) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
            container = if (on) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
        )
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(ext.manifest.name, style = MaterialTheme.typography.titleMedium)
            Text(ext.manifest.summary(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = on, onCheckedChange = onToggle)
    }
}

/** One pack: its switch, the values it needs, and every prompt and pattern it holds, in full. */
@Composable
fun ExtensionScreen(id: String, onBack: () -> Unit) {
    val store = LocalAppContainer.current.extensions
    val state by store.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val ext = state.extensions.firstOrNull { it.id == id }
    var editing by remember { mutableStateOf<ExtensionManifest.Variable?>(null) }
    var removing by remember { mutableStateOf(false) }
    HermesScaffold(
        title = ext?.manifest?.name ?: "Extension",
        onBack = onBack,
        actions = {
            if (ext != null) TooltipIconButton(Icons.Rounded.Share, "Share this pack", { sharePack(context, ext, store.export(ext)) })
        },
    ) { padding ->
        if (ext == null) {
            MessageState(Icons.Rounded.Extension, "This pack is gone", Modifier.padding(padding), body = "It was removed from this phone.")
            return@HermesScaffold
        }
        val m = ext.manifest
        val on = state.isEnabled(id)
        val vars = state.variables(ext)
        LazyColumn(
            // On a wide window the rows keep a readable measure instead of stretching edge to edge.
            Modifier.padding(padding).widthIn(max = com.ryderdavid.hermes.ui.components.ReadableWidth.dp).fillMaxSize(),
            contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 32.dp).belowHeader(),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            item {
                Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        color = if (on) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
                        contentColor = if (on) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                        shape = MaterialShapes.Cookie9Sided.toShape(),
                        modifier = Modifier.size(64.dp),
                    ) {
                        androidx.compose.foundation.layout.Box(contentAlignment = Alignment.Center) {
                            Icon(extensionIcon(m.icon, Icons.Rounded.Extension), null, Modifier.size(30.dp))
                        }
                    }
                    Spacer(Modifier.width(16.dp))
                    Column {
                        if (m.description.isNotBlank()) Text(m.description, style = MaterialTheme.typography.bodyLarge)
                        Text(
                            listOfNotNull(if (ext.builtIn) "Included with Hermes" else m.author?.let { "By $it" } ?: "Added by you", "version ${m.version}").joinToString(" · "),
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                }
            }
            item {
                ListGroup {
                    item { SwitchRow("Use this pack", checked = on, onCheckedChange = { scope.launch { store.setEnabled(id, it) } }) }
                }
            }
            if (m.variables.isNotEmpty()) item {
                ListGroup(title = "Your setup") {
                    m.variables.forEach { v ->
                        item {
                            GroupRow(
                                v.label, supporting = vars[v.id]?.takeIf { it.isNotBlank() } ?: "Not set",
                                trailing = { Icon(Icons.Rounded.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
                                onClick = { editing = v },
                            )
                        }
                    }
                }
            }
            if (m.starters.isNotEmpty()) item {
                ListGroup(title = "Starters") {
                    m.starters.forEach { s ->
                        item { PromptRow(s.label, s.description.ifBlank { if (s.send) "Sent at once" else "Lands in the chat box" }, extensionIcon(s.icon ?: m.icon), s.prompt) }
                    }
                }
            }
            if (m.replyActions.isNotEmpty()) item {
                ListGroup(title = "On a reply") {
                    m.replyActions.forEach { a ->
                        item { PromptRow(a.label, if (a.branch) "Asked in a new branch of the chat" else "Asked in the same chat", extensionIcon(a.icon ?: m.icon), a.prompt) }
                    }
                }
            }
            if (m.links.isNotEmpty()) item {
                ListGroup(title = "Links in replies") {
                    m.links.forEach { l ->
                        item {
                            PromptRow(
                                l.url?.let { "Opens ${it.substringBefore(':')}: links" } ?: "Asks a question",
                                "Text matching the pattern becomes a link", Icons.Rounded.Link,
                                "Pattern: ${l.pattern}\n\n" + (l.url?.let { "Opens: $it" } ?: "Puts in the chat box: ${l.prompt}"),
                            )
                        }
                    }
                }
            }
            if (!ext.builtIn) item {
                ListGroup {
                    item {
                        GroupRow("Remove this pack", supporting = "Its starters, actions and links go with it", icon = Icons.Rounded.DeleteOutline, onClick = { removing = true })
                    }
                }
            }
        }
    }
    editing?.let { v ->
        var value by remember(v.id) { mutableStateOf(state.extensions.firstOrNull { it.id == id }?.let { state.variables(it)[v.id] }.orEmpty()) }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(v.label) },
            text = {
                OutlinedTextField(
                    value, { value = it.take(200) }, singleLine = true, shape = MaterialTheme.shapes.large,
                    supportingText = v.hint?.let { hint -> { Text(hint) } },
                )
            },
            confirmButton = { TextButton(onClick = { val set = value.trim(); editing = null; scope.launch { store.setVariable(id, v.id, set) } }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { editing = null }) { Text("Cancel") } },
        )
    }
    if (removing) {
        AlertDialog(
            onDismissRequest = { removing = false },
            title = { Text("Remove ${ext?.manifest?.name ?: "this pack"}?") },
            text = { Text("You can add it again from its file.") },
            confirmButton = { TextButton(onClick = { removing = false; scope.launch { store.remove(id) }; onBack() }) { Text("Remove") } },
            dismissButton = { TextButton(onClick = { removing = false }) { Text("Cancel") } },
        )
    }
}

/** A row that unfolds to the exact text behind it, so nothing a pack sends is hidden. */
@Composable
private fun PromptRow(headline: String, supporting: String, icon: ImageVector, body: String) {
    var open by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().clickable(onClickLabel = if (open) "Hide the text" else "Show the text") { open = !open }) {
        GroupRow(
            headline, supporting = supporting, icon = icon,
            trailing = {
                Icon(
                    Icons.Rounded.ExpandMore, null, tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.rotate(if (open) 180f else 0f),
                )
            },
        )
        AnimatedVisibility(open) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
            ) {
                Text(
                    body,
                    style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(14.dp),
                )
            }
        }
    }
}

private suspend fun readPack(context: Context, uri: Uri): String = withContext(Dispatchers.IO) {
    context.contentResolver.openInputStream(uri)?.use { input ->
        // Read one byte past the limit, so a file that is too large is told apart from one that just fits.
        val out = java.io.ByteArrayOutputStream()
        val chunk = ByteArray(8192)
        while (out.size() <= ExtensionParser.MAX_BYTES) {
            val n = input.read(chunk, 0, minOf(chunk.size, ExtensionParser.MAX_BYTES + 1 - out.size()))
            if (n < 0) break
            out.write(chunk, 0, n)
        }
        val bytes = out.toByteArray()
        if (bytes.size > ExtensionParser.MAX_BYTES) throw ExtensionException("The file is larger than 64 KB.")
        String(bytes, Charsets.UTF_8)
    } ?: throw ExtensionException("Couldn't open that file.")
}

private fun sharePack(context: Context, ext: Extension, json: String) {
    runCatching {
        val dir = File(context.cacheDir, "shared").apply { mkdirs() }
        val file = File(dir, "${ext.id}.hermes-extension.json").apply { writeText(json) }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "application/json"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "${ext.manifest.name} (Hermes extension)")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(send, null))
    }
}
