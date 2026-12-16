package com.ryderdavid.hermes.ui.files

import com.ryderdavid.hermes.ui.components.belowHeader
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.NoteAdd
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ryderdavid.hermes.core.network.friendlyMessage
import com.ryderdavid.hermes.data.files.FileReferences
import com.ryderdavid.hermes.data.files.RemoteDirectory
import com.ryderdavid.hermes.data.files.RemoteFileDownload
import com.ryderdavid.hermes.data.files.RemoteFileEntry
import com.ryderdavid.hermes.data.files.RemoteFilesClient
import com.ryderdavid.hermes.data.files.RemoteFilesSource
import com.ryderdavid.hermes.data.files.RemoteTextPreview
import com.ryderdavid.hermes.data.files.breadcrumbs
import com.ryderdavid.hermes.ui.components.HermesScaffold
import com.ryderdavid.hermes.ui.components.LoadingState
import com.ryderdavid.hermes.ui.components.MessageState
import com.ryderdavid.hermes.ui.components.ReadableWidth
import com.ryderdavid.hermes.ui.components.TooltipIconButton
import com.ryderdavid.hermes.ui.components.segmentShape
import com.ryderdavid.hermes.ui.util.LocalWorkspace
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class FilesUiState(
    val root: RemoteDirectory? = null,
    val path: String? = null,
    val entries: List<RemoteFileEntry> = emptyList(),
    val selected: RemoteFileEntry? = null,
    val preview: RemoteTextPreview? = null,
    /** The selected file's bytes when it was fetched (images, or for share/save). */
    val download: RemoteFileDownload? = null,
    val loading: Boolean = true,
    val error: String? = null,
    val busy: Boolean = false,
    val message: String? = null,
)

/** Browses the gateway host's files (Flutter FilesScreen) from [startPath] or the server's default folder. */
class FilesViewModel(private val files: RemoteFilesSource, private val startPath: String?) : ViewModel() {
    private val _state = MutableStateFlow(FilesUiState())
    val state: StateFlow<FilesUiState> = _state.asStateFlow()
    private var job: Job? = null

    init { loadRoot() }

    fun loadRoot() = run {
        val root = startPath?.let { RemoteDirectory(it, null) } ?: files.defaultDirectory()
        _state.update { it.copy(root = root) }
        listing(root.path)
    }

    fun open(path: String) = run { listing(path) }

    private suspend fun listing(path: String) {
        val entries = files.listDirectory(path)
        _state.update { it.copy(path = path, entries = entries, selected = null, preview = null, download = null, loading = false) }
    }

    fun openFile(entry: RemoteFileEntry) {
        _state.update { it.copy(selected = entry, preview = null, download = null) }
        run {
            val preview = runCatching { files.readText(entry.path) }.getOrNull()
            _state.update { it.copy(preview = preview, loading = !RemoteFilesClient.isImage(entry.path, preview?.mimeType)) }
            if (RemoteFilesClient.isImage(entry.path, preview?.mimeType) && (preview?.byteSize ?: 0) <= MAX_IMAGE_BYTES) {
                _state.update { it.copy(download = files.download(entry.path)) }
            } else if (preview == null) {
                throw IllegalStateException("The server could not preview this file.")
            }
            _state.update { it.copy(loading = false) }
        }
    }

    fun refresh() {
        val s = _state.value
        when {
            s.selected != null -> openFile(s.selected)
            s.path != null -> open(s.path)
            else -> loadRoot()
        }
    }

    /** Back within Files first (file → folder → parent); false when Files itself should close. */
    fun back(): Boolean {
        val s = _state.value
        if (s.selected != null) {
            job?.cancel()
            _state.update { it.copy(selected = null, preview = null, download = null, error = null, loading = false) }
            return true
        }
        val parent = s.path?.let { RemoteFilesClient.parentOf(it, s.root?.path) } ?: return false
        open(parent)
        return true
    }

    /** Fetches the selected file (once) and hands it to [use]: share or save. */
    fun withDownload(use: suspend (RemoteFileDownload) -> Unit) {
        val selected = _state.value.selected ?: return
        if (_state.value.busy) return
        viewModelScope.launch {
            _state.update { it.copy(busy = true) }
            try {
                val d = _state.value.download ?: files.download(selected.path).also { d -> _state.update { it.copy(download = d) } }
                use(d)
            } catch (e: Throwable) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                _state.update { it.copy(message = "Download failed: ${e.friendlyMessage()}") }
            } finally {
                _state.update { it.copy(busy = false) }
            }
        }
    }

    fun say(message: String) = _state.update { it.copy(message = message) }
    fun messageShown() = _state.update { it.copy(message = null) }

    private fun run(block: suspend () -> Unit) {
        job?.cancel()
        _state.update { it.copy(loading = true, error = null) }
        job = viewModelScope.launch {
            try {
                block()
            } catch (e: Throwable) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                _state.update { it.copy(loading = false, error = e.friendlyMessage()) }
            }
        }
    }

    companion object {
        const val MAX_IMAGE_BYTES = 20L * 1024 * 1024
    }
}

