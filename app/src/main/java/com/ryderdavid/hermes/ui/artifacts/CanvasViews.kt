package com.ryderdavid.hermes.ui.artifacts

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ryderdavid.hermes.core.network.RpcException
import com.ryderdavid.hermes.data.surfaces.CanvasOps
import com.ryderdavid.hermes.data.surfaces.CanvasPayload
import com.ryderdavid.hermes.data.surfaces.CanvasRpc
import com.ryderdavid.hermes.data.surfaces.SurfaceActionOutcome
import com.ryderdavid.hermes.data.surfaces.SurfaceEntry
import com.ryderdavid.hermes.data.surfaces.SurfaceEnvelope
import com.ryderdavid.hermes.ui.surfaces.LocalChatComposer
import com.ryderdavid.hermes.ui.surfaces.SurfaceEnv
import com.ryderdavid.hermes.ui.surfaces.SurfaceWorkspaceDialog
import com.ryderdavid.hermes.ui.surfaces.rememberReducedMotion
import com.ryderdavid.hermes.ui.theme.LocalHermesColors
import com.ryderdavid.hermes.ui.webhost.HostPage
import com.ryderdavid.hermes.ui.webhost.HostedView
import com.ryderdavid.hermes.ui.webhost.TrustedHost
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import java.util.UUID
import kotlin.math.max
import kotlin.math.min

/** The page's `theme` message body (contract section 4) from the Compose colour scheme. */
@Composable
fun rememberCanvasTheme(): JsonObject {
    val c = MaterialTheme.colorScheme
    val h = LocalHermesColors.current
    val scale = LocalDensity.current.fontScale
    val reduceMotion = rememberReducedMotion()
    return remember(c, h, scale, reduceMotion) {
        buildJsonObject {
            put("dark", c.surface.luminance() < 0.5f)
            put("text_scale", scale)
            put("reduce_motion", reduceMotion)
            put("colors", buildJsonObject {
                put("surface", vegaHex(c.surface)); put("surface_container", vegaHex(c.surfaceContainer))
                put("on_surface", vegaHex(c.onSurface)); put("on_surface_variant", vegaHex(c.onSurfaceVariant))
                put("outline", vegaHex(c.outline)); put("primary", vegaHex(c.primary)); put("on_primary", vegaHex(c.onPrimary))
                put("ok", vegaHex(h.success)); put("warn", vegaHex(h.warning)); put("bad", vegaHex(c.error)); put("info", vegaHex(c.tertiary))
                put("surface_container_high", vegaHex(c.surfaceContainerHigh))
                put("primary_container", vegaHex(c.primaryContainer)); put("on_primary_container", vegaHex(c.onPrimaryContainer))
                put("secondary_container", vegaHex(c.secondaryContainer)); put("on_secondary_container", vegaHex(c.onSecondaryContainer))
            })
        }
    }
}

/**
 * A canvas card in the transcript: a native, read-only preview of the
 * document (boxes, notes and arrows at their saved places), and a tap
 * opens the canvas page in a workspace to edit it.
 */
@Composable
fun CanvasCard(entry: SurfaceEntry, envelope: SurfaceEnvelope, env: SurfaceEnv, editable: Boolean, modifier: Modifier = Modifier) {
    val payload = remember(envelope.payload) { CanvasPayload.parse(envelope.payload) }
    var open by remember { mutableStateOf(false) }
    if (payload == null) {
        Text(envelope.fallbackText.ifEmpty { "This canvas could not be read." }, style = MaterialTheme.typography.bodyMedium, modifier = modifier)
        return
    }
    Column(modifier.fillMaxWidth()) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainer,
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier.fillMaxWidth().aspectRatio(1.6f).clip(MaterialTheme.shapes.medium)
                .semantics { contentDescription = envelope.fallbackText.ifEmpty { "Canvas with ${payload.nodes.size} elements" } }
                .clickable(onClickLabel = "Open canvas") { open = true },
        ) { CanvasPreview(payload, Modifier.fillMaxSize().padding(8.dp)) }
        Text(
            "${payload.nodes.size} elements · ${payload.edges.size} links · tap to open",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 6.dp),
        )
    }
    // The chat's own composer, when this card sits in a chat.
    val chatComposer = LocalChatComposer.current
    if (open) {
        SurfaceWorkspaceDialog(envelope.title.ifEmpty { "Canvas" }, onDismiss = { open = false }) {
            CanvasWorkspace(envelope.surfaceId, env, editable, Modifier.fillMaxWidth().weight(1f))
            // The chat's composer stays under the canvas: talk to Hermes without leaving it.
            if (chatComposer != null) {
                Box(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 10.dp), contentAlignment = Alignment.Center) {
                    chatComposer(Modifier)
                }
            }
        }
    }
}

