package com.ryderdavid.hermes.ui.artifacts

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ryderdavid.hermes.data.surfaces.SurfaceEnvelope
import com.ryderdavid.hermes.data.surfaces.VegaLitePayload
import com.ryderdavid.hermes.ui.surfaces.SurfaceWorkspaceDialog
import com.ryderdavid.hermes.ui.theme.HermesExtendedColors
import com.ryderdavid.hermes.ui.theme.LocalHermesColors
import com.ryderdavid.hermes.ui.webhost.HostPage
import com.ryderdavid.hermes.ui.webhost.HostedView
import com.ryderdavid.hermes.ui.webhost.TrustedHost
import com.ryderdavid.hermes.ui.webhost.rememberPooledHost
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** `#rrggbb` of [color], as the page reads colours. */
fun vegaHex(color: Color): String = "#%06x".format(color.toArgb() and 0xFFFFFF)

/**
 * The Hermes Vega-Lite theme (`{dark, config}`) from the Compose colour
 * scheme, as Flutter `vega_lite_theme.dart` builds it from its theme: the
 * card colour behind, muted axes, the twelve slice colours as the category
 * range. A spec's own `config` and colours win over it in the page.
 */
object VegaLiteTheme {
    const val CATEGORY_COLORS = 12

    /** The six series colours, in the Flutter order; then the same mixed toward the surface. */
    fun sliceColors(scheme: ColorScheme, extra: HermesExtendedColors): List<Color> {
        val base = listOf(scheme.primary, scheme.tertiary, extra.success, extra.warning, scheme.secondary, scheme.error)
        return (0 until CATEGORY_COLORS).map { i -> if (i < base.size) base[i] else lerp(base[i % base.size], scheme.surface, 0.45f) }
    }

    fun build(scheme: ColorScheme, extra: HermesExtendedColors, type: Typography): JsonObject {
        val muted = vegaHex(scheme.onSurfaceVariant)
        val ink = vegaHex(scheme.onSurface)
        val grid = vegaHex(scheme.outlineVariant)
        val series = sliceColors(scheme, extra).map(::vegaHex)
        val font = "sans-serif"
        fun size(style: TextStyle, fallback: Double) = style.fontSize.value.takeIf { !it.isNaN() }?.toDouble() ?: fallback
        fun weight(style: TextStyle) = style.fontWeight?.weight ?: 500
        val small = type.labelSmall
        val medium = type.labelMedium
        fun label(into: kotlinx.serialization.json.JsonObjectBuilder) = with(into) {
            put("labelColor", muted); put("labelFont", font); put("labelFontSize", size(small, 11.0)); put("labelFontWeight", weight(small))
            put("titleColor", muted); put("titleFont", font); put("titleFontSize", size(small, 11.0)); put("titleFontWeight", weight(small))
        }
        return buildJsonObject {
            put("dark", scheme.surface.luminance() < 0.5f)
            put("config", buildJsonObject {
                put("background", vegaHex(scheme.surfaceContainerLow))
                put("font", font)
                put("padding", 4)
                put("view", buildJsonObject { put("stroke", JsonNull) })
                put("axis", buildJsonObject {
                    label(this)
                    put("domainColor", grid); put("gridColor", grid); put("gridWidth", 1)
                    put("tickColor", muted); put("ticks", false); put("labelPadding", 6)
                })
                put("axisX", buildJsonObject { put("grid", false) })
                put("axisY", buildJsonObject { put("domain", false) })
                put("legend", buildJsonObject {
                    label(this)
                    put("labelColor", ink); put("labelFontSize", size(medium, 12.0)); put("labelFontWeight", weight(medium))
                    put("orient", "bottom"); put("direction", "horizontal"); put("symbolType", "square")
                    put("symbolSize", 100); put("symbolStrokeWidth", 0)
                })
                put("header", buildJsonObject { label(this); put("labelColor", ink); put("labelFontSize", size(medium, 12.0)) })
                put("title", buildJsonObject {
                    put("color", ink); put("subtitleColor", muted); put("font", font)
                    put("fontSize", size(type.titleSmall, 14.0)); put("fontWeight", weight(type.titleSmall)); put("anchor", "start")
                })
                put("range", buildJsonObject {
                    put("category", JsonArray(series.map(::JsonPrimitive)))
                    val high = vegaHex(scheme.surfaceContainerHighest)
                    put("ramp", buildJsonArray { add(JsonPrimitive(high)); add(JsonPrimitive(series[0])) })
                    put("heatmap", buildJsonArray { add(JsonPrimitive(high)); add(JsonPrimitive(series[0])) })
                    put("diverging", buildJsonArray { add(JsonPrimitive(series[5])); add(JsonPrimitive(high)); add(JsonPrimitive(series[0])) })
                })
                put("mark", buildJsonObject { put("color", series[0]) })
                put("line", buildJsonObject { put("strokeWidth", 2) })
                put("point", buildJsonObject { put("filled", true); put("size", 50) })
                put("circle", buildJsonObject { put("size", 50) })
                put("square", buildJsonObject { put("size", 50) })
                put("bar", buildJsonObject { put("cornerRadiusEnd", 3) })
                put("text", buildJsonObject { put("color", ink); put("font", font) })
                put("rule", buildJsonObject { put("color", muted) })
            })
        }
    }
}