/**
 * Files on the gateway host. With [pickForChat] set (a chat controller key),
 * the preview offers "Add to chat", which hands `@file <path>` back to that
 * chat's composer and closes Files.
 */
@Composable
fun FilesScreen(path: String?, pickForChat: String?, sessionId: String?, onBack: () -> Unit) {
    val workspace = LocalWorkspace.current
    val vm = viewModel(key = "files-${workspace.connection.id}-$path-$pickForChat") {
        FilesViewModel(RemoteFilesClient.forConnection(workspace.resolved, sessionId), path)
    }
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri ->
        val d = state.download ?: return@rememberLauncherForActivityResult
        if (uri != null) scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openOutputStream(uri)?.use { it.write(d.bytes) } != null }.getOrDefault(false)
            }
            vm.say(if (ok) "Saved ${d.filename}" else "Couldn't save ${d.filename}")
        }
    }
    LaunchedEffect(state.message) {
        state.message?.let { snackbar.showSnackbar(it); vm.messageShown() }
    }
    val goBack = { if (!vm.back()) onBack() }
    BackHandler(enabled = state.selected != null || state.path?.let { RemoteFilesClient.parentOf(it, state.root?.path) } != null) { goBack() }

    HermesScaffold(
        title = state.selected?.name ?: "Files",
        subtitle = if (state.selected == null) state.path else state.preview?.let { previewSummary(it) },
        onBack = goBack,
        snackbarHostState = snackbar,
        // The preview's action row sits at the bottom edge, padded for the system area itself.
        ownsBottomEdge = state.selected != null,
        actions = { TooltipIconButton(Icons.Rounded.Refresh, "Refresh", vm::refresh, enabled = !state.loading) },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            val selected = state.selected
            when {
                state.error != null -> MessageState(
                    Icons.Rounded.FolderOpen,
                    if (selected == null) "Couldn't load files" else "Couldn't preview this file",
                    body = state.error,
                    actionLabel = "Try again",
                    onAction = vm::refresh,
                    isError = true,
                )
                selected != null -> FilePreview(
                    state,
                    onShare = { vm.withDownload { d -> shareDownload(context, d) } },
                    onSave = { vm.withDownload { d -> save.launch(d.filename) } },
                    onAddToChat = pickForChat?.let { key -> { FileReferences.offer(key, selected.path); onBack() } },
                )
                state.loading && state.entries.isEmpty() -> LoadingState()
                else -> FolderList(state, onOpenFolder = vm::open, onOpenFile = vm::openFile)
            }
        }
    }
}

private fun previewSummary(p: RemoteTextPreview): String =
    listOfNotNull(p.language.takeIf { it != "text" || !p.binary }, formatBytes(p.byteSize).takeIf { p.byteSize > 0 }).joinToString(" · ")

fun formatBytes(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> "%.1f KB".format(bytes / 1024.0)
    else -> "%.1f MB".format(bytes / (1024.0 * 1024))
}

