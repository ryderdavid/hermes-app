package com.ryderdavid.hermes.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ryderdavid.hermes.data.providers.ProviderAccount
import com.ryderdavid.hermes.data.providers.ProviderAccountsClient
import com.ryderdavid.hermes.data.providers.ProviderKey
import com.ryderdavid.hermes.data.providers.SignInStart
import com.ryderdavid.hermes.data.workspace.Workspace
import com.ryderdavid.hermes.ui.components.GroupRow
import com.ryderdavid.hermes.ui.components.HermesScaffold
import com.ryderdavid.hermes.ui.components.HermesTextField
import com.ryderdavid.hermes.ui.components.ListGroup
import com.ryderdavid.hermes.ui.components.LoadContent
import com.ryderdavid.hermes.ui.components.LoadViewModel
import com.ryderdavid.hermes.ui.components.belowHeader
import com.ryderdavid.hermes.ui.util.LocalWorkspace
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class ProvidersData(val accounts: List<ProviderAccount>, val keys: List<ProviderKey>)

/** A sign-in in progress: what to show, and what came of it. */
data class SignInState(val account: ProviderAccount, val start: SignInStart? = null, val status: String = "starting", val message: String? = null)

class ProvidersViewModel(workspace: Workspace) : LoadViewModel<ProvidersData>({
    val client = ProviderAccountsClient(workspace.dashboard)
    coroutineScope {
        val accounts = async { client.accounts() }
        val keys = async { client.keys() }
        ProvidersData(accounts.await(), keys.await())
    }
}) {
    private val client = ProviderAccountsClient(workspace.dashboard)
    private var pollJob: Job? = null
    var signIn by mutableStateOf<SignInState?>(null)
        private set
    var message by mutableStateOf<String?>(null)

    fun beginSignIn(account: ProviderAccount) {
        signIn = SignInState(account)
        pollJob?.cancel()
        pollJob = viewModelScope.launch {
            val start = try {
                client.start(account.id)
            } catch (e: Throwable) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                signIn = SignInState(account, status = "error", message = e.message ?: "Hermes could not start the sign-in")
                return@launch
            }
            signIn = SignInState(account, start, "pending")
            if (start.flow == "pkce") return@launch // waits for the pasted code
            while (isActive) {
                val poll = runCatching { client.poll(account.id, start.sessionId) }.getOrNull()
                if (poll == null) { delay(2_000); continue }
                if (poll.status != "pending") {
                    signIn = signIn?.copy(status = poll.status, message = poll.message)
                    if (poll.status == "approved") { message = "Signed in to ${account.name}"; refresh() }
                    return@launch
                }
            }
        }
    }

    fun submitCode(code: String) {
        val s = signIn ?: return
        val start = s.start ?: return
        signIn = s.copy(status = "submitting")
        viewModelScope.launch {
            val result = runCatching { client.submit(s.account.id, start.sessionId, code.trim()) }
            val poll = result.getOrNull()
            signIn = s.copy(status = poll?.status ?: "error", message = poll?.message ?: result.exceptionOrNull()?.message)
            if (poll?.status == "approved") { message = "Signed in to ${s.account.name}"; refresh() }
        }
    }

    fun closeSignIn() {
        pollJob?.cancel()
        val s = signIn
        signIn = null
        if (s?.start != null && s.status != "approved") viewModelScope.launch { client.cancel(s.start.sessionId) }
    }

    fun disconnect(account: ProviderAccount) = mutate {
        client.disconnect(account.id)
        message = "Signed out of ${account.name}"
    }

    fun saveKey(key: ProviderKey, value: String) = mutate {
        client.saveKey(key.envVar, value)
        message = "${key.label} key saved"
    }

    fun removeKey(key: ProviderKey) = mutate {
        client.removeKey(key.envVar)
        message = "${key.label} key removed"
    }
}

/**
 * Settings → Providers and sign-ins: subscription sign-ins (ChatGPT/Codex and other device-code
 * or browser logins) and model-provider API keys, saved on the Hermes server through the stock
 * dashboard. Logins Hermes only allows from a terminal (Claude) show the command to run there.
 */
