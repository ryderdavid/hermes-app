package com.ryderdavid.hermes.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.CallSplit
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ryderdavid.hermes.BuildConfig
import com.ryderdavid.hermes.data.prefs.ClientPreferences
import com.ryderdavid.hermes.data.prefs.ClientSettings
import com.ryderdavid.hermes.data.update.AppRelease
import com.ryderdavid.hermes.data.update.AppUpdateService
import com.ryderdavid.hermes.data.update.UpdateOutcome
import com.ryderdavid.hermes.service.TurnNotifier
import com.ryderdavid.hermes.ui.components.GroupRow
import com.ryderdavid.hermes.ui.components.ListGroup
import com.ryderdavid.hermes.ui.components.SwitchRow
import kotlinx.coroutines.launch

/** The installed version as releases name it: the debug build's `-dev` suffix is not part of it. */
internal val installedVersion: String get() = BuildConfig.VERSION_NAME.removeSuffix("-dev")

/**
 * About → updates and links (Flutter `_AboutCard`): a manual check that
 * always answers, the check-on-launch switch, and the fork and upstream
 * repositories.
 */
@Composable
fun UpdatesGroup() {
    val context = LocalContext.current
    val prefs = remember { ClientPreferences(context) }
    val service = remember { AppUpdateService(prefs) }
    val settings by prefs.settings.collectAsStateWithLifecycle(initialValue = ClientSettings())
    val scope = rememberCoroutineScope()
    val uri = LocalUriHandler.current
    var checking by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var found by remember { mutableStateOf<AppRelease?>(null) }

    ListGroup(title = "Updates") {
        item {
            GroupRow(
                "Check for updates",
                supporting = status ?: "Version $installedVersion",
                icon = Icons.Rounded.SystemUpdate,
                trailing = { if (checking) LoadingIndicator(Modifier.size(32.dp)) else Icon(Icons.Rounded.Refresh, null) },
                onClick = if (checking) null else ({
                    checking = true
                    status = null
                    scope.launch {
                        // The manual path always asks GitHub and always answers.
                        val result = service.check(installedVersion, force = true)
                        checking = false
                        when (result.outcome) {
                            UpdateOutcome.UpdateAvailable -> found = result.release
                            UpdateOutcome.UpToDate -> status = "You’re on the latest version."
                            else -> status = "Couldn’t check for updates."
                        }
                    }
                }),
            )
        }
        item {
            SwitchRow(
                "Check for updates on launch", settings.checkUpdatesOnLaunch,
                { v -> scope.launch { prefs.setCheckUpdatesOnLaunch(v) } },
                supporting = "At most twice a day, from the fork's GitHub releases",
                icon = Icons.Rounded.NewReleases,
            )
        }
        item {
            GroupRow(
                "Upstream project", supporting = AppUpdateService.UPSTREAM_URL.removePrefix("https://"), icon = Icons.Rounded.CallSplit,
                trailing = { Icon(Icons.AutoMirrored.Rounded.OpenInNew, null) },
                onClick = { uri.openUri(AppUpdateService.UPSTREAM_URL) },
            )
        }
    }

    found?.let { release ->
        UpdateAvailableDialog(
            release,
            onDismiss = { found = null },
            onSkip = { scope.launch { service.skip(release.version) }; found = null },
        )
    }
}

/** The launch-time prompt: quiet when switched off, offline, skipped or current. Once per process. */
@Composable
fun LaunchUpdatePrompt() {
    val context = LocalContext.current
    val service = remember { AppUpdateService(ClientPreferences(context)) }
    val scope = rememberCoroutineScope()
    var release by remember { mutableStateOf<AppRelease?>(null) }
    LaunchedEffect(Unit) {
        if (launchChecked) return@LaunchedEffect
        launchChecked = true
        release = service.launchPromptRelease(installedVersion)
    }
    release?.let { r ->
        UpdateAvailableDialog(r, onDismiss = { release = null }, onSkip = { scope.launch { service.skip(r.version) }; release = null })
    }
}

private var launchChecked = false

@Composable
fun UpdateAvailableDialog(release: AppRelease, onDismiss: () -> Unit, onSkip: () -> Unit) {
    val uri = LocalUriHandler.current
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.SystemUpdate, null) },
        title = { Text("Update available") },
        text = {
            Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(release.label, style = MaterialTheme.typography.titleMedium)
                Text("Version ${release.version} · you have $installedVersion", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("A newer Hermes build is available on GitHub.", style = MaterialTheme.typography.bodyMedium)
                if (release.notes.isNotBlank()) {
                    Text(TurnNotifier.plainText(release.notes).take(600), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
        confirmButton = { TextButton(onClick = { uri.openUri(release.releaseUrl); onDismiss() }) { Text("View release") } },
        dismissButton = {
            androidx.compose.foundation.layout.Row {
                TextButton(onClick = onDismiss) { Text("Later") }
                TextButton(onClick = onSkip) { Text("Skip this version") }
            }
        },
    )
}
