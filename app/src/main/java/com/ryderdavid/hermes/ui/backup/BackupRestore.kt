package com.ryderdavid.hermes.ui.backup

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ryderdavid.hermes.AppContainer
import com.ryderdavid.hermes.data.backup.ConfigBackupException
import com.ryderdavid.hermes.data.backup.ConfigBackupService
import com.ryderdavid.hermes.data.backup.ImportMode
import com.ryderdavid.hermes.ui.components.GroupRow
import com.ryderdavid.hermes.ui.components.ListGroup
import com.ryderdavid.hermes.ui.util.LocalAppContainer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

data class BackupUiState(val busy: Boolean = false, val status: String? = null, val error: String? = null)

/** Runs export and import off the screen's lifetime, so leaving Settings mid-way doesn't cut a write short. */
class BackupViewModel(private val container: AppContainer) : ViewModel() {
    private val service = ConfigBackupService(container)
    private val _state = MutableStateFlow(BackupUiState())
    val state: StateFlow<BackupUiState> = _state.asStateFlow()

    /** The chosen passphrase waits here (in memory only) while the save dialog is open. */
    private var pendingPassphrase: String? = null

    fun beginExport(passphrase: String) { pendingPassphrase = passphrase }

    fun export(context: Context, uri: Uri?) {
        val passphrase = pendingPassphrase
        pendingPassphrase = null
        if (uri == null || passphrase == null) return
        run {
            val contents = service.exportEncrypted(passphrase)
            withContext(Dispatchers.IO) {
                val out = context.contentResolver.openOutputStream(uri, "wt") ?: throw ConfigBackupException("That location could not be written.")
                out.use { it.write(contents.toByteArray(Charsets.UTF_8)) }
            }
            "Backup exported — ${displayName(context, uri) ?: "saved"}"
        }
    }

    /** Restores [contents]; [onFinished] gets null on success or the error to show beside the passphrase. */
    fun import(contents: String, passphrase: String, mode: ImportMode, onFinished: (String?) -> Unit) {
        _state.value = BackupUiState(busy = true)
        viewModelScope.launch {
            val error = try {
                _state.value = BackupUiState(status = service.importEncrypted(contents, passphrase, mode).summary)
                null
            } catch (e: ConfigBackupException) {
                e.message ?: "The backup could not be restored."
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                "The backup could not be restored."
            }
            if (error != null) _state.value = BackupUiState()
            onFinished(error)
        }
    }

    fun read(context: Context, uri: Uri, onRead: (String) -> Unit) {
        viewModelScope.launch {
            val text = runCatching {
                withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        // A real backup is a few kilobytes; refuse anything absurd.
                        val out = java.io.ByteArrayOutputStream()
                        val buffer = ByteArray(16 * 1024)
                        while (out.size() <= MAX_BYTES) {
                            val n = input.read(buffer)
                            if (n < 0) break
                            out.write(buffer, 0, n)
                        }
                        if (out.size() > MAX_BYTES) null else out.toString(Charsets.UTF_8.name())
                    }
                }
            }.getOrNull()
            if (text == null) _state.value = BackupUiState(error = "That file could not be read.") else onRead(text)
        }
    }

    private fun run(block: suspend () -> String) {
        _state.value = BackupUiState(busy = true)
        viewModelScope.launch {
            _state.value = try {
                BackupUiState(status = block())
            } catch (e: ConfigBackupException) {
                BackupUiState(error = e.message)
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                BackupUiState(error = "The backup could not be completed.")
            }
        }
    }

    private fun displayName(context: Context, uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        }
    }.getOrNull()

    private companion object {
        const val MAX_BYTES = 4 * 1024 * 1024
    }
}

/**
 * Settings → Backup & restore (Flutter `ConfigBackupCard`): export the
 * connections and settings to a passphrase-encrypted file through the
 * system's save dialog, or restore one, merging or replacing connections.
 */
