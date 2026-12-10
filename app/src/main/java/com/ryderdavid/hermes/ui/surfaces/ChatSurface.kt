package com.ryderdavid.hermes.ui.surfaces

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ryderdavid.hermes.core.json.HermesJson
import com.ryderdavid.hermes.core.model.TranscriptItem
import com.ryderdavid.hermes.data.chat.ChatController
import com.ryderdavid.hermes.data.surfaces.SurfaceActionOutcome
import com.ryderdavid.hermes.data.surfaces.SurfaceActions
import com.ryderdavid.hermes.data.surfaces.SurfaceAnswer
import com.ryderdavid.hermes.data.surfaces.SurfaceEntry
import com.ryderdavid.hermes.data.surfaces.SurfaceEnvelope
import com.ryderdavid.hermes.data.surfaces.SurfaceLoadFailure
import com.ryderdavid.hermes.data.surfaces.SurfacePrefs
import com.ryderdavid.hermes.data.surfaces.SurfaceRendererId
import com.ryderdavid.hermes.data.surfaces.SurfaceSizeBlockKind
import com.ryderdavid.hermes.data.surfaces.SurfaceSizeHint
import com.ryderdavid.hermes.data.surfaces.SurfaceSource
import com.ryderdavid.hermes.data.surfaces.SurfaceStatus
import com.ryderdavid.hermes.data.surfaces.SurfaceStore
import com.ryderdavid.hermes.data.surfaces.a2ui.A2uiDocument
import com.ryderdavid.hermes.data.surfaces.a2ui.A2uiProblem
import com.ryderdavid.hermes.ui.artifacts.CanvasCard
import com.ryderdavid.hermes.ui.artifacts.MockStudioCard
import com.ryderdavid.hermes.ui.artifacts.VegaLiteCard
import com.ryderdavid.hermes.ui.mcp.McpAppCard
import com.ryderdavid.hermes.ui.util.LocalAppContainer
import com.ryderdavid.hermes.ui.webhost.WebViewWarmUpEffect
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/** What a surface renderer may use from its chat: the store, the session-scoped call and actions. */
class SurfaceEnv(
    val store: SurfaceStore,
    val rpc: suspend (String, JsonObject) -> JsonElement,
    val actions: SurfaceActions,
)

/**
 * One surface in a chat transcript. With interactive cards off (the
 * default) it is a plain note with the card's title and fallback text, so
 * nothing the agent drew is lost; with them on it is the card itself.
 */
@Composable
fun ChatSurface(item: TranscriptItem.Surface, controller: ChatController, modifier: Modifier = Modifier) {
    val prefs by LocalAppContainer.current.surfaceSettings.prefs.collectAsStateWithLifecycle(SurfacePrefs())
    val entries by controller.surfaces.entries.collectAsStateWithLifecycle()
    val entry = entries[item.surfaceId] ?: SurfaceEntry(item.surfaceId)
    val env = remember(controller) {
        SurfaceEnv(controller.surfaces, controller::surfaceRpc, SurfaceActions(controller.surfaces, controller::surfaceRpc))
    }
    LaunchedEffect(item.surfaceId) { controller.surfaces.ensureLoaded(item.surfaceId) }
    // Read here so every hosted page a card opens is told whether the person turned animations off.
    rememberReducedMotion()
    if (entry.withdrawn) return
    if (!prefs.enabled) {
        SurfaceFallbackNote(entry, modifier)
        return
    }
    SurfaceCard(entry, env, prefs, modifier)
}