@Composable
fun ProvidersScreen(onBack: () -> Unit) {
    val workspace = LocalWorkspace.current
    val vm = viewModel(key = "providers-${workspace.connection.id}") { ProvidersViewModel(workspace) }
    val state by vm.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var editingKey by remember { mutableStateOf<ProviderKey?>(null) }
    var terminalFor by remember { mutableStateOf<ProviderAccount?>(null) }
    var confirmSignOut by remember { mutableStateOf<ProviderAccount?>(null) }

    LaunchedEffect(vm.message) { vm.message?.let { snackbar.showSnackbar(it); vm.message = null } }
    LaunchedEffect(state.error, state.data) {
        if (state.data != null) state.error?.let { snackbar.showSnackbar(it); vm.clearError() }
    }

    HermesScaffold(title = "Providers and sign-ins", subtitle = workspace.connection.label, onBack = onBack, snackbarHostState = snackbar) { padding ->
        LoadContent(state, vm::refresh, Modifier.padding(padding)) { data ->
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 120.dp).belowHeader(),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                item {
                    Text(
                        "Sign-ins and keys are saved on ${workspace.connection.label}, not on this phone. Every chat on that server can use them.",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }
                item {
                    ListGroup(title = "Subscriptions") {
                        data.accounts.sortedWith(compareBy({ !it.signedIn }, { !it.canSignInHere })).forEach { a ->
                            item {
                                GroupRow(
                                    a.name,
                                    supporting = when {
                                        a.signedIn -> listOfNotNull("Signed in", a.detail).joinToString(" · ")
                                        a.canSignInHere -> "Not signed in · tap to sign in"
                                        else -> "Sign in from the server's terminal · tap for the command"
                                    },
                                    icon = if (a.canSignInHere) Icons.Rounded.AccountCircle else Icons.Rounded.Terminal,
                                    trailing = if (a.signedIn) ({ Icon(Icons.Rounded.CheckCircle, null, tint = MaterialTheme.colorScheme.primary) }) else null,
                                    onClick = {
                                        when {
                                            a.signedIn && a.disconnectable -> confirmSignOut = a
                                            a.signedIn -> terminalFor = a
                                            a.canSignInHere -> vm.beginSignIn(a)
                                            else -> terminalFor = a
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
                item {
                    ListGroup(title = "API keys") {
                        data.keys.forEach { k ->
                            item {
                                GroupRow(
                                    k.label,
                                    supporting = if (k.isSet) "${k.envVar} · ${k.preview ?: "set"}" else "${k.envVar} · not set",
                                    icon = Icons.Rounded.Key,
                                    trailing = if (k.isSet) ({ Icon(Icons.Rounded.CheckCircle, null, tint = MaterialTheme.colorScheme.primary) }) else null,
                                    onClick = { editingKey = k },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    vm.signIn?.let { SignInDialog(it, onSubmit = vm::submitCode, onRetry = { vm.beginSignIn(it.account) }, onClose = vm::closeSignIn) }
    editingKey?.let { k ->
        KeyDialog(k, onSave = { v -> vm.saveKey(k, v); editingKey = null }, onRemove = { vm.removeKey(k); editingKey = null }, onClose = { editingKey = null })
    }
    terminalFor?.let { a -> TerminalDialog(a) { terminalFor = null } }
    confirmSignOut?.let { a ->
        AlertDialog(
            onDismissRequest = { confirmSignOut = null },
            title = { Text("Sign out of ${a.name}?") },
            text = { Text("Hermes on ${workspace.connection.label} stops using this account until you sign in again.") },
            confirmButton = { TextButton(onClick = { vm.disconnect(a); confirmSignOut = null }) { Text("Sign out") } },
            dismissButton = { TextButton(onClick = { confirmSignOut = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun SignInDialog(s: SignInState, onSubmit: (String) -> Unit, onRetry: () -> Unit, onClose: () -> Unit) {
    val uri = LocalUriHandler.current
    val clipboard = LocalClipboardManager.current
    var code by remember(s.start?.sessionId) { mutableStateOf("") }
    val start = s.start
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Sign in to ${s.account.name}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                when {
                    s.status == "approved" -> Text("Signed in. Hermes saved its own login on the server.")
                    s.status == "starting" || start == null && s.status != "error" -> LinearWavyProgressIndicator(Modifier.fillMaxWidth())
                    s.status in setOf("error", "denied", "expired", "cancelled") ->
                        Text(s.message ?: "The sign-in ended (${s.status}).", color = MaterialTheme.colorScheme.error)
                    start?.flow == "pkce" -> {
                        Text("Open the sign-in page, approve, then paste the code it shows (or the whole address it lands on).")
                        HermesTextField(code, { code = it }, label = { Text("Code") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        if (s.status == "submitting") LinearWavyProgressIndicator(Modifier.fillMaxWidth())
                    }
                    else -> {
                        Text("Open the sign-in page and enter this code:")
                        SelectionContainer {
                            Text(start?.userCode ?: "", style = MaterialTheme.typography.headlineMediumEmphasized, fontFamily = FontFamily.Monospace)
                        }
                        Text("Waiting for you to approve…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        LinearWavyProgressIndicator(Modifier.fillMaxWidth())
                    }
                }
            }
        },
        confirmButton = {
            when {
                s.status == "approved" -> TextButton(onClick = onClose) { Text("Done") }
                s.status in setOf("error", "denied", "expired", "cancelled") -> TextButton(onClick = onRetry) { Text("Try again") }
                start?.flow == "pkce" && code.isNotBlank() -> TextButton(onClick = { onSubmit(code) }) { Text("Submit") }
                start?.url != null -> TextButton(onClick = {
                    start.userCode?.let { clipboard.setText(AnnotatedString(it)) }
                    runCatching { uri.openUri(start.url) }
                }) { Text(if (start.userCode != null) "Copy code and open" else "Open sign-in page") }
            }
        },
        dismissButton = { if (s.status != "approved") TextButton(onClick = onClose) { Text("Cancel") } },
    )
}

@Composable
private fun KeyDialog(k: ProviderKey, onSave: (String) -> Unit, onRemove: () -> Unit, onClose: () -> Unit) {
    val uri = LocalUriHandler.current
    var value by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(k.label) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    if (k.isSet) "A key is saved (${k.preview ?: k.envVar}). Paste a new one to replace it." else "Paste an API key. Hermes saves it as ${k.envVar} on the server.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                HermesTextField(
                    value, { value = it }, label = { Text(k.envVar) }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth(),
                )
                k.url?.takeIf { it.startsWith("https://") }?.let { url ->
                    TextButton(onClick = { runCatching { uri.openUri(url) } }) { Text("Get a key") }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(value) }, enabled = value.isNotBlank()) { Text("Save") } },
        dismissButton = {
            if (k.isSet) TextButton(onClick = onRemove) { Text("Remove", color = MaterialTheme.colorScheme.error) }
            else TextButton(onClick = onClose) { Text("Cancel") }
        },
    )
}

@Composable
private fun TerminalDialog(a: ProviderAccount, onClose: () -> Unit) {
    val clipboard = LocalClipboardManager.current
    val command = a.cliCommand ?: "hermes auth add ${a.id}"
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(a.name) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    if (a.signedIn) a.disconnectHint ?: "Signed in. Manage this login from the server's terminal."
                    else "Hermes only lets you sign in to this one from a terminal on the server. Run:",
                )
                SelectionContainer { Text(command, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodyLarge) }
                if (!a.signedIn) Text("Then pull to refresh this page.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = { TextButton(onClick = { clipboard.setText(AnnotatedString(command)); onClose() }) { Text("Copy command") } },
        dismissButton = { TextButton(onClick = onClose) { Text("Close") } },
    )
}
