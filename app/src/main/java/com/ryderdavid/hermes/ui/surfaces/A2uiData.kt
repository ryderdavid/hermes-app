package com.ryderdavid.hermes.ui.surfaces

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mail
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.TrendingDown
import androidx.compose.material.icons.rounded.TrendingFlat
import androidx.compose.material.icons.rounded.TrendingUp
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ryderdavid.hermes.data.surfaces.a2ui.A2uiComponent
import com.ryderdavid.hermes.data.surfaces.a2ui.A2uiEval
import com.ryderdavid.hermes.data.surfaces.a2ui.A2uiScope
import com.ryderdavid.hermes.data.surfaces.a2ui.Bounds
import com.ryderdavid.hermes.data.surfaces.a2ui.Honesty
import com.ryderdavid.hermes.data.surfaces.a2ui.TableColumn
import com.ryderdavid.hermes.data.surfaces.a2ui.TableSort
import com.ryderdavid.hermes.data.surfaces.a2ui.displayText
import com.ryderdavid.hermes.data.surfaces.num
import com.ryderdavid.hermes.data.surfaces.str
import com.ryderdavid.hermes.ui.components.TooltipIconButton
import com.ryderdavid.hermes.ui.theme.LocalHermesColors
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject

/** The icon a catalog icon name stands for; a generic one for names this build does not draw. */
internal fun a2uiIcon(name: String?): ImageVector = when (name) {
    "accountCircle" -> Icons.Rounded.AccountCircle
    "add" -> Icons.Rounded.Add
    "arrowBack" -> Icons.AutoMirrored.Rounded.ArrowBack
    "arrowForward" -> Icons.AutoMirrored.Rounded.ArrowForward
    "attachFile" -> Icons.Rounded.AttachFile
    "calendarToday" -> Icons.Rounded.CalendarToday
    "call" -> Icons.Rounded.Call
    "camera" -> Icons.Rounded.CameraAlt
    "check" -> Icons.Rounded.Check
    "close" -> Icons.Rounded.Close
    "delete" -> Icons.Rounded.Delete
    "download" -> Icons.Rounded.Download
    "edit" -> Icons.Rounded.Edit
    "event" -> Icons.Rounded.Event
    "error" -> Icons.Rounded.Error
    "favorite" -> Icons.Rounded.Favorite
    "favoriteOff" -> Icons.Rounded.FavoriteBorder
    "folder" -> Icons.Rounded.Folder
    "help", "info" -> Icons.Rounded.Info
    "home" -> Icons.Rounded.Home
    "image", "photo" -> Icons.Rounded.Image
    "lock" -> Icons.Rounded.Lock
    "mail" -> Icons.Rounded.Mail
    "menu" -> Icons.Rounded.Menu
    "moreVert" -> Icons.Rounded.MoreVert
    "notifications" -> Icons.Rounded.Notifications
    "pause" -> Icons.Rounded.Pause
    "person" -> Icons.Rounded.Person
    "play" -> Icons.Rounded.PlayArrow
    "refresh" -> Icons.Rounded.Refresh
    "search" -> Icons.Rounded.Search
    "send" -> Icons.Rounded.Send
    "settings" -> Icons.Rounded.Settings
    "share" -> Icons.Rounded.Share
    "star" -> Icons.Rounded.Star
    "warning" -> Icons.Rounded.Warning
    "schedule" -> Icons.Rounded.Schedule
    else -> Icons.Rounded.Widgets
}

/** The text colour of a tone (`ok`, `warn`, `bad`, `info`). */
@Composable
internal fun toneColor(tone: String?): Color = when (tone) {
    "ok", "good" -> LocalHermesColors.current.success
    "warn", "warning" -> LocalHermesColors.current.warning
    "bad", "error" -> MaterialTheme.colorScheme.error
    "info" -> MaterialTheme.colorScheme.primary
    else -> MaterialTheme.colorScheme.onSurface
}

