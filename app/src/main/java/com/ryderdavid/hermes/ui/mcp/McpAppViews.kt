package com.ryderdavid.hermes.ui.mcp

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.ryderdavid.hermes.core.json.HermesJson
import com.ryderdavid.hermes.data.surfaces.McpAppRecord
import com.ryderdavid.hermes.data.surfaces.McpAppRpc
import com.ryderdavid.hermes.data.surfaces.McpResourceResult
import com.ryderdavid.hermes.data.surfaces.McpViewApply
import com.ryderdavid.hermes.data.surfaces.McpViewDecision
import com.ryderdavid.hermes.data.surfaces.SurfaceEnvelope
import com.ryderdavid.hermes.data.surfaces.parseViewMessage
import com.ryderdavid.hermes.ui.surfaces.SurfaceEnv
import com.ryderdavid.hermes.ui.surfaces.SurfaceWorkspaceDialog
import com.ryderdavid.hermes.ui.webhost.HostProtocol
import com.ryderdavid.hermes.ui.webhost.McpAppWebView
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.util.Locale
import java.util.TimeZone

/**
 * An MCP App surface in the transcript: what the tool showed, as its stored
 * text, and when the owner opted this server in, a button that opens the
 * server's own view in a T3 workspace.
 */
@Composable
fun McpAppCard(envelope: SurfaceEnvelope, env: SurfaceEnv, optedIn: Set<String>, modifier: Modifier = Modifier) {
    val record = remember(envelope.payload) { McpAppRecord.parse(envelope.payload) }
    var open by remember { mutableStateOf(false) }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (envelope.fallbackText.isNotEmpty()) Text(envelope.fallbackText, style = MaterialTheme.typography.bodyMedium)
        when {
            record == null -> Text("This app view could not be read.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            record.server !in optedIn -> Text(
                "${record.server} can show an interactive view here. Turn it on in Settings, Interactive cards, MCP Apps.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            else -> FilledTonalButton(onClick = { open = true }) {
                Icon(Icons.AutoMirrored.Rounded.OpenInNew, null)
                Text("Open ${record.server} app", Modifier.padding(start = 8.dp))
            }
        }
    }
    if (open && record != null) {
        SurfaceWorkspaceDialog(envelope.title.ifEmpty { record.tool }, onDismiss = { open = false }) {
            if (record.server in optedIn) McpAppWorkspace(envelope, record, env, Modifier.fillMaxSize())
            else Text("MCP Apps were turned off for ${record.server}.", Modifier.padding(24.dp))
        }
    }
}

/**
 * The view itself (Flutter `mcp_app_workspace_view.dart`): the document is
 * read with `ui.mcp.resource`, hosted in a fresh [McpAppWebView] under the
 * CSP it declared, and every message it posts is forwarded to the gateway's
 * mediator (`ui.mcp.message`), whose decision says what the host posts back
 * or does. Nothing the view sends is acted on by the app directly.
 */
@Composable
fun McpAppWorkspace(envelope: SurfaceEnvelope, record: McpAppRecord, env: SurfaceEnv, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val density = LocalDensity.current
    var resource by remember { mutableStateOf<McpResourceResult?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var size by remember { mutableStateOf(0 to 0) }
    var closed by remember { mutableStateOf(false) }
    val holder = remember { arrayOfNulls<McpAppWebView>(1) }

    fun hostContext() = buildJsonObject {
        put("theme", if (dark) "dark" else "light")
        put("displayMode", record.displayMode)
        put("availableDisplayModes", JsonArray(listOf(JsonPrimitive("inline"), JsonPrimitive("fullscreen"))))
        put("containerDimensions", buildJsonObject { put("width", size.first); put("height", size.second) })
        put("locale", Locale.getDefault().toLanguageTag())
        put("timeZone", TimeZone.getDefault().id)
        put("platform", "mobile")
    }

    val view = remember {
        McpAppWebView(context, object : McpAppWebView.Callbacks {
            override fun onMessage(fromView: Boolean, text: String, gestureAgeMs: Long?) {
                // Only what the view's own frame posted is forwarded.
                if (!fromView || closed) return
                val message = parseViewMessage(text) ?: return
                scope.launch {
                    val decision = try {
                        val raw = env.rpc(McpAppRpc.MESSAGE, McpViewDecision.messageParams(null, envelope.surfaceId, message, gestureAgeMs, hostContext())) as? JsonObject
                        raw?.let(McpViewDecision::parse)
                    } catch (e: Exception) {
                        if (e is kotlinx.coroutines.CancellationException) throw e
                        null
                    } ?: return@launch
                    if (closed) return@launch
                    val web = holder[0] ?: return@launch
                    decision.reply?.let { web.post(HermesJson.encodeToString(JsonObject.serializer(), it)) }
                    when (val apply = decision.apply) {
                        is McpViewApply.Deliver -> apply.messages.forEach { web.post(HermesJson.encodeToString(JsonObject.serializer(), it)) }
                        is McpViewApply.OpenLink -> if (apply.url.startsWith("https://") || apply.url.startsWith("http://")) {
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(apply.url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                        }
                        is McpViewApply.Resize, is McpViewApply.DisplayMode, null -> Unit
                    }
                }
            }
        }).also { holder[0] = it }
    }
    DisposableEffect(view) {
        onDispose {
            closed = true
            holder[0] = null
            view.destroy()
        }
    }
    LaunchedEffect(envelope.surfaceId) {
        try {
            val raw = env.rpc(McpAppRpc.RESOURCE, buildJsonObject { put("surface_id", envelope.surfaceId) }) as? JsonObject
            val result = raw?.let(McpResourceResult::parse) ?: throw IllegalStateException("The gateway returned nothing")
            resource = result
            if (result.hostable) view.load(result.html!!, result.csp, HostProtocol.newChannelId())
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            error = e.message ?: "The app view could not be read"
        }
    }
    Box(modifier) {
        val r = resource
        when {
            error != null -> Text("Couldn't open the ${record.server} app: $error", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(24.dp))
            r == null -> LoadingIndicator(Modifier.align(Alignment.Center))
            !r.hostable -> Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(r.fallbackText.ifEmpty { envelope.fallbackText }, style = MaterialTheme.typography.bodyMedium)
                Text(r.note ?: "This view can't be shown on this phone.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            else -> AndroidView(
                factory = { view.view },
                modifier = Modifier.fillMaxSize().onSizeChanged { s -> with(density) { size = s.width.toDp().value.toInt() to s.height.toDp().value.toInt() } },
            )
        }
    }
}
