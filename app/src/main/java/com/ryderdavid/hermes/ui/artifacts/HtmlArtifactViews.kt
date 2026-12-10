package com.ryderdavid.hermes.ui.artifacts

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Html
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ryderdavid.hermes.core.network.friendlyMessage
import com.ryderdavid.hermes.data.surfaces.HtmlArtifacts
import com.ryderdavid.hermes.data.surfaces.SurfaceDashboard
import com.ryderdavid.hermes.ui.surfaces.SurfaceWorkspaceDialog
import com.ryderdavid.hermes.ui.util.LocalWorkspace
import com.ryderdavid.hermes.ui.webhost.ArtifactHtml
import com.ryderdavid.hermes.ui.webhost.ArtifactWebView
import com.ryderdavid.hermes.ui.webhost.HostedView

private val InlinePreviewShape = RoundedCornerShape(24.dp)
private val InlinePreviewHeight = 380.dp

/** A live inline preview for each `MEDIA:` HTML file in a finished assistant reply. */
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
    val workspace = LocalWorkspace.current
    val name = remember(path) { HtmlArtifacts.fileName(path) }
    val darkTheme = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    var html by remember(path, workspace.connection.id) { mutableStateOf<String?>(null) }
    var error by remember(path, workspace.connection.id) { mutableStateOf<String?>(null) }
    var reloadKey by remember(path, workspace.connection.id) { mutableIntStateOf(0) }
    var open by remember(path) { mutableStateOf(false) }

    LaunchedEffect(path, workspace.connection.id, reloadKey) {
        error = null
        // Scrolling a preview out of the list and back must not download it again.
        val cacheKey = workspace.connection.id + "\n" + path
        if (reloadKey == 0) InlinePreviewCache.get(cacheKey)?.let { html = it; return@LaunchedEffect }
        try {
            val bytes = SurfaceDashboard(workspace).download(path, null, ArtifactHtml.MAX_BYTES)
            html = bytes.toString(Charsets.UTF_8).also { InlinePreviewCache.put(cacheKey, it) }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            error = e.friendlyMessage()
        }
    }

    when {
        html != null -> {
            Surface(
                modifier = modifier.fillMaxWidth().height(InlinePreviewHeight),
                shape = InlinePreviewShape,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
            ) {
                Box(Modifier.fillMaxSize()) {
                    ArtifactPage(
                        html = html!!,
                        darkTheme = darkTheme,
                        inline = true,
                        modifier = Modifier.fillMaxSize(),
                    )
                    // In the chat the page is something to look at, not to operate: a touch on it
                    // would fight the list for the scroll. The whole preview opens the full view.
                    Box(
                        Modifier
                            .fillMaxSize()
                            .clickable(onClickLabel = "Open $name", role = androidx.compose.ui.semantics.Role.Button) { open = true },
                    )
                    FilledTonalIconButton(
                        onClick = { open = true },
                        modifier = Modifier.align(Alignment.TopEnd).padding(10.dp),
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f),
                            contentColor = MaterialTheme.colorScheme.onSurface,
                        ),
                    ) {
                        Icon(Icons.Rounded.OpenInFull, contentDescription = "Expand $name")
                    }
                }
            }
        }
        error != null -> {
            OutlinedCard(modifier.fillMaxWidth(), shape = InlinePreviewShape) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 64.dp)
                        .clickable(onClickLabel = "Retry preview") { reloadKey++ }
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.Html, null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            error ?: "Couldn't load preview · tap to retry",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Icon(Icons.Rounded.Refresh, "Retry", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        else -> {
            Surface(
                modifier = modifier.fillMaxWidth().height(120.dp),
                shape = InlinePreviewShape,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f)),
            ) {
                Column(
                    Modifier.fillMaxSize().padding(16.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    LoadingIndicator(Modifier.size(32.dp))
                    Spacer(Modifier.height(8.dp))
                    Text(
                        name,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }

    if (open) {
        SurfaceWorkspaceDialog(name, onDismiss = { open = false }) {
            HtmlArtifactFullView(path, Modifier.fillMaxSize(), initialHtml = html)
        }
    }
}

/**
 * The page the model wrote, downloaded through the dashboard and shown in
 * the T2 artifact view: scripts run, but it reaches no network, opens no
 * link and talks to no bridge.
 */
@Composable
fun HtmlArtifactFullView(path: String, modifier: Modifier = Modifier, initialHtml: String? = null) {
    val workspace = LocalWorkspace.current
    val darkTheme = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    var html by remember(path, initialHtml) { mutableStateOf(initialHtml) }
    var error by remember(path) { mutableStateOf<String?>(null) }
    LaunchedEffect(path, initialHtml) {
        if (html != null) return@LaunchedEffect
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
            else -> ArtifactPage(html!!, darkTheme = darkTheme, inline = false, modifier = Modifier.fillMaxSize())
        }
    }
}

@Composable
private fun ArtifactPage(html: String, darkTheme: Boolean, inline: Boolean, modifier: Modifier) {
    val context = LocalContext.current
    val page = remember(inline) { ArtifactWebView(context, inline = inline) }
    DisposableEffect(page) { onDispose { page.destroy() } }
    LaunchedEffect(html, darkTheme) { page.load(html, darkTheme = darkTheme) }
    HostedView(page.view, modifier = modifier)
}

/** The last few pages previewed in chats, kept in memory so a preview that scrolls back into view shows at once. */
private object InlinePreviewCache {
    private const val MAX_ENTRIES = 8
    private const val MAX_CHARS = 2_000_000
    private val pages = object : LinkedHashMap<String, String>(MAX_ENTRIES, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean = size > MAX_ENTRIES
    }
    @Synchronized fun get(key: String): String? = pages[key]
    @Synchronized fun put(key: String, html: String) {
        if (html.length <= MAX_CHARS) pages[key] = html
    }
}