@Composable
fun BackupRestoreGroup() {
    val container = LocalAppContainer.current
    val vm = viewModel(key = "config-backup") { BackupViewModel(container) }
    val state by vm.state.collectAsStateWithLifecycle()
    val context = androidx.compose.ui.platform.LocalContext.current
    var exportSheet by remember { mutableStateOf(false) }
    var importContents by remember { mutableStateOf<String?>(null) }

    val createDocument = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        vm.export(context, uri)
    }
    val openDocument = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.read(context, uri) { importContents = it }
    }

    ListGroup(title = "Backup & restore") {
        item {
            GroupRow(
                "Export backup",
                supporting = "Save your connections and settings to an encrypted file, then restore them after reinstalling or on another device.",
                icon = Icons.Rounded.UploadFile,
                onClick = if (state.busy) null else ({ exportSheet = true }),
            )
        }
        item {
            GroupRow(
                "Restore from backup",
                supporting = "Import a backup file made by this app or the Flutter Hermes app",
                icon = Icons.Rounded.Download,
                onClick = if (state.busy) null else ({ openDocument.launch(arrayOf("application/json", "text/plain", "application/octet-stream", "*/*")) }),
            )
        }
        if (state.busy || state.status != null || state.error != null) item {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 12.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                when {
                    state.busy -> {
                        LoadingIndicator(Modifier.size(32.dp))
                        Spacer(Modifier.width(12.dp))
                        Text("Working…", style = MaterialTheme.typography.bodyLarge)
                    }
                    state.error != null -> {
                        Icon(Icons.Rounded.ErrorOutline, null, tint = MaterialTheme.colorScheme.error)
                        Spacer(Modifier.width(12.dp))
                        Text(state.error!!, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                    }
                    else -> {
                        Icon(Icons.Rounded.CheckCircle, null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(12.dp))
                        Text(state.status!!, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    }

    if (exportSheet) {
        ExportPassphraseSheet(
            onDismiss = { exportSheet = false },
            onConfirm = { passphrase ->
                exportSheet = false
                vm.beginExport(passphrase)
                val stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH-mm-ss"))
                createDocument.launch("hermes-config-$stamp.json")
            },
        )
    }
    importContents?.let { contents ->
        ImportOptionsSheet(
            onDismiss = { importContents = null },
            onConfirm = { passphrase, mode, report ->
                vm.import(contents, passphrase, mode) { error -> if (error == null) importContents = null; report(error) }
            },
        )
    }
}

@Composable
private fun PassphraseField(value: String, onValueChange: (String) -> Unit, label: String, visible: Boolean, onToggle: (() -> Unit)?, imeAction: ImeAction, onDone: () -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = true,
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = imeAction, autoCorrectEnabled = false),
        keyboardActions = KeyboardActions(onDone = { onDone() }, onGo = { onDone() }),
        trailingIcon = onToggle?.let {
            {
                IconButton(onClick = it) {
                    Icon(if (visible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, if (visible) "Hide passphrase" else "Show passphrase")
                }
            }
        },
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth(),
    )
}

/** Asks for a passphrase twice, so a typo cannot lock the person out of their own backup. */
@Composable
private fun ExportPassphraseSheet(onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var passphrase by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    fun submit() {
        error = when {
            passphrase.isBlank() -> "Enter a passphrase."
            passphrase.length < 8 -> "Use at least 8 characters."
            passphrase != confirm -> "The two passphrases do not match."
            else -> null
        }
        if (error == null) onConfirm(passphrase)
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 24.dp).imePadding(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Protect this backup", style = MaterialTheme.typography.headlineSmallEmphasized)
            Text(
                "The file contains your API keys and dashboard password, so it is encrypted. Without this passphrase the backup cannot be restored.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            PassphraseField(passphrase, { passphrase = it; error = null }, "Passphrase", visible, { visible = !visible }, ImeAction.Next) {}
            PassphraseField(confirm, { confirm = it; error = null }, "Confirm passphrase", visible, null, ImeAction.Done, ::submit)
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onDismiss) { Text("Cancel") }
                Spacer(Modifier.weight(1f))
                Button(onClick = ::submit) {
                    Icon(Icons.Rounded.Lock, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Export")
                }
            }
        }
    }
}

@Composable
private fun ImportOptionsSheet(onDismiss: () -> Unit, onConfirm: (String, ImportMode, (String?) -> Unit) -> Unit) {
    var passphrase by remember { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }
    var mode by remember { mutableStateOf(ImportMode.Merge) }
    var error by remember { mutableStateOf<String?>(null) }
    var working by remember { mutableStateOf(false) }
    fun submit() {
        if (working) return
        if (passphrase.isBlank()) { error = "Enter the passphrase for this backup."; return }
        working = true
        // The sheet stays open on a wrong passphrase, so the file needn't be picked again.
        onConfirm(passphrase, mode) { failure -> working = false; error = failure }
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 24.dp).imePadding(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Restore configuration", style = MaterialTheme.typography.headlineSmallEmphasized)
            PassphraseField(passphrase, { passphrase = it; error = null }, "Passphrase", visible, { visible = !visible }, ImeAction.Done, ::submit)
            Column(Modifier.selectableGroup()) {
                listOf(
                    Triple(ImportMode.Merge, "Merge", "Add and update connections from the backup, keep the rest."),
                    Triple(ImportMode.Replace, "Replace", "Delete connections that are not in the backup."),
                ).forEach { (value, title, body) ->
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 56.dp)
                            .selectable(mode == value, role = Role.RadioButton, onClick = { mode = value })
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = mode == value, onClick = null)
                        Spacer(Modifier.width(16.dp))
                        Column {
                            Text(title, style = MaterialTheme.typography.titleMedium)
                            Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onDismiss) { Text("Cancel") }
                Spacer(Modifier.weight(1f))
                Button(onClick = ::submit, enabled = !working) {
                    if (working) LoadingIndicator(Modifier.size(18.dp)) else Icon(Icons.Rounded.Restore, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Restore")
                }
            }
        }
    }
}

/**
 * "Restore from backup" for the welcome page: on a fresh install Settings is
 * out of reach, and restoring there is the whole point of a backup.
 */
@Composable
fun RestoreFromBackupButton(modifier: Modifier = Modifier) {
    val container = LocalAppContainer.current
    val vm = viewModel(key = "config-backup") { BackupViewModel(container) }
    val state by vm.state.collectAsStateWithLifecycle()
    val context = androidx.compose.ui.platform.LocalContext.current
    var importContents by remember { mutableStateOf<String?>(null) }
    val openDocument = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.read(context, uri) { importContents = it }
    }
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(
            onClick = { openDocument.launch(arrayOf("application/json", "text/plain", "application/octet-stream", "*/*")) },
            enabled = !state.busy,
            modifier = Modifier.heightIn(min = 48.dp),
        ) {
            Icon(Icons.Rounded.Restore, null, Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Restore from backup")
        }
        if (state.busy) LoadingIndicator(Modifier.size(32.dp))
        state.error?.let {
            Text(
                it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
    }
    importContents?.let { contents ->
        ImportOptionsSheet(
            onDismiss = { importContents = null },
            onConfirm = { passphrase, mode, report ->
                vm.import(contents, passphrase, mode) { error -> if (error == null) importContents = null; report(error) }
            },
        )
    }
}
