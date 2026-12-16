package com.ryderdavid.hermes.ui.chat

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloat
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollState as rememberHScroll
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ryderdavid.hermes.core.model.ToolActivity
import com.ryderdavid.hermes.core.model.ToolState
import com.ryderdavid.hermes.core.model.TranscriptItem
import com.ryderdavid.hermes.ui.components.segmentShape
import com.ryderdavid.hermes.ui.theme.LocalHermesColors

fun toolIcon(tool: ToolActivity): ImageVector {
    val c = tool.category ?: ""
    val n = tool.name.lowercase()
    return when {
        c == "search" || "search" in n || "grep" in n -> Icons.Rounded.Search
        c == "command" || "terminal" in n || "shell" in n || "bash" in n || "exec" in n -> Icons.Rounded.Terminal
        c == "edit" || "write" in n || "patch" in n || "edit" in n -> Icons.Rounded.Edit
        c == "read" || "read" in n || "file" in n -> Icons.Rounded.Description
        c == "web" || c == "browser" || "browser" in n || "fetch" in n || "web" in n -> Icons.Rounded.Public
        c == "code" || "python" in n || "code" in n -> Icons.Rounded.Code
        c == "inspect_image" || "image" in n || "vision" in n -> Icons.Rounded.Image
        c == "read_skill" || "skill" in n -> Icons.Rounded.AutoStories
        c == "file_bug" -> Icons.Rounded.BugReport
        "translate" in n || "language" in n -> Icons.Rounded.Language
        else -> Icons.Rounded.Build
    }
}

/**
 * A run of tool calls: completed calls stay collapsed in one summary row,
 * while any active (running) calls appear below it in the chronology and join
 * the fold once they complete. Tapping the summary row expands all calls.
 */
@Composable
fun ToolGroup(item: TranscriptItem.Tools, modifier: Modifier = Modifier) {
    if (item.tools.isEmpty()) return
    var expanded by rememberSaveable(item.key) { mutableStateOf(false) }
    val showAll = expanded || item.tools.size == 1
    var detail by remember { mutableStateOf<ToolActivity?>(null) }

    Column(modifier.fillMaxWidth().animateContentSize()) {
        if (showAll) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                item.tools.forEach { tool ->
                    ToolRow(tool) { detail = tool }
                }
            }
            if (expanded && item.tools.size > 1) {
                Text(
                    "Hide",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.clip(MaterialTheme.shapes.small).clickable { expanded = false }.padding(vertical = 4.dp, horizontal = 2.dp),
                )
            }
        } else {
            val active = item.tools.filter { it.state == ToolState.Running }
            val failed = item.tools.count { it.state == ToolState.Failed }
            val isRunning = active.isNotEmpty()
            val summaryIcon = if (isRunning) toolIcon(active.first()) else Icons.Rounded.Build
            val summaryText = if (isRunning) {
                val distinctHeadlines = active.map { it.headline }.distinct()
                if (distinctHeadlines.size == 1 && active.size > 1) {
                    "${distinctHeadlines.first()} (${active.size})…"
                } else if (active.size == 1) {
                    "${active.first().headline}…"
                } else {
                    "Running ${active.size} tools…"
                }
            } else {
                "Used ${item.tools.size} tools" + if (failed > 0) " · $failed failed" else ""
            }
            Row(
                modifier = Modifier
                    .clip(MaterialTheme.shapes.small)
                    .clickable { expanded = true }
                    .padding(vertical = 6.dp, horizontal = 2.dp)
                    .toolShimmer(isRunning),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    summaryIcon,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = if (failed > 0 && !isRunning) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.size(8.dp))
                Text(
                    summaryText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (isRunning) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.size(4.dp))
                Icon(
                    Icons.Rounded.ExpandMore,
                    contentDescription = "Show tools",
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
    detail?.let { ToolDetailSheet(it) { detail = null } }
}

/** The tool-use shimmer: a light band sweeping across the content while [active]. Shared by job hook lines. */
@Composable
internal fun Modifier.toolShimmer(active: Boolean): Modifier {
    if (!active) return this
    val transition = androidx.compose.animation.core.rememberInfiniteTransition(label = "toolShimmer")
    val progress by transition.animateFloat(
        initialValue = -0.6f,
        targetValue = 1.6f,
        animationSpec = androidx.compose.animation.core.infiniteRepeatable(
            animation = androidx.compose.animation.core.tween(
                durationMillis = 1600,
                easing = androidx.compose.animation.core.LinearEasing,
            ),
        ),
        label = "shimmerProgress",
    )
    return this
        .graphicsLayer(
            compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen,
        )
        .drawWithContent {
            drawContent()
            val band = size.width.coerceAtLeast(1f)
            val center = progress * band
            val half = band * 0.38f
            val brush = androidx.compose.ui.graphics.Brush.linearGradient(
                colorStops = arrayOf(
                    0f to androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.42f),
                    0.5f to androidx.compose.ui.graphics.Color.Black.copy(alpha = 1f),
                    1f to androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.42f),
                ),
                start = androidx.compose.ui.geometry.Offset(center - half, 0f),
                end = androidx.compose.ui.geometry.Offset(center + half, 0f),
            )
            drawRect(brush = brush, blendMode = androidx.compose.ui.graphics.BlendMode.DstIn)
        }
}

