package com.ryderdavid.hermes.ui.pluginui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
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
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.CheckBoxOutlineBlank
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.HelpOutline
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.RadioButtonChecked
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.TrendingDown
import androidx.compose.material.icons.rounded.TrendingFlat
import androidx.compose.material.icons.rounded.TrendingUp
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.ryderdavid.hermes.data.pluginui.PluginFetch
import com.ryderdavid.hermes.data.pluginui.RichCard
import com.ryderdavid.hermes.data.pluginui.RichColumn
import com.ryderdavid.hermes.data.pluginui.RichComponent
import com.ryderdavid.hermes.data.pluginui.RichHeat
import com.ryderdavid.hermes.data.pluginui.RichTable
import com.ryderdavid.hermes.data.pluginui.RichUi
import com.ryderdavid.hermes.data.pluginui.text
import com.ryderdavid.hermes.data.surfaces.a2ui.TableSort
import com.ryderdavid.hermes.ui.components.TooltipIconButton
import com.ryderdavid.hermes.ui.surfaces.A2Badge
import com.ryderdavid.hermes.ui.theme.LocalHermesColors
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull

private val CardShape = RoundedCornerShape(24.dp)

/** The tallest a card stands in the transcript before "Show all"; the plugin's own cap is 480 px. */
private val CollapsedHeight = 560.dp

/** How deep a component tree is drawn; the catalog allows 8. */
private const val MAX_DEPTH = 12

/** How many tonal containers the component being drawn already sits in. */
private val LocalNesting = compositionLocalOf { 0 }

/**
 * A `::richui{id}` marker in a reply: the card fetched from hermes-rich-ui and drawn natively.
 * Loading and failure are quiet single lines; a 404 (plugin or card not there) shows the marker
 * as the plain text it was.
 */
@Composable
fun RichUiInlineCard(cardId: String, raw: String, modifier: Modifier = Modifier) {
    val api = rememberPluginUiApi()
    var attempt by remember(cardId) { mutableIntStateOf(0) }
    var result by remember(api, cardId) { mutableStateOf<PluginFetch<RichCard>?>(null) }
    LaunchedEffect(api, cardId, attempt) { result = api.richCard(cardId) }
    when (val r = result) {
        null -> QuietLine("Loading card…", loading = true, modifier = modifier)
        PluginFetch.Missing -> SelectionContainer(modifier) { Text(raw, style = MaterialTheme.typography.bodyLarge) }
        is PluginFetch.Failed -> QuietLine("Card unavailable · tap to retry", modifier = modifier, onClick = { result = null; attempt++ })
        is PluginFetch.Ok -> RichCardView(r.value, modifier)
    }
}