@Composable
private fun FolderList(state: FilesUiState, onOpenFolder: (String) -> Unit, onOpenFile: (RemoteFileEntry) -> Unit) {
    val path = state.path ?: return
    LazyColumn(
        Modifier.fillMaxSize().widthIn(max = ReadableWidth.dp),
        contentPadding = PaddingValues(start = 16.dp, top = 0.dp, end = 16.dp).belowHeader(),
    ) {
        item(key = "crumbs") {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val crumbs = breadcrumbs(path, state.root?.path)
                crumbs.forEachIndexed { i, (label, target) ->
                    if (i > 0) Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton(onClick = { onOpenFolder(target) }, enabled = i < crumbs.lastIndex) { Text(label, maxLines = 1) }
                }
                state.root?.branch?.let { branch ->
                    Spacer(Modifier.size(8.dp))
                    AssistChip(onClick = {}, label = { Text(branch) }, enabled = false)
                }
            }
        }
        if (state.loading) {
            item(key = "loading") { Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { LoadingIndicator(Modifier.size(40.dp)) } }
        } else if (state.entries.isEmpty()) {
            item(key = "empty") {
                Box(Modifier.fillMaxWidth().heightIn(min = 320.dp)) {
                    MessageState(Icons.Rounded.FolderOpen, "This folder is empty", body = "There are no visible files in this server folder.")
                }
            }
        }
        if (!state.loading) itemsIndexed(state.entries, key = { _, e -> e.path }) { i, entry ->
            val shape = segmentShape(i, state.entries.size)
            Surface(
                onClick = { if (entry.isDirectory) onOpenFolder(entry.path) else onOpenFile(entry) },
                shape = shape,
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth().padding(bottom = 2.dp).clip(shape).animateItem(),
            ) {
                Row(Modifier.heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    val icon = when {
                        entry.isDirectory -> Icons.Rounded.Folder
                        RemoteFilesClient.isImage(entry.path, null) -> Icons.Rounded.Image
                        else -> Icons.Rounded.Description
                    }
                    Icon(icon, null, tint = if (entry.isDirectory) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.size(16.dp))
                    Text(entry.name, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (entry.isDirectory) Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun FilePreview(state: FilesUiState, onShare: () -> Unit, onSave: () -> Unit, onAddToChat: (() -> Unit)?) {
    val preview = state.preview
    val image = remember(state.download) {
        state.download?.takeIf { RemoteFilesClient.isImage(state.selected?.path.orEmpty(), it.mimeType) }?.bytes
            ?.let { runCatching { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() }.getOrNull() }
    }
    Column(Modifier.fillMaxSize().belowHeader().widthIn(max = ReadableWidth.dp).padding(horizontal = 16.dp)) {
        if (preview != null && (preview.truncated || preview.binary && image == null)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 8.dp)) {
                if (preview.truncated) AssistChip(onClick = {}, enabled = false, label = { Text("Preview truncated") })
                if (preview.binary && image == null) AssistChip(onClick = {}, enabled = false, label = { Text("Binary file") })
            }
        }
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainer,
            shape = MaterialTheme.shapes.extraLarge,
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) {
            when {
                state.loading -> LoadingState()
                image != null -> Image(image, contentDescription = state.selected?.name, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(12.dp))
                preview == null || preview.binary -> MessageState(
                    Icons.Rounded.Description, "No preview",
                    body = "Binary files can't be previewed. Share or save the file to open it.",
                )
                else -> SelectionContainer {
                    Text(
                        preview.text.ifEmpty { "(empty file)" },
                        style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).horizontalScroll(rememberScrollState()).padding(16.dp),
                    )
                }
            }
        }
        // Two or three labelled actions; a plain row (ButtonGroup must not fill the width).
        Row(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (state.busy) LoadingIndicator(Modifier.size(32.dp))
            OutlinedButton(onClick = onSave, enabled = !state.busy, shapes = ButtonDefaults.shapes()) {
                Icon(Icons.Rounded.Download, null, Modifier.size(ButtonDefaults.IconSize))
                Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                Text("Save")
            }
            FilledTonalButton(onClick = onShare, enabled = !state.busy, shapes = ButtonDefaults.shapes()) {
                Icon(Icons.Rounded.Share, null, Modifier.size(ButtonDefaults.IconSize))
                Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                Text("Share")
            }
            if (onAddToChat != null) {
                Button(onClick = onAddToChat, shapes = ButtonDefaults.shapes()) {
                    Icon(Icons.AutoMirrored.Rounded.NoteAdd, null, Modifier.size(ButtonDefaults.IconSize))
                    Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                    Text("Add to chat")
                }
            }
        }
    }
}

/** Writes the file to the app's cache and opens the share sheet on it through the FileProvider. */
private fun shareDownload(context: Context, d: RemoteFileDownload) {
    val dir = File(context.cacheDir, "shared").apply { mkdirs() }
    dir.listFiles()?.forEach { it.delete() } // Only the latest shared file is kept.
    val safeName = d.filename.replace(Regex("[\\\\/:*?\"<>|]"), "_").ifBlank { "file" }
    val file = File(dir, safeName).apply { writeBytes(d.bytes) }
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    val mime = d.mimeType ?: "application/octet-stream"
    val send = Intent(Intent.ACTION_SEND).apply {
        type = mime
        putExtra(Intent.EXTRA_STREAM, uri)
        clipData = ClipData.newRawUri(safeName, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(send, safeName))
}