/** The document drawn to fit: nodes as rounded boxes, edges as lines between their centres. */
@Composable
fun CanvasPreview(payload: CanvasPayload, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val h = LocalHermesColors.current
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.labelSmall.copy(color = scheme.onSurface)
    Canvas(modifier) {
        val nodes = payload.nodes
        if (nodes.isEmpty()) return@Canvas
        val minX = nodes.minOf { it.x }; val minY = nodes.minOf { it.y }
        val maxX = nodes.maxOf { it.x + it.w }; val maxY = nodes.maxOf { it.y + it.h }
        val scale = min(size.width / max(maxX - minX, 1.0), size.height / max(maxY - minY, 1.0)).toFloat().coerceAtMost(1.5f)
        val dx = (size.width - (maxX - minX).toFloat() * scale) / 2
        val dy = (size.height - (maxY - minY).toFloat() * scale) / 2
        fun tl(x: Double, y: Double) = Offset(dx + ((x - minX) * scale).toFloat(), dy + ((y - minY) * scale).toFloat())
        val byId = nodes.associateBy { it.id }
        payload.edges.forEach { e ->
            val a = byId[e.source] ?: return@forEach
            val b = byId[e.target] ?: return@forEach
            drawLine(scheme.outline, tl(a.x + a.w / 2, a.y + a.h / 2), tl(b.x + b.w / 2, b.y + b.h / 2), 1.5f)
        }
        nodes.sortedBy { if (it.kind == "group") 0 else 1 }.forEach { n ->
            val o = tl(n.x, n.y)
            val sz = Size((n.w * scale).toFloat(), (n.h * scale).toFloat())
            val fill = when {
                n.kind == "group" -> scheme.surfaceContainerHigh.copy(alpha = 0.5f)
                n.kind == "note" -> scheme.tertiaryContainer
                n.tone == "ok" -> h.successContainer
                n.tone == "warn" -> h.warningContainer
                n.tone == "bad" -> scheme.errorContainer
                n.tone == "info" -> scheme.primaryContainer
                else -> scheme.surfaceContainerHighest
            }
            val r = CornerRadius(if (n.shape == "pill") sz.height / 2 else 6.dp.toPx() * scale)
            drawRoundRect(fill, o, sz, r)
            drawRoundRect(scheme.outlineVariant, o, sz, r, style = Stroke(1f))
            if (n.label.isNotEmpty() && sz.width > 24 && sz.height > 12) {
                val t = measurer.measure(n.label, style, maxLines = 2, constraints = Constraints(maxWidth = (sz.width - 8).toInt().coerceAtLeast(1), maxHeight = sz.height.toInt().coerceAtLeast(1)))
                drawText(t, topLeft = Offset(o.x + (sz.width - t.size.width) / 2, o.y + (sz.height - t.size.height) / 2))
            }
        }
    }
}

/**
 * The canvas page (T1) bound to the gateway: `init` from the stored
 * document, the page's own edits sent as `ui.canvas.apply` and answered
 * with `ack` or `reject`, other clients' patches replayed with `apply`, and
 * facts and hints passed on (Flutter `canvas_binding.dart`, simplified:
 * no images, exports or live-card picker).
 */