/** A quiet one-line state for a card: a small spinner or a retry. */
@Composable
internal fun QuietLine(text: String, modifier: Modifier = Modifier, loading: Boolean = false, onClick: (() -> Unit)? = null) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 48.dp).clip(MaterialTheme.shapes.large)
            .then(if (onClick != null) Modifier.clickable(onClickLabel = "Retry", role = Role.Button, onClick = onClick) else Modifier)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (loading) LoadingIndicator(Modifier.size(24.dp))
        else Icon(Icons.Rounded.Refresh, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(12.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** A whole card: the root drawn inside one tonal container, capped in height until the person opens it all. */
@Composable
fun RichCardView(card: RichCard, modifier: Modifier = Modifier) {
    var expanded by remember(card.cardId) { mutableStateOf(false) }
    var fullHeight by remember(card.cardId) { mutableIntStateOf(0) }
    val cap = with(LocalDensity.current) { CollapsedHeight.roundToPx() }
    val overflows = fullHeight > cap
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = CardShape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
    ) {
        Column(Modifier.animateContentSize()) {
            Box(Modifier.fillMaxWidth().then(if (!expanded) Modifier.heightIn(max = CollapsedHeight).clipToBounds() else Modifier)) {
                Column(
                    Modifier.fillMaxWidth().wrapContentHeight(align = Alignment.Top, unbounded = true)
                        .onSizeChanged { fullHeight = it.height }
                        .padding(16.dp),
                ) {
                    val root = card.root
                    if (root == null) Text(card.summary ?: "Empty card", style = MaterialTheme.typography.bodyMedium)
                    else androidx.compose.runtime.CompositionLocalProvider(LocalNesting provides 0) {
                        RichNode(card, root.id, 0, emptySet(), isRoot = true)
                    }
                }
            }
            if (overflows || expanded) {
                TextButton(onClick = { expanded = !expanded }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                    Icon(if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null)
                    Spacer(Modifier.width(6.dp))
                    Text(if (expanded) "Show less" else "Show all")
                }
            }
        }
    }
}

@Composable
private fun nestedColor(): Color =
    if (LocalNesting.current % 2 == 0) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surfaceContainerHighest

private fun gapOf(c: RichComponent): Dp = when (c.props.text("gap")) {
    "none" -> 0.dp
    "sm" -> 6.dp
    "lg" -> 20.dp
    else -> 12.dp
}

/** One component and what it contains. A type this build does not know is a small neutral placeholder. */
@Composable
private fun RichNode(card: RichCard, id: String, depth: Int, path: Set<String>, modifier: Modifier = Modifier, isRoot: Boolean = false) {
    val c = card.components[id] ?: return
    if (depth > MAX_DEPTH || id in path) return
    val next = path + id
    val m = card.model
    val labelled = c.props["accessibility"]?.let { (it as? JsonObject)?.text("label") }
    val mod = if (labelled != null && c.type in setOf("Image", "Chart", "Sparkline", "HeatMap", "Metric")) modifier.semantics { contentDescription = labelled } else modifier
    when (c.type) {
        "Card" -> RichCardBox(card, c, depth, next, mod, isRoot)
        "Stack" -> RichStack(card, c, depth, next, mod)
        "Grid" -> RichGrid(card, c, depth, next, mod)
        "Divider" -> RichDivider(c, mod)
        "Tabs" -> RichTabs(card, c, depth, next, mod)
        "Accordion" -> RichAccordion(card, c, depth, next, mod)
        "Heading" -> RichHeading(c, m, mod)
        "Text" -> RichText(c, m, mod)
        "Callout" -> RichCallout(c, m, mod)
        "Badge" -> RichBadge(RichUi.string(c.props["label"], m).orEmpty(), c.props.text("tone"), mod)
        "Metric" -> RichMetric(c, m, mod)
        "Progress" -> RichProgress(c, m, mod)
        "KeyValueList" -> RichKeyValues(card, c, mod)
        "Image" -> RichImage(c.props.text("src"), c.props.text("alt").orEmpty(), c.props.text("caption"), RichUi.int(c.props["maxHeight"]), mod)
        "DataTable" -> RichDataTable(card, c, mod)
        "Chart" -> RichChartView(c, m, mod)
        "Timeline" -> RichTimeline(c, m, mod)
        "SourceList" -> RichSourceList(card, c, mod)
        "Checklist" -> RichChecklist(c, m, mod)
        "ChipSet" -> RichChips(c, m, mod)
        "CodeBlock" -> RichCode(c, m, mod)
        "ImageGallery" -> RichGallery(c, m, mod)
        "AsOf" -> RichAsOf(c, m, mod)
        "Sparkline" -> RichSparkline(c, m, mod)
        "BarList" -> RichBarList(c, m, mod)
        "HeatMap" -> RichHeatMap(c, m, mod)
        "PhaseTracker" -> RichPhases(c, m, mod)
        else -> Unsupported(c.type, mod)
    }
}

@Composable
private fun Unsupported(type: String, modifier: Modifier) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHighest, shape = MaterialTheme.shapes.small, modifier = modifier) {
        Row(Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Widgets, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(6.dp))
            Text("Not shown here: ${type.take(40)}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun Children(card: RichCard, ids: List<String>, depth: Int, path: Set<String>, gap: Dp = 12.dp) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(gap)) {
        ids.forEach { RichNode(card, it, depth + 1, path) }
    }
}

// ---- containers ----

