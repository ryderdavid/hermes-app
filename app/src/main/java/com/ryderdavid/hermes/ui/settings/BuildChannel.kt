package com.ryderdavid.hermes.ui.improvements

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.Badge
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.NavKey
import com.ryderdavid.hermes.BuildConfig
import com.ryderdavid.hermes.data.selfbuild.Build
import com.ryderdavid.hermes.data.selfbuild.Channels
import com.ryderdavid.hermes.data.update.InstallState
import com.ryderdavid.hermes.data.update.InstallStatus
import com.ryderdavid.hermes.ui.components.GroupRow
import com.ryderdavid.hermes.ui.components.ListGroup
import com.ryderdavid.hermes.ui.navigation.ImprovementsRoute
import com.ryderdavid.hermes.ui.util.LocalAppContainer
import kotlinx.coroutines.flow.flowOf

/** This build's channel in words: "Main", "Dev build 7 · hc-a1b". */
fun ownChannelLabel(): String = channelLabel(BuildConfig.CHANNEL, BuildConfig.DEV_BUILD, BuildConfig.DEV_BEAD)

/** The build of this very app that a channel offers and this phone does not have yet, if any. */
fun ownUpdate(channels: Channels, selfPackage: String, installedVersion: String?): Build? =
    listOfNotNull(channels.app.dev.current, channels.app.stable.current).firstOrNull { build ->
        build.installable && build.apk?.packageName == selfPackage && installedVersion != null && build.version != installedVersion
    }

/**
 * About → Channel: which channel this app is, and, when the gateway has a newer build of this
 * same app, a one-tap update. Works without a server too (it then only names the channel).
 */
@Composable
fun ChannelGroup(onNavigate: ((NavKey) -> Unit)? = null) {
    val container = LocalAppContainer.current
    val context = LocalContext.current
    val workspace by container.workspace.collectAsStateWithLifecycle()
    val ws = workspace
    val supported by remember(ws) { ws?.selfBuild?.supported ?: flowOf(false) }.collectAsStateWithLifecycle(false)
    val channels by remember(ws) { ws?.selfBuild?.channels ?: flowOf(Channels()) }.collectAsStateWithLifecycle(Channels())
    val states by container.installer.states.collectAsStateWithLifecycle()
    val installed by container.installer.installed.collectAsStateWithLifecycle()
    val dev = BuildConfig.CHANNEL == "dev"
    val update = if (supported) ownUpdate(channels, context.packageName, installed[context.packageName]) else null
    ListGroup(title = "Channel") {
        item {
            GroupRow(
                ownChannelLabel(),
                supporting = if (dev) "A test build. It installs beside the main app and keeps its own data." else "The released app.",
                icon = if (dev) Icons.Rounded.Science else Icons.Rounded.Verified,
            )
        }
        if (update != null && ws != null) item {
            val state = states[update.id] ?: InstallState.Idle
            GroupRow(
                "Update to ${update.version}",
                supporting = when (state) {
                    is InstallState.Downloading -> state.fraction?.let { "Downloading ${(it * 100).toInt()}%" } ?: "Downloading"
                    InstallState.Verifying -> "Checking the build"
                    InstallState.AwaitingConfirmation -> "Confirm the install in Android's dialog"
                    InstallState.NeedsPermission -> "Android needs your OK before Hermes can install its own updates."
                    is InstallState.Failed -> state.reason
                    else -> firstNote(update.notes) ?: "The gateway has a newer build of this app."
                },
                icon = Icons.Rounded.SystemUpdate,
                trailing = {
                    when {
                        state.busy -> LoadingIndicator(Modifier.size(32.dp))
                        state == InstallState.NeedsPermission -> Button(
                            onClick = { runCatching { context.startActivity(container.installer.permissionIntent()) } },
                            shapes = ButtonDefaults.shapes(), modifier = Modifier.heightIn(min = 48.dp),
                        ) { Text("Allow") }
                        else -> Button(
                            onClick = { container.installer.clear(update.id); container.installer.install(update, ws.dashboard) },
                            shapes = ButtonDefaults.shapes(), modifier = Modifier.heightIn(min = 48.dp),
                        ) { Text(if (state is InstallState.Failed) "Try again" else "Update") }
                    }
                },
            )
        }
        if (supported && onNavigate != null) item {
            GroupRow("Improvements", supporting = "Dev builds, promoting to main and rolling back", icon = Icons.Rounded.AutoFixHigh, onClick = { onNavigate(ImprovementsRoute()) })
        }
    }
}

/** "Dev 7 · 2b8b0fa": the build and the commit it was made from. */
fun devMarkerLabel(build: Int, commit: String): String =
    listOfNotNull(if (build > 0) "Dev $build" else "Dev", commit.take(7).takeIf { it.isNotBlank() }).joinToString(" · ")

/** The small "Dev" mark a dev build wears on Home, so it is never mistaken for the main app. */
@Composable
fun DevMarker(onClick: () -> Unit, modifier: Modifier = Modifier) {
    if (BuildConfig.CHANNEL != "dev") return
    // The server is the line under the greeting, beside this mark; the mark adds build and commit.
    val label = devMarkerLabel(BuildConfig.DEV_BUILD, BuildConfig.DEV_COMMIT)
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.tertiaryContainer,
        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
        modifier = modifier.semantics { contentDescription = "This is a ${ownChannelLabel()}. Open About." },
    ) {
        Row(Modifier.heightIn(min = 32.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1)
        }
    }
}

/** The count of runs that wait on the person, as a badge; nothing when there are none. */
@Composable
fun NeedsYouBadge(count: Int) {
    if (count > 0) Badge(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary) { Text("$count") }
}
