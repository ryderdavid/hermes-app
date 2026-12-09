package com.ryderdavid.hermes.ui.artifacts

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ryderdavid.hermes.data.surfaces.MockPayload
import com.ryderdavid.hermes.data.surfaces.SurfaceEnvelope
import com.ryderdavid.hermes.ui.surfaces.SurfaceWorkspaceDialog
import com.ryderdavid.hermes.ui.webhost.HostPage
import com.ryderdavid.hermes.ui.webhost.HostedView
import com.ryderdavid.hermes.ui.webhost.TrustedHost
import com.ryderdavid.hermes.ui.webhost.rememberPooledHost
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

private val PACK_LABELS = mapOf("android-m3e" to "Android", "ios-26" to "iOS", "macos-26" to "macOS", "web-saas" to "Web")
private val WIDTHS = listOf("compact", "medium", "expanded")

@Composable
private fun rememberMockAccent(): JsonObject {
    val c = MaterialTheme.colorScheme
    return remember(c) {
        buildJsonObject {
            put("primary", vegaHex(c.primary)); put("on_primary", vegaHex(c.onPrimary)); put("board", vegaHex(c.surfaceContainerLow))
            put("on_surface_variant", vegaHex(c.onSurfaceVariant)); put("outline_variant", vegaHex(c.outlineVariant))
        }
    }
}

@Composable
private fun RenderMock(host: TrustedHost, envelope: SurfaceEnvelope, payload: MockPayload, pack: String, state: String, width: String, onError: (String?) -> Unit) {
    val ready by host.ready.collectAsStateWithLifecycle()
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val accent = rememberMockAccent()
    LaunchedEffect(host, ready, envelope.revision, pack, state, width, dark, accent) {
        if (!ready) return@LaunchedEffect
        onError(null)
        host.send(MockPayload.renderMessage(envelope.surfaceId, envelope.revision, payload, pack, state, width, dark, accent))
    }
    LaunchedEffect(host) {
        host.messages.collect { m -> if (m.type == "error") onError((m.fields["message"] as? JsonPrimitive)?.content) }
    }
}

/**
 * A UI mock (the `mock` renderer) in the transcript: drawn at compact width
 * by a pooled MockStudio page that takes no touch, and a tap opens the
 * studio with its pack, state and width choices.
 */
@Composable
fun MockStudioCard(envelope: SurfaceEnvelope, modifier: Modifier = Modifier) {
    val payload = remember(envelope.payload) { MockPayload.parse(envelope.payload) }
    if (payload == null) {
        Text(envelope.fallbackText.ifEmpty { "This mock could not be read." }, style = MaterialTheme.typography.bodyMedium, modifier = modifier)
        return
    }
    var open by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val host = rememberPooledHost(HostPage.MockStudio)
    val failed by host.failed.collectAsStateWithLifecycle()
    RenderMock(host, envelope, payload, payload.pack, "populated", "compact") { error = it }
    Column(modifier.fillMaxWidth()) {
        if (failed || error != null) {
            Text(envelope.fallbackText.ifEmpty { "The mock could not be drawn." }, style = MaterialTheme.typography.bodyMedium)
        } else {
            Box(Modifier.fillMaxWidth().height(420.dp).clip(MaterialTheme.shapes.medium)) {
                HostedView(host.webView.view, Modifier.matchParentSize())
                Box(
                    Modifier.matchParentSize()
                        .semantics { contentDescription = envelope.fallbackText.ifEmpty { "UI mock" } }
                        .clickable(onClickLabel = "Open mock studio") { open = true },
                )
            }
        }
        Text(
            payload.targets.joinToString(" · ") { PACK_LABELS[it] ?: it } + " · tap to open the studio",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 6.dp),
        )
    }
    if (open) {
        SurfaceWorkspaceDialog(envelope.title.ifEmpty { "Mock" }, onDismiss = { open = false }) {
            MockStudioWorkspace(envelope, payload, Modifier.fillMaxSize())
        }
    }
}

/** The studio: one page of its own, with the pack, state and width the owner picks. */
@Composable
fun MockStudioWorkspace(envelope: SurfaceEnvelope, payload: MockPayload, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val host = remember { TrustedHost(context, HostPage.MockStudio).also { it.load() } }
    DisposableEffect(host) { onDispose { host.destroy() } }
    var pack by remember { mutableStateOf(payload.pack) }
    var state by remember { mutableStateOf("populated") }
    var width by remember { mutableStateOf("compact") }
    var error by remember { mutableStateOf<String?>(null) }
    RenderMock(host, envelope, payload, pack, state, width) { error = it }
    Column(modifier) {
        ChipRow(payload.targets, pack, { PACK_LABELS[it] ?: it }) { pack = it }
        ChipRow(MockPayload.STATES, state, { it.replaceFirstChar(Char::uppercase) }) { state = it }
        ChipRow(WIDTHS, width, { it.replaceFirstChar(Char::uppercase) }) { width = it }
        error?.let { Text("The studio reported a problem ($it).", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(16.dp)) }
        Box(Modifier.fillMaxWidth().weight(1f)) { HostedView(host.webView.view, Modifier.matchParentSize()) }
    }
}

@Composable
private fun ChipRow(options: List<String>, selected: String, label: (String) -> String, onSelect: (String) -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEach { o -> FilterChip(selected = o == selected, onClick = { onSelect(o) }, label = { Text(label(o)) }) }
    }
}