@Composable
private fun RichCardBox(card: RichCard, c: RichComponent, depth: Int, path: Set<String>, modifier: Modifier, isRoot: Boolean) {
    val m = card.model
    val title = RichUi.string(c.props["title"], m)
    val subtitle = RichUi.string(c.props["subtitle"], m)
    val footer = RichUi.string(c.props["footer"], m)
    val body = @Composable {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (title != null || subtitle != null) Column {
                title?.let { Text(it, style = if (isRoot) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() }) }
                subtitle?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            Children(card, RichUi.childIds(c), depth, path)
            footer?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
    // The root already sits in the transcript card's own container.
    if (isRoot) Box(modifier) { body() } else {
        val nesting = LocalNesting.current
        Surface(color = nestedColor(), shape = MaterialTheme.shapes.large, modifier = modifier.fillMaxWidth()) {
            androidx.compose.runtime.CompositionLocalProvider(LocalNesting provides nesting + 1) {
                Box(Modifier.padding(14.dp)) { body() }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RichStack(card: RichCard, c: RichComponent, depth: Int, path: Set<String>, modifier: Modifier) {
    val gap = gapOf(c)
    val ids = RichUi.childIds(c)
    if (c.props.text("direction") == "horizontal") {
        // Wraps on a narrow screen instead of squeezing every child into one row.
        FlowRow(
            modifier.fillMaxWidth().height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(gap),
            verticalArrangement = Arrangement.spacedBy(gap),
            itemVerticalAlignment = when (c.props.text("align")) {
                "center" -> Alignment.CenterVertically
                "end" -> Alignment.Bottom
                else -> Alignment.Top
            },
        ) {
            ids.forEach { childId ->
                val vertical = card.components[childId]?.let { it.type == "Divider" && it.props.text("orientation") == "vertical" } == true
                if (vertical) VerticalDivider(Modifier.fillMaxHeight())
                else Box(Modifier.widthIn(max = 640.dp)) { RichNode(card, childId, depth + 1, path) }
            }
        }
    } else {
        Column(
            modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(gap),
            horizontalAlignment = when (c.props.text("align")) {
                "center" -> Alignment.CenterHorizontally
                "end" -> Alignment.End
                else -> Alignment.Start
            },
        ) { ids.forEach { RichNode(card, it, depth + 1, path) } }
    }
}

@Composable
private fun RichGrid(card: RichCard, c: RichComponent, depth: Int, path: Set<String>, modifier: Modifier) {
    val gap = gapOf(c)
    val ids = RichUi.childIds(c)
    BoxWithConstraints(modifier.fillMaxWidth()) {
        // At most as many columns as fit at 150 dp each.
        val wanted = (RichUi.int(c.props["columns"]) ?: 2).coerceIn(1, 4)
        val cols = minOf(wanted, maxOf(1, (maxWidth / 150.dp).toInt()))
        Column(verticalArrangement = Arrangement.spacedBy(gap)) {
            ids.chunked(cols).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                    row.forEach { Box(Modifier.weight(1f)) { RichNode(card, it, depth + 1, path) } }
                    repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun RichDivider(c: RichComponent, modifier: Modifier) {
    if (c.props.text("orientation") == "vertical") {
        VerticalDivider(modifier.height(24.dp))
        return
    }
    val label = c.props.text("label")
    if (label == null) HorizontalDivider(modifier.padding(vertical = 4.dp))
    else Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        HorizontalDivider(Modifier.weight(1f))
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 8.dp))
        HorizontalDivider(Modifier.weight(1f))
    }
}

@Composable
private fun RichTabs(card: RichCard, c: RichComponent, depth: Int, path: Set<String>, modifier: Modifier) {
    val tabs = (c.props["tabs"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }.take(8)
    if (tabs.isEmpty()) return
    var selected by remember(c.id) { mutableIntStateOf((RichUi.int(c.props["defaultTab"]) ?: 0).coerceIn(0, tabs.size - 1)) }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PrimaryScrollableTabRow(selectedTabIndex = selected, edgePadding = 0.dp, containerColor = Color.Transparent) {
            tabs.forEachIndexed { i, t ->
                Tab(selected = selected == i, onClick = { selected = i }, text = { Text(RichUi.string(t["title"], card.model) ?: "Tab ${i + 1}", maxLines = 1, overflow = TextOverflow.Ellipsis) })
            }
        }
        tabs[selected].text("child")?.let { RichNode(card, it, depth + 1, path) }
    }
}

@Composable
private fun RichAccordion(card: RichCard, c: RichComponent, depth: Int, path: Set<String>, modifier: Modifier) {
    val items = (c.props["items"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }.take(12)
    Column(modifier.fillMaxWidth()) {
        items.forEachIndexed { i, item ->
            var open by remember(c.id, i) { mutableStateOf(RichUi.bool(item["open"]) == true) }
            val title = RichUi.string(item["title"], card.model) ?: "Section ${i + 1}"
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(MaterialTheme.shapes.medium)
                    .clickable(role = Role.Button, onClickLabel = if (open) "Collapse" else "Expand") { open = !open }
                    .semantics { stateDescription = if (open) "Expanded" else "Collapsed" }
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                Icon(if (open) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (open) Box(Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, bottom = 12.dp)) { item.text("child")?.let { RichNode(card, it, depth + 1, path) } }
            if (i < items.lastIndex) HorizontalDivider()
        }
    }
}

// ---- text ----

@Composable
private fun RichHeading(c: RichComponent, m: JsonElement, modifier: Modifier) {
    val style = when (RichUi.int(c.props["level"]) ?: 2) {
        1 -> MaterialTheme.typography.headlineSmall
        2 -> MaterialTheme.typography.titleLarge
        3 -> MaterialTheme.typography.titleMedium
        4 -> MaterialTheme.typography.titleSmall
        else -> MaterialTheme.typography.labelLarge
    }
    Text(RichUi.string(c.props["text"], m).orEmpty(), style = style, modifier = modifier.semantics { heading() })
}

@Composable
private fun RichText(c: RichComponent, m: JsonElement, modifier: Modifier) {
    val text = RichUi.string(c.props["text"], m) ?: return
    val muted = c.props.text("tone") == "muted"
    val (style, family) = when (c.props.text("variant")) {
        "caption" -> MaterialTheme.typography.bodySmall to null
        "mono" -> MaterialTheme.typography.bodySmall to FontFamily.Monospace
        else -> MaterialTheme.typography.bodyMedium to null
    }
    SelectionContainer(modifier) {
        Text(text, style = style, fontFamily = family, color = if (muted) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun RichCallout(c: RichComponent, m: JsonElement, modifier: Modifier) {
    val h = LocalHermesColors.current
    val tone = c.props.text("tone")
    val (container, content, icon) = when (tone) {
        "caution" -> Triple(h.warningContainer, h.onWarningContainer, Icons.Rounded.Warning)
        "success" -> Triple(h.successContainer, h.onSuccessContainer, Icons.Rounded.CheckCircle)
        "error" -> Triple(MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.onErrorContainer, Icons.Rounded.Error)
        else -> Triple(MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.onSecondaryContainer, Icons.Rounded.Info)
    }
    Surface(color = container, contentColor = content, shape = MaterialTheme.shapes.large, modifier = modifier.fillMaxWidth()) {
        Row(Modifier.padding(14.dp)) {
            Icon(icon, null, Modifier.size(20.dp))
            Spacer(Modifier.width(12.dp))
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                RichUi.string(c.props["title"], m)?.let { Text(it, style = MaterialTheme.typography.titleSmall) }
                Text(RichUi.string(c.props["text"], m).orEmpty(), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun RichBadge(label: String, tone: String?, modifier: Modifier = Modifier) {
    if (tone == "outline") {
        Surface(shape = MaterialTheme.shapes.small, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline), color = Color.Transparent, modifier = modifier) {
            Text(label, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp))
        }
    } else A2Badge(
        label,
        when (tone) { "success" -> "ok"; "caution" -> "warn"; "error" -> "bad"; "info" -> "info"; else -> null },
        modifier,
    )
}

// ---- figures ----

@Composable
private fun RichMetric(c: RichComponent, m: JsonElement, modifier: Modifier) {
    val label = c.props.text("label").orEmpty()
    val format = c.props.text("format")
    val unit = c.props.text("unit")
    val precision = RichUi.int(c.props["precision"])
    val value = RichUi.number(c.props["value"], m)
    val shown = RichUi.formatNumber(value, format, unit, precision)
    val delta = RichUi.delta(value, RichUi.number(c.props["previous"], m))
    Column(modifier.widthIn(min = 120.dp).semantics(mergeDescendants = true) {}) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(shown, style = if (value == null) MaterialTheme.typography.titleMedium else MaterialTheme.typography.headlineMedium,
            color = if (value == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
        delta?.let { (d, pct) ->
            val up = d > 0; val down = d < 0
            val good = if (RichUi.bool(c.props["invertTone"]) == true) down else up
            val bad = if (RichUi.bool(c.props["invertTone"]) == true) up else down
            val color = when {
                good -> LocalHermesColors.current.success
                bad -> MaterialTheme.colorScheme.error
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            }
            val sign = if (up) "+" else ""
            val text = sign + RichUi.formatNumber(d, format, unit, precision) + (pct?.let { " (" + (if (it > 0) "+" else "") + RichUi.formatNumber(it, "percent", null, 1) + ")" } ?: "")
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(when { up -> Icons.Rounded.TrendingUp; down -> Icons.Rounded.TrendingDown; else -> Icons.Rounded.TrendingFlat },
                    contentDescription = when { up -> "Up"; down -> "Down"; else -> "No change" }, tint = color, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text(text, style = MaterialTheme.typography.labelLarge, color = color)
            }
        }
    }
}

@Composable
private fun RichProgress(c: RichComponent, m: JsonElement, modifier: Modifier) {
    val current = RichUi.number(c.props["current"], m)
    val total = RichUi.number(c.props["total"], m)
    val target = RichUi.number(c.props["target"], m)
    val unit = c.props.text("unit")
    val label = c.props.text("label")
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth()) {
            Text(label.orEmpty(), style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
            val counter = when {
                current == null -> RichUi.UNAVAILABLE
                total == null -> RichUi.formatNumber(current, null, unit)
                else -> RichUi.formatNumber(current) + " / " + RichUi.formatNumber(total, null, unit)
            }
            Text(counter, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (current == null || total == null || total <= 0) LinearWavyProgressIndicator(Modifier.fillMaxWidth())
        else LinearProgressIndicator(progress = { (current / total).toFloat().coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
        if (target != null && current != null) {
            val note = if (total != null && target > total) "Target ${RichUi.formatNumber(target)} is above the total" else "vs target ${RichUi.formatNumber(target, null, unit)}"
            Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun RichKeyValues(card: RichCard, c: RichComponent, modifier: Modifier) {
    val items = RichUi.objects(c.props["items"], card.model).take(32)
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        c.props.text("title")?.let { Text(it, style = MaterialTheme.typography.titleSmall, modifier = Modifier.semantics { heading() }) }
        items.forEach { item ->
            val raw = item["value"] as? JsonPrimitive
            val value = when {
                raw == null || raw is kotlinx.serialization.json.JsonNull -> RichUi.UNAVAILABLE
                raw.isString -> raw.content
                else -> RichUi.formatNumber(raw.doubleOrNull, item.text("format"), item.text("unit"), RichUi.int(item["precision"]))
            }
            Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
                Text(item.text("label").orEmpty(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(0.45f))
                Spacer(Modifier.width(12.dp))
                Text(value, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(0.55f))
            }
        }
    }
}

/** A web image loads only after the person asks, as everywhere else in the app. */
@Composable
private fun RichImage(src: String?, alt: String, caption: String?, maxHeight: Int?, modifier: Modifier) {
    val url = src?.takeIf(RichUi::safeHttpsUrl)
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (url == null) Text(alt.ifBlank { "Image" }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        else {
            var load by remember(url) { mutableStateOf(false) }
            if (load) AsyncImage(
                model = url, contentDescription = alt.ifBlank { null }, contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxWidth().heightIn(max = (maxHeight ?: 280).coerceIn(64, 600).dp).clip(MaterialTheme.shapes.medium),
            ) else {
                val host = runCatching { android.net.Uri.parse(url).host }.getOrNull().orEmpty()
                TextButton(onClick = { load = true }) {
                    Icon(Icons.Rounded.Image, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (host.isEmpty()) "Load image" else "Load image from $host", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (alt.isNotBlank()) Text(alt, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        caption?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

@Composable
private fun RichGallery(c: RichComponent, m: JsonElement, modifier: Modifier) {
    val items = RichUi.objects(c.props["items"], m).take(8)
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        c.props.text("title")?.let { Text(it, style = MaterialTheme.typography.titleSmall) }
        val cols = (RichUi.int(c.props["columns"]) ?: 2).coerceIn(1, 2)
        items.chunked(cols).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { item ->
                    Surface(color = nestedColor(), shape = MaterialTheme.shapes.medium, modifier = Modifier.weight(1f)) {
                        Box(Modifier.padding(8.dp)) { RichImage(item.text("src"), item.text("alt").orEmpty(), item.text("caption"), 200, Modifier) }
                    }
                }
                repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun RichDataTable(card: RichCard, c: RichComponent, modifier: Modifier) {
    val table = remember(card, c.id) { RichTable.read(c, card.model) }
    if (table.columns.isEmpty()) return
    var sort by remember(c.id) { mutableStateOf(table.defaultSort) }
    var shown by remember(c.id) { mutableIntStateOf(table.pageSize) }
    val ordered = remember(table, sort) { RichTable.sorted(table.rows, sort) }
    val sources = remember(card) { card.sources.associate { it.id to it.label } }
    val colWidth = 120.dp
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        table.title?.let { Text(it, style = MaterialTheme.typography.titleSmall) }
        Column(Modifier.horizontalScroll(rememberScrollState())) {
            Row {
                table.columns.forEach { col ->
                    val mine = sort?.takeIf { it.key == col.key }
                    Row(
                        Modifier.width(colWidth).heightIn(min = 48.dp).clip(MaterialTheme.shapes.small)
                            .clickable(onClickLabel = "Sort by ${col.label}", role = Role.Button) { sort = TableSort.next(sort, col.key) }
                            .semantics { stateDescription = mine?.spoken ?: TableSort.NOT_SORTED }
                            .padding(horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = if (col.numeric) Arrangement.End else Arrangement.Start,
                    ) {
                        Text(col.label, style = MaterialTheme.typography.labelLarge, maxLines = 2, overflow = TextOverflow.Ellipsis,
                            color = if (mine != null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = if (col.numeric) TextAlign.End else TextAlign.Start, modifier = Modifier.weight(1f, fill = false))
                        Box(Modifier.size(16.dp)) {
                            if (mine != null) Icon(if (mine.descending) Icons.Rounded.ArrowDownward else Icons.Rounded.ArrowUpward, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
            HorizontalDivider(Modifier.width(colWidth * table.columns.size))
            ordered.take(shown).forEach { row ->
                Row(Modifier.heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
                    table.columns.forEach { col -> TableCell(row[col.key], col, colWidth, table.rows, sources) }
                }
            }
            table.totals?.let { totals ->
                HorizontalDivider(Modifier.width(colWidth * table.columns.size))
                Row(Modifier.heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
                    table.columns.forEachIndexed { i, col ->
                        val text = totals[col.key]?.let { RichTable.cellText(JsonPrimitive(it), col) } ?: if (i == 0) "Total" else ""
                        Text(text, style = MaterialTheme.typography.labelLarge, textAlign = if (col.numeric) TextAlign.End else TextAlign.Start,
                            modifier = Modifier.width(colWidth).padding(horizontal = 6.dp))
                    }
                }
            }
        }
        if (ordered.size > shown) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("$shown of ${ordered.size} rows", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                TextButton(onClick = { shown += table.pageSize }) { Text("Show more") }
            }
        }
    }
}

@Composable
private fun TableCell(cell: JsonElement?, col: RichColumn, width: Dp, rows: List<JsonObject>, sources: Map<String, String>) {
    if (col.type == "bar") {
        val v = RichTable.number(cell)
        val max = remember(rows, col.key) { rows.mapNotNull { RichTable.number(it[col.key]) }.maxOrNull()?.takeIf { it > 0 } ?: 1.0 }
        Column(Modifier.width(width).padding(horizontal = 6.dp)) {
            Text(RichTable.cellText(cell, col), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.End, modifier = Modifier.fillMaxWidth())
            if (v != null) Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
                Box(Modifier.fillMaxWidth((v / max).toFloat().coerceIn(0f, 1f)).fillMaxHeight().clip(CircleShape).background(MaterialTheme.colorScheme.primary))
            }
        }
        return
    }
    Text(
        RichTable.cellText(cell, col) { sources[it] },
        style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis,
        textAlign = if (col.numeric) TextAlign.End else TextAlign.Start,
        color = if (cell == null || cell is kotlinx.serialization.json.JsonNull) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.width(width).padding(horizontal = 6.dp),
    )
}

// ---- lists ----

@Composable
private fun StatusIcon(state: String?, modifier: Modifier = Modifier) {
    val h = LocalHermesColors.current
    val (icon, tint, word) = when (state) {
        "done" -> Triple(Icons.Rounded.CheckCircle, h.success, "Done")
        "active" -> Triple(Icons.Rounded.RadioButtonChecked, MaterialTheme.colorScheme.primary, "In progress")
        "failed" -> Triple(Icons.Rounded.Error, MaterialTheme.colorScheme.error, "Failed")
        "blocked" -> Triple(Icons.Rounded.Block, MaterialTheme.colorScheme.error, "Blocked")
        "skipped" -> Triple(Icons.Rounded.SkipNext, MaterialTheme.colorScheme.onSurfaceVariant, "Skipped")
        "unknown" -> Triple(Icons.Rounded.HelpOutline, MaterialTheme.colorScheme.onSurfaceVariant, "Unknown")
        else -> Triple(Icons.Rounded.RadioButtonUnchecked, MaterialTheme.colorScheme.onSurfaceVariant, "Pending")
    }
    Icon(icon, word, modifier.size(20.dp), tint = tint)
}

@Composable
private fun RichTimeline(c: RichComponent, m: JsonElement, modifier: Modifier) {
    val items = RichUi.objects(c.props["items"], m).take(30)
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        c.props.text("title")?.let { Text(it, style = MaterialTheme.typography.titleSmall, modifier = Modifier.semantics { heading() }) }
        items.forEach { item ->
            Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
                StatusIcon(item.text("status") ?: "pending", Modifier.padding(top = 2.dp))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    item.text("date")?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    Text(item.text("label").orEmpty(), style = MaterialTheme.typography.bodyLarge)
                    item.text("text")?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
        }
    }
}

@Composable
private fun RichChecklist(c: RichComponent, m: JsonElement, modifier: Modifier) {
    val items = RichUi.objects(c.props["items"], m).take(32)
    val states = items.map { item ->
        item.text("state") ?: when (RichUi.bool(item["done"])) { true -> "done"; false -> "pending"; null -> "unknown" }
    }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        val title = RichUi.string(c.props["title"], m)
        if (title != null || RichUi.bool(c.props["showTally"]) == true) Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title.orEmpty(), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            if (RichUi.bool(c.props["showTally"]) == true) {
                Text("${states.count { it == "done" }} of ${states.size} done", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        items.forEachIndexed { i, item ->
            Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.Top) {
                when (states[i]) {
                    "done" -> Icon(Icons.Rounded.CheckBox, "Done", Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                    "pending" -> Icon(Icons.Rounded.CheckBoxOutlineBlank, "Not done", Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    else -> StatusIcon(states[i])
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(item.text("label").orEmpty(), style = MaterialTheme.typography.bodyMedium)
                    item.text("note")?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RichChips(c: RichComponent, m: JsonElement, modifier: Modifier) {
    val labels = RichUi.list(c.props["labels"], m).mapNotNull { (it as? JsonPrimitive)?.content }.take(24)
    FlowRow(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        labels.forEach { RichBadge(it, c.props.text("tone")) }
    }
}

@Composable
private fun RichSourceList(card: RichCard, c: RichComponent, modifier: Modifier) {
    val wanted = (c.props["sourceIds"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.content }?.toSet()
    val sources = card.sources.filter { wanted == null || it.id in wanted }
    if (sources.isEmpty()) return
    val uri = LocalUriHandler.current
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(c.props.text("title") ?: "Sources", style = MaterialTheme.typography.titleSmall, modifier = Modifier.semantics { heading() })
        sources.forEachIndexed { i, s ->
            Row(
                Modifier.fillMaxWidth().heightIn(min = 40.dp).clip(MaterialTheme.shapes.small)
                    .then(if (s.url != null) Modifier.clickable(onClickLabel = "Open source") { runCatching { uri.openUri(s.url) } } else Modifier)
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("${i + 1}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(20.dp))
                Column(Modifier.weight(1f)) {
                    Text(s.label, style = MaterialTheme.typography.bodyMedium, color = if (s.url != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                    val meta = listOfNotNull(s.url?.let { runCatching { android.net.Uri.parse(it).host }.getOrNull() }, s.kind, s.accessedAt?.let { "accessed $it" }).joinToString(" · ")
                    if (meta.isNotEmpty()) Text(meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    s.note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
                if (s.url != null) Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun RichCode(c: RichComponent, m: JsonElement, modifier: Modifier) {
    val code = RichUi.string(c.props["code"], m).orEmpty()
    val clipboard = LocalClipboardManager.current
    val numbered = RichUi.bool(c.props["showLines"]) == true
    val shown = if (!numbered) code else code.lines().let { lines ->
        val w = lines.size.toString().length
        lines.mapIndexed { i, l -> (i + 1).toString().padStart(w) + "  " + l }.joinToString("\n")
    }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Surface(color = MaterialTheme.colorScheme.surfaceContainerHighest, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth()) {
            Column {
                Row(Modifier.fillMaxWidth().padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(c.props.text("language").orEmpty(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                    TooltipIconButton(Icons.Rounded.ContentCopy, "Copy code", { clipboard.setText(AnnotatedString(code)) })
                }
                Box(Modifier.horizontalScroll(rememberScrollState())) {
                    SelectionContainer {
                        Text(shown, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall, softWrap = false, modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp))
                    }
                }
            }
        }
        c.props.text("caption")?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

@Composable
private fun RichAsOf(c: RichComponent, m: JsonElement, modifier: Modifier) {
    val observed = RichUi.string(c.props["observedAt"], m)
    val published = RichUi.string(c.props["publishedAt"], m)
    val line = listOfNotNull(observed?.let { "Observed $it" }, published?.let { "Published $it" }, c.props.text("note")).joinToString(" · ")
    if (line.isNotEmpty()) Text(line, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = modifier)
}

@Composable
private fun RichBarList(c: RichComponent, m: JsonElement, modifier: Modifier) {
    val items = RichUi.objects(c.props["items"], m).take(30).map { it.text("label").orEmpty() to RichTable.number(it["value"]) }
    val sorted = when (c.props.text("sort") ?: "desc") {
        "none" -> items
        "asc" -> items.sortedWith(compareBy<Pair<String, Double?>> { it.second == null }.thenBy { it.second ?: 0.0 })
        else -> items.sortedWith(compareBy<Pair<String, Double?>> { it.second == null }.thenByDescending { it.second ?: 0.0 })
    }
    val max = sorted.mapNotNull { it.second }.maxOrNull()?.takeIf { it > 0 } ?: 1.0
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        sorted.forEach { (label, value) ->
            Column(Modifier.semantics(mergeDescendants = true) {}) {
                Row(Modifier.fillMaxWidth()) {
                    Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(RichUi.formatNumber(value, c.props.text("format"), c.props.text("unit"), RichUi.int(c.props["precision"])),
                        style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.height(4.dp))
                Box(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
                    if (value != null && value > 0) Box(Modifier.fillMaxWidth((value / max).toFloat().coerceIn(0f, 1f)).fillMaxHeight().clip(CircleShape).background(MaterialTheme.colorScheme.primary))
                }
            }
        }
    }
}

@Composable
private fun RichHeatMap(c: RichComponent, m: JsonElement, modifier: Modifier) {
    val rows = RichUi.objects(c.props["rows"], m).mapNotNull { it.text("label") }.take(12)
    val cols = RichUi.objects(c.props["cols"], m).mapNotNull { it.text("label") }.take(12)
    val cells = RichUi.objects(c.props["cells"], m).associate { (it.text("row").orEmpty() to it.text("col").orEmpty()) to RichTable.number(it["value"]) }
    val values = cells.values.filterNotNull()
    val lo = values.minOrNull() ?: 0.0; val hi = values.maxOrNull() ?: 0.0
    val unit = c.props.text("unit"); val precision = RichUi.int(c.props["precision"])
    val showValues = RichUi.bool(c.props["showValues"]) == true
    val ink = MaterialTheme.colorScheme.primary
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Column(Modifier.horizontalScroll(rememberScrollState())) {
            Row {
                Spacer(Modifier.width(64.dp))
                cols.forEach { Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(52.dp)) }
            }
            rows.forEach { r ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(r, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(64.dp))
                    cols.forEach { col ->
                        val v = cells[r to col]
                        val shade = RichHeat.shade(v, lo, hi)
                        Box(
                            Modifier.padding(2.dp).size(48.dp, 36.dp).clip(MaterialTheme.shapes.extraSmall)
                                .background(if (shade == null) MaterialTheme.colorScheme.surfaceContainerHighest else ink.copy(alpha = 0.12f + 0.78f * shade))
                                .semantics { contentDescription = "$r, $col: " + if (v == null) "no value" else RichUi.formatNumber(v, null, unit, precision) },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (v == null) Text("—", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            else if (showValues) Text(RichUi.formatNumber(v, null, null, precision), style = MaterialTheme.typography.labelSmall,
                                color = if ((shade ?: 0f) > 0.55f) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface)
                        }
                    }
                }
            }
        }
        if (values.isNotEmpty()) Text("Observed ${RichUi.formatNumber(lo, null, unit, precision)} to ${RichUi.formatNumber(hi, null, unit, precision)}",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun RichPhases(c: RichComponent, m: JsonElement, modifier: Modifier) {
    val stages = RichUi.objects(c.props["stages"], m).take(12)
    val current = stages.indexOfFirst { it.text("state") == "active" }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        RichUi.string(c.props["title"], m)?.let { Text(it, style = MaterialTheme.typography.titleSmall) }
        val h = LocalHermesColors.current
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            stages.forEach { s ->
                val color = when (s.text("state")) {
                    "done" -> h.success
                    "active" -> MaterialTheme.colorScheme.primary
                    "blocked" -> MaterialTheme.colorScheme.error
                    "skipped" -> MaterialTheme.colorScheme.outlineVariant
                    else -> MaterialTheme.colorScheme.surfaceContainerHighest
                }
                Box(Modifier.weight(1f).height(8.dp).clip(CircleShape).background(color))
            }
        }
        Text(if (current >= 0) "Now: ${stages[current].text("label").orEmpty()}" else "No stage in progress",
            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (c.props.text("density") != "compact") stages.forEach { s ->
            Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
                StatusIcon(s.text("state"))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(s.text("label").orEmpty(), style = MaterialTheme.typography.bodyMedium)
                    val meta = listOfNotNull(s.text("note"), s.text("owner")?.let { "owner $it" }).joinToString(" · ")
                    if (meta.isNotEmpty()) Text(meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}