@Composable
fun CanvasWorkspace(surfaceId: String, env: SurfaceEnv, editable: Boolean, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val host = remember { TrustedHost(context, HostPage.Canvas).also { it.load() } }
    DisposableEffect(host) { onDispose { host.destroy() } }
    val entries by env.store.entries.collectAsStateWithLifecycle()
    val entry = entries[surfaceId]
    val envelope = entry?.envelope
    val latestEnvelope by rememberUpdatedState(envelope)
    val ready by host.ready.collectAsStateWithLifecycle()
    val theme = rememberCanvasTheme()
    val scope = rememberCoroutineScope()
    var note by remember { mutableStateOf<String?>(null) }
    // The revision the page's document stands at; own revisions the gateway gave the page's edits.
    var pageRevision by remember { mutableIntStateOf(0) }
    val own = remember { mutableSetOf<Int>() }

    fun init() {
        val e = latestEnvelope ?: return
        val document = e.payload?.get("document") as? JsonObject ?: return
        val facts = entry?.canvasFacts ?: e.payload["facts"] as? JsonObject ?: JsonObject(emptyMap())
        host.send(buildJsonObject {
            put("type", "init"); put("document", document); put("facts", facts); put("revision", e.revision)
            put("mode", if (editable) "edit" else "read"); put("theme", theme)
        })
        pageRevision = e.revision
    }

    LaunchedEffect(ready, envelope?.hasPayload) { if (ready && envelope?.hasPayload == true && pageRevision == 0) init() }
    LaunchedEffect(ready, theme) { if (ready && pageRevision > 0) host.send(buildJsonObject { put("type", "theme"); put("theme", theme) }) }
    LaunchedEffect(ready, editable) { if (ready && pageRevision > 0) host.send(buildJsonObject { put("type", "set_mode"); put("mode", if (editable) "edit" else "read") }) }
    LaunchedEffect(ready, entry?.canvasFacts) {
        val facts = entry?.canvasFacts
        if (ready && facts != null) host.send(buildJsonObject { put("type", "facts"); put("facts", facts) })
    }
    LaunchedEffect(ready, entry?.canvasHint) {
        val hint = entry?.canvasHint ?: return@LaunchedEffect
        if (!ready) return@LaunchedEffect
        host.send(buildJsonObject {
            put("type", "hint")
            hint["select"]?.let { put("select", it) }
            hint["viewport"]?.let { put("viewport", it) }
        })
    }
    // Patches from the agent or another client, replayed onto the page.
    LaunchedEffect(host) {
        env.store.canvasPatches.collect { patch ->
            if (patch.surfaceId != surfaceId || pageRevision == 0) return@collect
            when {
                patch.revision in own -> pageRevision = max(pageRevision, patch.revision)
                patch.baseRevision == pageRevision -> {
                    host.send(buildJsonObject { put("type", "apply"); put("ops", JsonArray(patch.ops.orEmpty())); put("revision", patch.revision) })
                    pageRevision = patch.revision
                }
            }
        }
    }
    // A revision that came another way (a repair read): start the page again from it.
    LaunchedEffect(envelope?.revision) {
        val rev = envelope?.revision ?: return@LaunchedEffect
        if (pageRevision == 0 || rev <= pageRevision) return@LaunchedEffect
        delay(400)
        if ((latestEnvelope?.revision ?: 0) > pageRevision) init()
    }
    LaunchedEffect(host) {
        host.messages.collect { m ->
            when (m.type) {
                "ops" -> {
                    val seq = (m.fields["local_seq"] as? JsonPrimitive)?.intOrNull ?: return@collect
                    val base = (m.fields["base_revision"] as? JsonPrimitive)?.intOrNull ?: return@collect
                    val ops = m.fields["ops"] as? JsonArray ?: return@collect
                    // Selection and viewport hints change nothing the gateway keeps.
                    val kept = JsonArray(ops.filter { (it as? JsonObject)?.get("op")?.let { o -> (o as? JsonPrimitive)?.content } !in setOf("select", "set_viewport") })
                    if (kept.isEmpty()) return@collect
                    scope.launch {
                        try {
                            val result = env.rpc(CanvasRpc.APPLY, CanvasOps.applyParams(null, surfaceId, base, UUID.randomUUID().toString(), kept)) as? JsonObject
                            val revision = (result?.get("revision") as? JsonPrimitive)?.intOrNull ?: return@launch
                            own += revision
                            pageRevision = max(pageRevision, revision)
                            host.send(buildJsonObject { put("type", "ack"); put("local_seq", seq); put("revision", revision) })
                        } catch (e: RpcException) {
                            val held = latestEnvelope
                            val document = held?.payload?.get("document") as? JsonObject
                            if (held != null && document != null) {
                                host.send(buildJsonObject {
                                    put("type", "reject"); put("local_seq", seq); put("reason", e.reason ?: "refused")
                                    put("document", document); put("revision", held.revision)
                                })
                                pageRevision = held.revision
                            }
                            env.store.repair(surfaceId)
                            note = "That edit didn't go through: ${e.message}"
                        }
                    }
                }
                "action" -> {
                    val name = (m.fields["name"] as? JsonPrimitive)?.content ?: return@collect
                    val elementId = (m.fields["element_id"] as? JsonPrimitive)?.content ?: return@collect
                    val held = latestEnvelope ?: return@collect
                    if (name == "open_ref" || name !in held.actions) {
                        note = "That isn't available on this card"
                        return@collect
                    }
                    val label = CanvasPayload.parse(held.payload)?.elements?.firstOrNull { it.id == elementId }?.label.orEmpty()
                    scope.launch {
                        val outcome = env.actions.send(surfaceId, held.revision, name, buildJsonObject { put("element_id", elementId); put("label", label) })
                        note = when (outcome) {
                            is SurfaceActionOutcome.Sent -> "Sent to Hermes; the reply comes in the chat"
                            is SurfaceActionOutcome.Refused -> outcome.message
                            is SurfaceActionOutcome.Failed -> outcome.message
                        }
                    }
                }
                "error" -> note = "The canvas reported a problem: ${(m.fields["message"] as? JsonPrimitive)?.content}"
            }
        }
    }
    Box(modifier) {
        HostedView(host.webView.view, Modifier.fillMaxSize())
        note?.let {
            Surface(
                color = MaterialTheme.colorScheme.inverseSurface,
                contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp).clickable(onClickLabel = "Dismiss") { note = null },
            ) { Text(it, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) }
        }
    }
}