@Composable
internal fun A2Badge(label: String, tone: String?, modifier: Modifier = Modifier) {
    val h = LocalHermesColors.current
    val (container, content) = when (tone) {
        "ok" -> h.successContainer to h.onSuccessContainer
        "warn" -> h.warningContainer to h.onWarningContainer
        "bad" -> MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
        "info" -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
        else -> MaterialTheme.colorScheme.surfaceContainerHighest to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(color = container, contentColor = content, shape = MaterialTheme.shapes.small, modifier = modifier) {
        Text(label, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp))
    }
}

@Composable
internal fun A2Metric(c: A2uiComponent, s: A2uiScope, modifier: Modifier, labelLines: Int = Int.MAX_VALUE) {
    val trend = c.props["trend"].str()
    val honesty = Honesty.of(c)
    val bounds = Bounds.parse(c.props["interval"])
    val label = A2uiEval.string(c.props["label"], s)
    val value = A2uiEval.string(c.props["value"], s)
    val delta = A2uiEval.stringOrNull(c.props["delta"], s)
    val caption = A2uiEval.stringOrNull(c.props["caption"], s)
    val trendWord = when (trend) { "up" -> "Up"; "down" -> "Down"; else -> "Flat" }
    // One sentence for a screen reader: the figure, then what kind of figure it is.
    val spoken = listOfNotNull(
        "$label: $value" + honesty.unit?.let { " $it" }.orEmpty(),
        delta?.let { "$trendWord $it" },
        caption,
        bounds?.let { "Between ${honesty.spoken(it)}" },
        honesty.spoken(withUnit = false),
    ).joinToString(". ") + "."
    Column(modifier.widthIn(min = 120.dp).clearAndSetSemantics { contentDescription = spoken }) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = labelLines, overflow = TextOverflow.Ellipsis)
        Row(verticalAlignment = Alignment.Bottom) {
            Text(value, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onSurface)
            if (honesty.unit != null) {
                Spacer(Modifier.width(4.dp))
                Text(honesty.unit, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 4.dp))
            }
        }
        delta?.let {
            val color = when (trend) {
                "up" -> LocalHermesColors.current.success
                "down" -> MaterialTheme.colorScheme.error
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    when (trend) { "up" -> Icons.Rounded.TrendingUp; "down" -> Icons.Rounded.TrendingDown; else -> Icons.Rounded.TrendingFlat },
                    contentDescription = trendWord,
                    tint = color, modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(4.dp))
                Text(it, style = MaterialTheme.typography.labelLarge, color = color)
            }
        }
        caption?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = labelLines, overflow = TextOverflow.Ellipsis) }
        bounds?.let { Text("Range ${honesty.shown(it)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        HonestyLabel(honesty, withUnit = false)
    }
}

@Composable
internal fun A2StatusRow(c: A2uiComponent, s: A2uiScope, modifier: Modifier, labelLines: Int = Int.MAX_VALUE) {
    val status = c.props["status"].str()
    val h = LocalHermesColors.current
    val (icon, tint, word) = when (status) {
        "ok" -> Triple(Icons.Rounded.CheckCircle, h.success, "OK")
        "warning" -> Triple(Icons.Rounded.Warning, h.warning, "Warning")
        "error" -> Triple(Icons.Rounded.Error, MaterialTheme.colorScheme.error, "Error")
        "pending" -> Triple(Icons.Rounded.Schedule, MaterialTheme.colorScheme.onSurfaceVariant, "Pending")
        "running" -> Triple(Icons.Rounded.Refresh, MaterialTheme.colorScheme.primary, "Running")
        else -> Triple(Icons.Rounded.Info, MaterialTheme.colorScheme.primary, "Info")
    }
    Row(modifier.fillMaxWidth().heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, word, tint = tint, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(A2uiEval.string(c.props["label"], s), style = MaterialTheme.typography.bodyLarge, maxLines = labelLines, overflow = TextOverflow.Ellipsis)
            A2uiEval.stringOrNull(c.props["detail"], s)?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = labelLines, overflow = TextOverflow.Ellipsis) }
        }
    }
}