@Composable
private fun ToolRow(tool: ToolActivity, onClick: () -> Unit) {
    val running = tool.state == ToolState.Running
    val failed = tool.state == ToolState.Failed
    val tint = when {
        failed -> MaterialTheme.colorScheme.error
        running -> MaterialTheme.colorScheme.onSurface
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.small)
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp, horizontal = 2.dp)
            .toolShimmer(running),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(toolIcon(tool), contentDescription = null, modifier = Modifier.size(16.dp), tint = tint)
        Spacer(Modifier.size(8.dp))
        Column(Modifier.weight(1f)) {
            Text(
                if (running) "${tool.headline}…" else tool.headline,
                style = MaterialTheme.typography.bodyMedium,
                color = tint,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val detail = tool.error ?: tool.preview?.takeIf { running }
            if (!detail.isNullOrBlank()) {
                Text(
                    detail.lineSequence().firstOrNull().orEmpty(),
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    color = if (tool.error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (failed) {
            Spacer(Modifier.size(6.dp))
            Icon(Icons.Rounded.Error, "Failed", Modifier.size(16.dp), tint = MaterialTheme.colorScheme.error)
        }
    }
}

@Composable
private fun ToolDetailSheet(tool: ToolActivity, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).navigationBarsPadding().padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(toolIcon(tool), null, tint = MaterialTheme.colorScheme.secondary)
                Spacer(Modifier.size(12.dp))
                Column {
                    Text(tool.headline, style = MaterialTheme.typography.titleLargeEmphasized)
                    Text(
                        tool.name + (tool.durationSeconds?.let { " · %.1fs".format(it) } ?: ""),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            tool.args?.takeIf { it.isNotBlank() && it != "{}" }?.let { CodePanel("Input", prettyJson(it)) }
            tool.preview?.takeIf { it.isNotBlank() && tool.state == ToolState.Running }?.let { CodePanel("Progress", it) }
            tool.error?.takeIf { it.isNotBlank() }?.let { CodePanel("Error", it, isError = true) }
            tool.summary?.takeIf { it.isNotBlank() }?.let { CodePanel("Result", it) }
        }
    }
}

@Composable
fun CodePanel(label: String, text: String, isError: Boolean = false) {
    Column {
        Text(label, style = MaterialTheme.typography.labelLargeEmphasized, color = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.size(6.dp))
        Surface(
            color = if (isError) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
            shape = MaterialTheme.shapes.large,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Box(Modifier.horizontalScroll(rememberHScroll()).padding(14.dp)) {
                SelectionContainer {
                    Text(
                        text.take(20_000),
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        color = if (isError) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }
}

private fun prettyJson(raw: String): String = runCatching {
    val el = com.ryderdavid.hermes.core.json.HermesJson.parseToJsonElement(raw)
    kotlinx.serialization.json.Json { prettyPrint = true }.encodeToString(kotlinx.serialization.json.JsonElement.serializer(), el)
}.getOrDefault(raw)
