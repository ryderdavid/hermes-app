package com.ryderdavid.hermes.ui.artifacts

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Html
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.ryderdavid.hermes.core.network.friendlyMessage
import com.ryderdavid.hermes.data.surfaces.HtmlArtifacts
import com.ryderdavid.hermes.data.surfaces.SurfaceDashboard
import com.ryderdavid.hermes.ui.surfaces.SurfaceWorkspaceDialog
import com.ryderdavid.hermes.ui.util.LocalWorkspace
import com.ryderdavid.hermes.ui.webhost.ArtifactHtml
import com.ryderdavid.hermes.ui.webhost.ArtifactWebView

/** A card for each `MEDIA:` HTML file in an assistant reply; nothing when there is none. */
@Composable
fun HtmlArtifactCards(text: String, modifier: Modifier = Modifier) {
    val paths = remember(text) { HtmlArtifacts.paths(text) }
    if (paths.isEmpty()) return
    Column(modifier.fillMaxWidth().padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        paths.forEach { HtmlArtifactCard(it) }
    }
}

@Composable
fun HtmlArtifactCard(path: String, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    val name = HtmlArtifacts.fileName(path)
    OutlinedCard(modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 64.dp).clickable(onClickLabel = "Open preview") { open = true }.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.Html, null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("HTML page · tap to preview offline", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    if (open) {
        SurfaceWorkspaceDialog(name, onDismiss = { open = false }) {
            HtmlArtifactFullView(path, Modifier.fillMaxSize())
        }
    }
}

/**
 * The page the model wrote, downloaded through the dashboard and shown in
 * the T2 artifact view: scripts run, but it reaches no network, opens no
 * link and talks to no bridge.
 */
@Composable
fun HtmlArtifactFullView(path: String, modifier: Modifier = Modifier) {
    val workspace = LocalWorkspace.current
    var html by remember(path) { mutableStateOf<String?>(null) }
    var error by remember(path) { mutableStateOf<String?>(null) }
    LaunchedEffect(path) {
        try {
            val bytes = SurfaceDashboard(workspace).download(path, null, ArtifactHtml.MAX_BYTES)
            html = bytes.toString(Charsets.UTF_8)
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            error = e.friendlyMessage()
        }
    }
    Box(modifier) {
        when {
            error != null -> Text("Couldn't open $path: $error", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(24.dp))
            html == null -> LoadingIndicator(Modifier.align(Alignment.Center))
            else -> ArtifactPage(html!!, Modifier.fillMaxSize())
        }
    }
}

@Composable
private fun ArtifactPage(html: String, modifier: Modifier) {
    val context = LocalContext.current
    val page = remember { ArtifactWebView(context) }
    DisposableEffect(page) { onDispose { page.destroy() } }
    LaunchedEffect(html) { page.load(html) }
    AndroidView(factory = { page.view }, modifier = modifier)
}
