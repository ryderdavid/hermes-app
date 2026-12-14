package com.ryderdavid.hermes.ui.settings

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.ryderdavid.hermes.BuildConfig
import com.ryderdavid.hermes.ui.components.GroupRow
import com.ryderdavid.hermes.ui.components.ListGroup

/** How this build of the app names itself: "Main", "Dev", "Dev build 7 · hc-a1b". */
fun channelLabel(channel: String, devBuild: Int, devBead: String): String = when {
    channel != "dev" -> "Main"
    devBuild <= 0 -> "Dev"
    devBead.isBlank() -> "Dev build $devBuild"
    else -> "Dev build $devBuild · $devBead"
}

/** This build's channel in words: "Main", "Dev build 7 · hc-a1b". */
fun ownChannelLabel(): String = channelLabel(BuildConfig.CHANNEL, BuildConfig.DEV_BUILD, BuildConfig.DEV_BEAD)

/** About → Channel: which channel this app is. */
@Composable
fun ChannelGroup() {
    val dev = BuildConfig.CHANNEL == "dev"
    ListGroup(title = "Channel") {
        item {
            GroupRow(
                ownChannelLabel(),
                supporting = if (dev) "A test build. It installs beside the main app and keeps its own data." else "The released app.",
                icon = if (dev) Icons.Rounded.Science else Icons.Rounded.Verified,
            )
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
        modifier = modifier.padding(start = 6.dp).semantics { contentDescription = "This is a ${ownChannelLabel()}. Open About." },
    ) {
        Row(Modifier.heightIn(min = 32.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1)
        }
    }
}