@Composable
internal fun A2Progress(c: A2uiComponent, s: A2uiScope, modifier: Modifier, labelLines: Int = Int.MAX_VALUE) {
    val value = A2uiEval.number(c.props["value"], s)
    val max = c.props["max"].num()?.takeIf { it > 0 } ?: 1.0
    val label = A2uiEval.stringOrNull(c.props["label"], s)
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (label != null || value != null) {
            Row(Modifier.fillMaxWidth()) {
                Text(label.orEmpty(), style = MaterialTheme.typography.labelLarge, maxLines = labelLines, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                if (value != null) Text("${Math.round(value / max * 100)}%", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (value == null) LinearWavyProgressIndicator(Modifier.fillMaxWidth())
        else LinearProgressIndicator(progress = { (value / max).toFloat().coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
    }
}

/** A cell value in a column's `format`. */
private fun formatCell(value: Any?, format: String?): String {
    val text = (value as? kotlinx.serialization.json.JsonElement).displayText()
    val n = text.toDoubleOrNull() ?: return text
    return when (format) {
        "number" -> A2uiEval.formatNumber(n, null, true)
        "percent" -> A2uiEval.formatNumber(n, if (n == Math.floor(n)) 0 else 1, true) + "%"
        "currency" -> A2uiEval.formatCurrency(n, "USD", null)
        "bytes" -> when {
            n >= 1 shl 30 -> "%.1f GB".format(n / (1 shl 30))
            n >= 1 shl 20 -> "%.1f MB".format(n / (1 shl 20))
            n >= 1 shl 10 -> "%.1f KB".format(n / (1 shl 10))
            else -> "${n.toLong()} B"
        }
        "duration" -> if (n >= 1000) "%.1f s".format(n / 1000) else "${n.toLong()} ms"
        else -> text
    }
}

@Composable
internal fun A2Table(ctx: A2uiCtx, c: A2uiComponent, s: A2uiScope, modifier: Modifier) {
    val columns = (c.props["columns"] as? JsonArray)?.mapNotNull { it as? JsonObject }?.take(8)?.map { col ->
        val key = col["key"].str().orEmpty()
        TableColumn(key, col["label"].str() ?: key, col["format"].str(), col["align"].str() == "end")
    }.orEmpty()
    val rows = resolvedList(c.props["rows"], s).mapNotNull { it as? JsonObject }.take(200)
    if (columns.isEmpty()) return
    DataTable(ctx, c, s, columns, rows, A2uiEval.stringOrNull(c.props["caption"], s), modifier)
}

/**
 * A table of [rows] under [columns]: the Table component, and a chart whose
 * data is shown as it is. A tap on a column's header sorts by it on this
 * screen only: ascending, descending, then the order the rows came in.
 */
@Composable
internal fun DataTable(ctx: A2uiCtx, c: A2uiComponent, s: A2uiScope, columns: List<TableColumn>, rows: List<JsonObject>, caption: String?, modifier: Modifier = Modifier) {
    val sort = TableSort.parse(ctx.viewOf(c, s, "sort"))?.takeIf { kept -> columns.any { it.key == kept.key } }
    val ordered = remember(rows, sort) { TableSort.sorted(rows, sort) }
    Column(modifier.fillMaxWidth()) {
        Column(Modifier.horizontalScroll(rememberScrollState())) {
            Row {
                columns.forEach { col ->
                    val mine = sort?.takeIf { it.key == col.key }
                    Row(
                        Modifier.width(120.dp).heightIn(min = 48.dp).clip(MaterialTheme.shapes.small)
                            .clickable(enabled = !ctx.provisional, onClickLabel = "Sort by ${col.label}", role = Role.Button) { ctx.setViewOf(c, s, "sort", TableSort.next(sort, col.key)?.kept) }
                            // Read with the heading, and read again when a tap changes it.
                            .semantics { stateDescription = mine?.spoken ?: TableSort.NOT_SORTED }
                            .padding(horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = if (col.alignEnd) Arrangement.End else Arrangement.Start,
                    ) {
                        // The arrow's place is always kept, so sorting never moves the heading; it sits beside the label.
                        val arrow = @Composable {
                            Box(Modifier.size(16.dp)) {
                                if (mine != null) Icon(if (mine.descending) Icons.Rounded.ArrowDownward else Icons.Rounded.ArrowUpward, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                            }
                        }
                        if (col.alignEnd) { arrow(); Spacer(Modifier.width(4.dp)) }
                        Text(
                            col.label,
                            style = MaterialTheme.typography.labelLarge,
                            color = if (mine != null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = if (col.alignEnd) TextAlign.End else TextAlign.Start,
                            maxLines = 2, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (!col.alignEnd) { Spacer(Modifier.width(4.dp)); arrow() }
                    }
                }
            }
            HorizontalDivider(Modifier.width((columns.size * 120).dp))
            ordered.forEach { row ->
                Row(Modifier.heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
                    columns.forEach { col ->
                        Text(
                            formatCell(row[col.key], col.format),
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 2, overflow = TextOverflow.Ellipsis,
                            textAlign = if (col.alignEnd) TextAlign.End else TextAlign.Start,
                            modifier = Modifier.width(120.dp).padding(horizontal = 6.dp),
                        )
                    }
                }
            }
        }
        Caption(caption)
    }
}

@Composable
internal fun A2BarList(c: A2uiComponent, s: A2uiScope, modifier: Modifier) {
    val items = resolvedList(c.props["items"], s).mapNotNull { it as? JsonObject }.take(30)
    val values = items.map { (A2uiEval.number(it["value"], s) ?: 0.0).coerceAtLeast(0.0) }
    val max = c.props["max"].num()?.takeIf { it > 0 } ?: values.maxOrNull()?.takeIf { it > 0 } ?: 1.0
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items.forEachIndexed { i, item ->
            val label = item["label"].str().orEmpty()
            val display = item["display"].str() ?: A2uiEval.formatNumber(values[i], null, true)
            Column {
                Row(Modifier.fillMaxWidth()) {
                    Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(display, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.height(4.dp))
                Box(Modifier.fillMaxWidth().height(8.dp).clip(MaterialTheme.shapes.extraSmall).background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
                    Box(Modifier.fillMaxWidth((values[i] / max).toFloat().coerceIn(0f, 1f)).fillMaxHeight().clip(MaterialTheme.shapes.extraSmall).background(MaterialTheme.colorScheme.primary))
                }
            }
        }
    }
}

@Composable
internal fun A2CodeBlock(c: A2uiComponent, s: A2uiScope, modifier: Modifier, live: Boolean = true) {
    val code = A2uiEval.string(c.props["code"], s)
    val wrap = (c.props["wrap"] as? kotlinx.serialization.json.JsonPrimitive)?.content == "true"
    val clipboard = LocalClipboardManager.current
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHighest, shape = MaterialTheme.shapes.medium, modifier = modifier.fillMaxWidth()) {
        Column {
            Row(Modifier.fillMaxWidth().padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(c.props["language"].str().orEmpty(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                TooltipIconButton(Icons.Rounded.ContentCopy, "Copy code", { clipboard.setText(AnnotatedString(code)) }, enabled = live)
            }
            val text = @Composable { Text(code, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall, softWrap = wrap, modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp)) }
            if (wrap) text() else Box(Modifier.horizontalScroll(rememberScrollState())) { text() }
        }
    }
}

@Composable
internal fun A2FileRef(c: A2uiComponent, s: A2uiScope, modifier: Modifier, live: Boolean = true) {
    val path = c.props["path"].str().orEmpty()
    val label = A2uiEval.stringOrNull(c.props["label"], s) ?: path.substringAfterLast('/')
    val clipboard = LocalClipboardManager.current
    Row(
        modifier.fillMaxWidth().heightIn(min = 48.dp).clip(MaterialTheme.shapes.medium)
            .clickable(enabled = live, onClickLabel = "Copy path") { clipboard.setText(AnnotatedString(path)) }
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(if (c.props["kind"].str() == "image") Icons.Rounded.Image else Icons.Rounded.Description, null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (path != label) Text(path, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
        }
    }
}