@Composable
fun rememberVegaTheme(): JsonObject {
    val scheme = MaterialTheme.colorScheme
    val extra = LocalHermesColors.current
    val type = MaterialTheme.typography
    return remember(scheme, extra, type) { VegaLiteTheme.build(scheme, extra, type) }
}

/** Sends a render to [host] once it is ready, and again whenever the payload or theme changes. */
@Composable
private fun RenderInto(host: TrustedHost, envelope: SurfaceEnvelope, payload: JsonObject, theme: JsonObject, poster: Boolean, onError: (String?) -> Unit) {
    val ready by host.ready.collectAsStateWithLifecycle()
    LaunchedEffect(host, ready, envelope.revision, payload, theme) {
        if (!ready) return@LaunchedEffect
        onError(null)
        host.send(VegaLitePayload.renderMessage(envelope.surfaceId, envelope.revision, payload, theme, poster))
    }
    LaunchedEffect(host) {
        host.messages.collect { m ->
            if (m.type == "error" && (m.fields["surface_id"] as? JsonPrimitive)?.content.let { it == null || it == envelope.surfaceId }) {
                onError((m.fields["message"] as? JsonPrimitive)?.content)
            }
        }
    }
}

/**
 * A Vega-Lite card in the transcript: the chart drawn as a poster by a
 * pooled T1 page that never takes a touch (a layer above it does), and a
 * tap opens the live chart in a workspace.
 */
@Composable
fun VegaLiteCard(envelope: SurfaceEnvelope, aspectHint: Double?, modifier: Modifier = Modifier) {
    val payload = VegaLitePayload.parse(envelope.payload)
    if (payload == null) {
        Text(envelope.fallbackText.ifEmpty { "This chart could not be read." }, style = MaterialTheme.typography.bodyMedium, modifier = modifier)
        return
    }
    val theme = rememberVegaTheme()
    var error by remember { mutableStateOf<String?>(null) }
    var live by remember { mutableStateOf(false) }
    val host = rememberPooledHost(HostPage.VegaLite)
    val failed by host.failed.collectAsStateWithLifecycle()
    RenderInto(host, envelope, payload.raw, theme, poster = true) { error = it }
    Column(modifier.fillMaxWidth()) {
        if (failed || error != null) {
            Text(
                envelope.fallbackText.ifEmpty { "The chart could not be drawn." },
                style = MaterialTheme.typography.bodyMedium,
            )
            return@Column
        }
        Box(Modifier.fillMaxWidth().aspectRatio(payload.aspect(aspectHint).toFloat()).clip(MaterialTheme.shapes.medium)) {
            HostedView(host.webView.view, Modifier.matchParentSize())
            // The poster takes no pointer: this layer has the tap.
            Box(
                Modifier.matchParentSize()
                    .semantics { contentDescription = envelope.fallbackText.ifEmpty { envelope.title.ifEmpty { "Chart" } } }
                    .clickable(onClickLabel = "Open chart") { live = true },
            )
        }
        Text(
            listOf(payload.provenance.replaceFirstChar { it.uppercase() }, payload.unit, "as of ${payload.asOf}").joinToString(" · "),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 6.dp),
        )
    }
    if (live) {
        SurfaceWorkspaceDialog(envelope.title.ifEmpty { "Chart" }, onDismiss = { live = false }) {
            VegaLiveView(envelope, payload, theme, Modifier.fillMaxSize())
        }
    }
}

/** The live chart: its own T1 page, destroyed when the workspace closes. */
@Composable
fun VegaLiveView(envelope: SurfaceEnvelope, payload: VegaLitePayload, theme: JsonObject, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val host = remember { TrustedHost(context, HostPage.VegaLite).also { it.load() } }
    DisposableEffect(host) { onDispose { host.destroy() } }
    var error by remember { mutableStateOf<String?>(null) }
    RenderInto(host, envelope, payload.raw, theme, poster = false) { error = it }
    Box(modifier) {
        HostedView(host.webView.view, Modifier.matchParentSize())
        error?.let {
            Text("The chart could not be drawn ($it).", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(16.dp))
        }
    }
}