@Composable
private fun SurfaceFallbackNote(entry: SurfaceEntry, modifier: Modifier) {
    val text = entry.fallbackText
    if (entry.title.isEmpty() && text.isEmpty()) return
    Column(modifier.fillMaxWidth()) {
        if (entry.title.isNotEmpty()) Text(entry.title, style = MaterialTheme.typography.titleSmall)
        if (text.isNotEmpty()) Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun rendererIcon(renderer: String?) = when (renderer) {
    SurfaceRendererId.VEGA_LITE -> Icons.Rounded.Insights
    SurfaceRendererId.CANVAS -> Icons.Rounded.Draw
    SurfaceRendererId.MOCK -> Icons.Rounded.PhoneAndroid
    SurfaceRendererId.MCP_APP -> Icons.Rounded.Apps
    else -> Icons.Rounded.Widgets
}

private fun statusLabel(status: SurfaceStatus, streaming: Boolean): String? = when {
    streaming || status == SurfaceStatus.Streaming -> "Writing"
    status == SurfaceStatus.Waiting -> "Waiting for you"
    status == SurfaceStatus.Answered -> "Answered"
    status == SurfaceStatus.Error -> "Error"
    status == SurfaceStatus.Removed -> "Removed"
    else -> null
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SurfaceCard(entry: SurfaceEntry, env: SurfaceEnv, prefs: SurfacePrefs, modifier: Modifier) {
    val envelope = entry.envelope
    var inspecting by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    if (envelope?.renderer in setOf(SurfaceRendererId.VEGA_LITE, SurfaceRendererId.CANVAS, SurfaceRendererId.MOCK, SurfaceRendererId.MCP_APP)) WebViewWarmUpEffect()

    fun act(name: String, ctx: JsonObject) {
        val e = envelope ?: return
        if (busy) return
        busy = true
        note = null
        scope.launch {
            val outcome = env.actions.send(e.surfaceId, e.revision, name, ctx)
            busy = false
            note = when (outcome) {
                is SurfaceActionOutcome.Sent -> null
                is SurfaceActionOutcome.Refused -> outcome.message
                is SurfaceActionOutcome.Failed -> outcome.message
            }
        }
    }

    // The outline and the clip must share one shape: OutlinedCard's default (medium, 12dp) clipped
    // to large (16dp) shaves the border off at every corner.
    val cardShape = MaterialTheme.shapes.large
    OutlinedCard(
        modifier.fillMaxWidth().clip(cardShape)
            .then(if (prefs.inspector) Modifier.combinedClickable(onClick = {}, onLongClick = { inspecting = true }, onLongClickLabel = "Card details") else Modifier),
        shape = cardShape,
        colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Header(entry)
            SurfaceSource.ofPayload(envelope?.payload)?.let { source ->
                Text("From ${source.label}" + (source.tool?.let { " · $it" } ?: ""), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Body(entry, env, prefs, enabled = !busy && envelope?.status?.isClosed == false, onAction = ::act) { url ->
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
            }
            SurfaceAnswer.ofPayload(envelope?.payload)?.takeIf { envelope?.status == SurfaceStatus.Answered }?.let {
                Text("Answered: ${it.action.replace('_', ' ')}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            }
            note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
        }
    }
    if (inspecting) SurfaceInspector(entry, onDismiss = { inspecting = false })
}

@Composable
private fun Header(entry: SurfaceEntry) {
    val label = statusLabel(entry.status, entry.stream != null && entry.envelope == null)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(rendererIcon(entry.renderer), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Text(
            entry.title.ifEmpty { "Interactive card" },
            style = MaterialTheme.typography.titleMedium,
            maxLines = 2, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (label != null) {
            Spacer(Modifier.width(8.dp))
            A2Badge(label, when (entry.status) {
                SurfaceStatus.Waiting -> "info"
                SurfaceStatus.Error -> "bad"
                SurfaceStatus.Answered -> "ok"
                else -> null
            })
        }
    }
}

@Composable
private fun Body(entry: SurfaceEntry, env: SurfaceEnv, prefs: SurfacePrefs, enabled: Boolean, onAction: (String, JsonObject) -> Unit, openUrl: (String) -> Unit) {
    val envelope = entry.envelope
    when {
        entry.streamFailed -> FallbackBody(entry, "This card couldn't be finished.")
        envelope == null && entry.stream != null -> {
            // A card still being written: its parts so far, read-only, never mixed into a committed revision.
            val doc = remember(entry.stream.messages) { runCatching { A2uiDocument.build(entry.stream.messages, strict = false) }.getOrNull() }
            val drawn = doc?.root != null
            // The size hint's placeholders stay under the card as its least height until it commits,
            // so a card that arrives in parts only grows, never shrinks first.
            Box {
                Skeleton(entry.stream.sizeHint, Modifier.alpha(if (drawn) 0f else 1f))
                if (doc != null && drawn) {
                    A2uiSurface(doc, enabled = false, onAction = { _, _ -> }, openUrl = {}, local = env.store.local, surfaceId = entry.surfaceId, provisional = true)
                }
            }
        }
        envelope == null || (!envelope.hasPayload && envelope.renderer != SurfaceRendererId.MCP_APP) -> when {
            entry.failure != null -> FallbackBody(
                entry,
                if (entry.failure == SurfaceLoadFailure.UnknownSurface) "This card is no longer on the server." else "Couldn't load this card.",
                retry = if (entry.failure == SurfaceLoadFailure.Unavailable) ({ env.store.retry(entry.surfaceId) }) else null,
            )
            else -> Skeleton(envelope?.sizeHint)
        }
        envelope.status == SurfaceStatus.Removed -> FallbackBody(entry, "This card was removed.")
        else -> RendererBody(entry, envelope, env, prefs, enabled, onAction, openUrl)
    }
}

@Composable
private fun RendererBody(entry: SurfaceEntry, envelope: SurfaceEnvelope, env: SurfaceEnv, prefs: SurfacePrefs, enabled: Boolean, onAction: (String, JsonObject) -> Unit, openUrl: (String) -> Unit) {
    when (envelope.renderer) {
        SurfaceRendererId.A2UI -> {
            val built = remember(envelope.payload, envelope.surfaceId) {
                runCatching { A2uiDocument.build(envelope.a2uiMessages ?: throw A2uiProblem("no_messages"), envelope.surfaceId) }
            }
            val doc = built.getOrNull()
            if (doc == null) FallbackBody(entry, null) else A2uiSurface(doc, enabled, onAction, openUrl, local = env.store.local, surfaceId = envelope.surfaceId)
        }
        SurfaceRendererId.VEGA_LITE -> VegaLiteCard(envelope, envelope.sizeHint?.blocks?.firstOrNull { it.kind == SurfaceSizeBlockKind.Chart }?.aspect)
        SurfaceRendererId.CANVAS -> CanvasCard(entry, envelope, env, editable = !envelope.status.isClosed || envelope.status == SurfaceStatus.Unknown)
        SurfaceRendererId.MOCK -> MockStudioCard(envelope)
        SurfaceRendererId.MCP_APP -> McpAppCard(envelope, env, prefs.mcpAppServers)
        else -> FallbackBody(entry, null)
    }
}

@Composable
private fun FallbackBody(entry: SurfaceEntry, reason: String?, retry: (() -> Unit)? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (entry.fallbackText.isNotEmpty()) Text(entry.fallbackText, style = MaterialTheme.typography.bodyMedium)
        if (reason != null) Text(reason, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (retry != null) TextButton(onClick = retry) { Text("Retry") }
    }
}

/** Placeholders shaped like the card to come (its `size_hint`), so the transcript does not jump. */
@Composable
private fun Skeleton(hint: SurfaceSizeHint?, modifier: Modifier = Modifier) {
    val color = MaterialTheme.colorScheme.surfaceContainerHighest
    val blocks = hint?.blocks?.take(8) ?: listOf(com.ryderdavid.hermes.data.surfaces.SurfaceSizeBlock(SurfaceSizeBlockKind.Text, amount = 3))
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        blocks.forEach { b ->
            when (b.kind) {
                SurfaceSizeBlockKind.Text -> repeat(b.amount.coerceIn(1, 6)) { i ->
                    Box(Modifier.fillMaxWidth(if (i == b.amount - 1) 0.6f else 1f).height(12.dp).clip(MaterialTheme.shapes.extraSmall).background(color))
                }
                SurfaceSizeBlockKind.Rows, SurfaceSizeBlockKind.Table -> repeat(b.amount.coerceIn(1, 6)) {
                    Box(Modifier.fillMaxWidth().height(28.dp).clip(MaterialTheme.shapes.small).background(color))
                }
                SurfaceSizeBlockKind.Control -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    repeat(b.amount.coerceIn(1, 4)) { Box(Modifier.width(88.dp).height(40.dp).clip(MaterialTheme.shapes.extraLarge).background(color)) }
                }
                SurfaceSizeBlockKind.Chart, SurfaceSizeBlockKind.Diagram ->
                    Box(Modifier.fillMaxWidth().aspectRatio((b.aspect ?: 1.6).toFloat().coerceIn(0.75f, 3f)).clip(MaterialTheme.shapes.medium).background(color))
                SurfaceSizeBlockKind.Media -> Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(MaterialTheme.shapes.medium).background(color))
            }
        }
    }
}

/** The developer inspector (Flutter `surface_inspector.dart`): ids, revision, status and the payload JSON. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SurfaceInspector(entry: SurfaceEntry, onDismiss: () -> Unit) {
    val clipboard = LocalClipboardManager.current
    val e = entry.envelope
    val validation = remember(e?.payload) {
        when {
            e == null || !e.hasPayload -> "No payload is held for this card."
            e.renderer != SurfaceRendererId.A2UI -> "Drawn by the ${e.renderer} renderer"
            else -> runCatching { A2uiDocument.build(e.a2uiMessages ?: throw A2uiProblem("no_messages"), e.surfaceId) }
                .fold({ "Valid: drawn" }, { "Showing fallback (${it.message})" })
        }
    }
    val json = remember(e?.payload) {
        e?.payload?.let { HermesJson.encodeToString(JsonObject.serializer(), it) }
    }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 32.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Card details", style = MaterialTheme.typography.titleLarge)
            listOf(
                "Surface ID" to entry.surfaceId,
                "Name" to (e?.name ?: entry.row?.name).orEmpty(),
                "Renderer" to entry.renderer.orEmpty(),
                "Catalog" to e?.catalogId.orEmpty(),
                "Revision" to (e?.revision ?: entry.row?.revision)?.toString().orEmpty(),
                "Status" to entry.status.wire.ifEmpty { "unknown" },
                "Validation" to validation,
                "Fallback text" to entry.fallbackText,
            ).forEach { (k, v) ->
                Column {
                    Text(k, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    SelectionContainer { Text(v.ifEmpty { "—" }, style = MaterialTheme.typography.bodyMedium) }
                }
            }
            Text("Payload (JSON)", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (json == null) Text("No payload is held for this card.", style = MaterialTheme.typography.bodyMedium)
            else {
                SelectionContainer { Text(json.take(20000), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall) }
                TextButton(onClick = { clipboard.setText(AnnotatedString(json)) }) { Text("Copy JSON") }
            }
        }
    }
}

