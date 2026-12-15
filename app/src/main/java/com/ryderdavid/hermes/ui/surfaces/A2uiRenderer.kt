package com.ryderdavid.hermes.ui.surfaces

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BrokenImage
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import coil3.compose.AsyncImage
import com.ryderdavid.hermes.data.surfaces.SurfaceLocalState
import com.ryderdavid.hermes.data.surfaces.SurfaceLocalStore
import com.ryderdavid.hermes.data.surfaces.a2ui.A2uiComponent
import com.ryderdavid.hermes.data.surfaces.a2ui.A2uiDocument
import com.ryderdavid.hermes.data.surfaces.a2ui.A2uiEval
import com.ryderdavid.hermes.data.surfaces.a2ui.A2uiScope
import com.ryderdavid.hermes.data.surfaces.a2ui.DiagramPlacement
import com.ryderdavid.hermes.data.surfaces.a2ui.JsonPointer
import com.ryderdavid.hermes.data.surfaces.a2ui.displayText
import com.ryderdavid.hermes.data.surfaces.num
import com.ryderdavid.hermes.data.surfaces.str
import com.ryderdavid.hermes.ui.components.HermesTextField
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset

/**
 * Everything an A2UI component needs while drawing: the document, the
 * person's working copy of the data model, how they left the card's view
 * (open tab, sort, step) and where actions go.
 */
internal class A2uiCtx(
    val doc: A2uiDocument,
    val data: JsonElement,
    val setData: (String, JsonElement) -> Unit,
    val enabled: Boolean,
    val onAction: (String, JsonObject) -> Unit,
    val openUrl: (String) -> Unit,
    private val view: Map<String, String> = emptyMap(),
    private val setView: (String, String?) -> Unit = { _, _ -> },
    private val diagrams: Map<String, DiagramPlacement> = emptyMap(),
    private val setDiagram: (String, DiagramPlacement) -> Unit = { _, _ -> },
    /**
     * The card is still being written (streamed parts of a revision that has
     * not committed): nothing on it takes a tap, and its labels keep to one
     * line so rows hold their height while the text under them changes.
     */
    val provisional: Boolean = false,
    /** The surface is drawn inside a container of its host's (the chat's card). */
    hosted: Boolean = true,
) {
    /**
     * The Card that would only repeat the host's container: the root, or
     * the root's only child. It is drawn without a container of its own.
     */
    val hostCard: String? = if (!hosted) null else doc.root?.let { root ->
        when (root.type) {
            "Card" -> root.id
            "Column", "Row", "List" -> (root.props["children"] as? JsonArray)?.singleOrNull().str()?.takeIf { doc.components[it]?.type == "Card" }
            else -> null
        }
    }

    /** The lines a label may take. */
    val labelLines: Int get() = if (provisional) 1 else Int.MAX_VALUE

    /** One piece of [c]'s view state; a template item keeps its own. */
    fun viewOf(c: A2uiComponent, s: A2uiScope, slot: String): String? = view[SurfaceLocalState.viewKey(c.id, slot + s.basePath.orEmpty())]

    fun setViewOf(c: A2uiComponent, s: A2uiScope, slot: String, value: String?) = setView(SurfaceLocalState.viewKey(c.id, slot + s.basePath.orEmpty()), value)

    /** Where [c]'s nodes sat when the diagram was last drawn, or null for one not drawn yet. */
    fun placementOf(c: A2uiComponent, s: A2uiScope): DiagramPlacement? = diagrams[SurfaceLocalState.viewKey(c.id, s.basePath.orEmpty())]

    fun setPlacementOf(c: A2uiComponent, s: A2uiScope, placement: DiagramPlacement) = setDiagram(SurfaceLocalState.viewKey(c.id, s.basePath.orEmpty()), placement)
}

/** The deepest a component tree is drawn; deeper nesting is a broken payload. */
private const val MAX_DEPTH = 24

/** How many tonal containers the component being drawn already sits in. */
internal val LocalContainerNesting = compositionLocalOf { 0 }

/**
 * The colour of a quiet container inside a card: one tone up from what it
 * sits on, alternating as containers nest, so no outline is ever needed.
 */
@Composable
internal fun quietContainerColor(): Color =
    if (LocalContainerNesting.current % 2 == 0) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surfaceContainerHighest

/**
 * Draws an A2UI surface natively with Material 3 components: every
 * component of the Hermes catalog has a Compose counterpart, so no A2UI
 * card needs the WebView host. [enabled] is false for a closed card (its
 * inputs show what was answered but take nothing).
 *
 * What the person sets on the card (values, open tab) is kept in [local]
 * under [surfaceId], so it is still there when the card scrolls back into
 * the transcript or takes a new revision. Without a store the values last
 * as long as the composition. [provisional] marks a card still being
 * written: read-only throughout, with one-line labels. [hosted] says the
 * caller already draws a container round the surface (the chat's card).
 */
@Composable
fun A2uiSurface(
    doc: A2uiDocument,
    enabled: Boolean,
    onAction: (String, JsonObject) -> Unit,
    openUrl: (String) -> Unit,
    modifier: Modifier = Modifier,
    local: SurfaceLocalStore? = null,
    surfaceId: String? = doc.surfaceId,
    provisional: Boolean = false,
    hosted: Boolean = true,
) {
    val store = local ?: remember { SurfaceLocalStore() }
    val key = surfaceId.orEmpty()
    // Held as snapshot state and written through, so a text field sees its own keystroke at once.
    var state by remember(store, key) { mutableStateOf(store.state(key)) }
    LaunchedEffect(store, key) { store.states.collect { state = it[key] ?: SurfaceLocalState() } }
    fun write(next: SurfaceLocalState) {
        state = next
        store.update(key) { next }
    }
    // A new revision keeps the values whose key it still has with the same type, and drops the rest.
    // A card still being written is not a revision yet: its missing parts are only not here yet.
    LaunchedEffect(store, key, doc, provisional) { if (!provisional) write(state.rebased(doc.dataModel, doc.components.keys)) }
    val data = remember(doc.dataModel, state.edits) { state.dataOver(doc.dataModel) }
    val ctx = A2uiCtx(
        doc, data, { path, value -> write(state.edited(doc.dataModel, path, value)) }, enabled && !provisional, onAction, openUrl,
        view = state.view, setView = { k, v -> write(state.viewed(k, v)) },
        diagrams = state.diagrams, setDiagram = { k, p -> write(state.placed(k, p)) },
        provisional = provisional, hosted = hosted,
    )
    Column(modifier.fillMaxWidth()) {
        A2uiNode(ctx, "root", A2uiScope(data), 0, emptySet())
    }
}

/** The ids and scopes a ChildList names: explicit ids, or a template over a data-model list. */
internal fun childrenOf(ctx: A2uiCtx, raw: JsonElement?, scope: A2uiScope): List<Pair<String, A2uiScope>> = when (raw) {
    is JsonArray -> raw.mapNotNull { it.str()?.let { id -> id to scope } }
    is JsonObject -> {
        val template = raw["componentId"].str()
        val path = raw["path"].str() ?: raw["@path"].str()
        if (template == null || path == null) emptyList() else {
            val abs = JsonPointer.absolute(path, scope.basePath)
            val list = JsonPointer.get(ctx.data, abs) as? JsonArray
            list?.indices?.take(200)?.map { i -> template to scope.copy(data = ctx.data).child("${abs.trimEnd('/')}/$i", i) }.orEmpty()
        }
    }
    else -> emptyList()
}

@Composable
internal fun A2uiNode(ctx: A2uiCtx, id: String, scope: A2uiScope, depth: Int, path: Set<String>, modifier: Modifier = Modifier) {
    val c = ctx.doc.components[id] ?: return
    // A component that contains itself would never end.
    if (depth > MAX_DEPTH || id in path) return
    val next = path + id
    val s = scope.copy(data = ctx.data)
    when (c.type) {
        "Text" -> A2Text(ctx, c, s, modifier)
        "Image" -> A2Image(ctx, c, s, modifier)
        "Icon" -> Icon(a2uiIcon(c.props["name"].let { A2uiEval.string(it, s) }), null, modifier.size(24.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        "Row" -> A2Row(ctx, c, s, depth, next, modifier)
        "Column" -> A2Column(ctx, c, s, depth, next, modifier)
        "List" -> A2List(ctx, c, s, depth, next, modifier)
        "Card" -> A2Card(ctx, c, s, depth, next, modifier)
        "Tabs" -> A2Tabs(ctx, c, s, depth, next, modifier)
        "Modal" -> A2Modal(ctx, c, s, depth, next, modifier)
        "Divider" -> if (c.props["axis"].str() == "vertical") VerticalDivider(modifier.height(IntrinsicSize.Min)) else HorizontalDivider(modifier.padding(vertical = 4.dp))
        "Button" -> A2Button(ctx, c, s, depth, next, modifier)
        "TextField" -> A2TextField(ctx, c, s, modifier)
        "CheckBox" -> A2CheckBox(ctx, c, s, modifier)
        "ChoicePicker" -> A2ChoicePicker(ctx, c, s, modifier)
        "Slider" -> A2Slider(ctx, c, s, modifier)
        "DateTimeInput" -> A2DateTime(ctx, c, s, modifier)
        "Metric" -> A2Metric(c, s, modifier, ctx.labelLines)
        "StatusRow" -> A2StatusRow(c, s, modifier, ctx.labelLines)
        "Progress" -> A2Progress(c, s, modifier, ctx.labelLines)
        "Badge" -> A2Badge(A2uiEval.string(c.props["label"], s), c.props["tone"].str(), modifier)
        "Table" -> A2Table(ctx, c, s, modifier)
        "BarList" -> A2BarList(c, s, modifier)
        "Sparkline" -> A2Sparkline(c, s, modifier)
        "Chart" -> A2Chart(ctx, c, s, modifier)
        "Diagram" -> A2Diagram(ctx, c, s, modifier)
        "Sequence" -> A2Sequence(ctx, c, s, modifier)
        "OptionCompare" -> A2OptionCompare(ctx, c, s, modifier)
        "DecisionCard" -> A2DecisionCard(ctx, c, s, modifier)
        "CodeBlock" -> A2CodeBlock(c, s, modifier, live = !ctx.provisional)
        "FileRef" -> A2FileRef(c, s, modifier, live = !ctx.provisional)
        "Toggle" -> A2Toggle(ctx, c, s, modifier)
    }
}

// ---------------------------------------------------------------- actions and checks

/** The first failing `@checks` rule's message, or null when every rule passes. */
internal fun failingCheck(c: A2uiComponent, scope: A2uiScope): String? {
    val rules = (c.props["@checks"] ?: c.props["checks"]) as? JsonArray ?: return null
    for (rule in rules) {
        val o = rule as? JsonObject ?: continue
        if (!A2uiEval.truthy(A2uiEval.resolve(o["condition"], scope))) return o["message"].str() ?: "Check this field"
    }
    return null
}

/** Runs an A2UI action: an event goes to the gateway, `openUrl` opens a web link after this tap. */
internal fun runAction(ctx: A2uiCtx, action: JsonElement?, scope: A2uiScope) {
    val o = action as? JsonObject ?: return
    val event = o["event"] as? JsonObject
    if (event != null) {
        val name = event["name"].str() ?: return
        ctx.onAction(name, A2uiEval.context(event["context"] as? JsonObject, scope))
        return
    }
    val call = o["functionCall"] as? JsonObject ?: return
    if ((call["@call"] ?: call["call"]).str() == "openUrl") {
        val url = A2uiEval.string((call["args"] as? JsonObject)?.get("url"), scope)
        if (url.startsWith("https://") || url.startsWith("http://")) ctx.openUrl(url)
    }
}

/** True when [c]'s action is one the card may still run. */
private fun actionable(ctx: A2uiCtx, c: A2uiComponent, scope: A2uiScope): Boolean =
    ctx.enabled && failingCheck(c, scope) == null

// ---------------------------------------------------------------- basic components

@Composable
private fun A2Text(ctx: A2uiCtx, c: A2uiComponent, s: A2uiScope, modifier: Modifier) {
    val caption = c.props["variant"].str() == "caption"
    val text = A2uiEval.string(c.props["text"], s)
    if (text.isEmpty()) return
    Text(
        text,
        style = if (caption) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium,
        color = if (caption) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
        maxLines = ctx.labelLines, overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}

private val dataImage = Regex("^data:image/(png|jpeg|jpg|gif|webp);base64,", RegexOption.IGNORE_CASE)
private const val INLINE_IMAGE_MAX_BYTES = 2 * 1024 * 1024
private const val INLINE_IMAGE_MAX_SIDE = 8192
private const val INLINE_IMAGE_MAX_PIXELS = 24_000_000L

/** Decodes a `data:` raster image within the size limits the Flutter app keeps; null otherwise. */
internal fun decodeInlineImage(url: String): android.graphics.Bitmap? {
    val m = dataImage.find(url) ?: return null
    val bytes = runCatching { Base64.decode(url.substring(m.range.last + 1), Base64.DEFAULT) }.getOrNull() ?: return null
    if (bytes.size > INLINE_IMAGE_MAX_BYTES) return null
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    val w = bounds.outWidth; val h = bounds.outHeight
    if (w <= 0 || h <= 0 || w > INLINE_IMAGE_MAX_SIDE || h > INLINE_IMAGE_MAX_SIDE || w.toLong() * h > INLINE_IMAGE_MAX_PIXELS) return null
    var sample = 1
    while (w / sample > 2048) sample *= 2
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
}

@Composable
private fun A2Image(ctx: A2uiCtx, c: A2uiComponent, s: A2uiScope, modifier: Modifier) {
    val url = A2uiEval.string(c.props["url"], s)
    val description = A2uiEval.stringOrNull(c.props["description"], s)
    val variant = c.props["variant"].str()
    val fit = when (c.props["fit"].str()) {
        "cover" -> ContentScale.Crop
        "fill" -> ContentScale.FillBounds
        "none" -> ContentScale.None
        "scaleDown" -> ContentScale.Inside
        else -> ContentScale.Fit
    }
    val sized = when (variant) {
        "icon" -> modifier.size(24.dp)
        "avatar" -> modifier.size(40.dp).clip(CircleShape)
        "smallFeature" -> modifier.size(96.dp).clip(MaterialTheme.shapes.medium)
        "mediumFeature" -> modifier.size(160.dp).clip(MaterialTheme.shapes.medium)
        "largeFeature" -> modifier.fillMaxWidth().heightIn(max = 280.dp).clip(MaterialTheme.shapes.large)
        "header" -> modifier.fillMaxWidth().aspectRatio(2f).clip(MaterialTheme.shapes.large)
        else -> modifier.fillMaxWidth().heightIn(max = 240.dp).clip(MaterialTheme.shapes.medium)
    }
    if (url.startsWith("data:", ignoreCase = true)) {
        val bitmap = remember(url) { decodeInlineImage(url) }
        if (bitmap != null) {
            Image(bitmap.asImageBitmap(), description, sized, contentScale = fit)
        } else {
            Icon(Icons.Rounded.BrokenImage, description ?: "Image that could not be shown", modifier.size(24.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }
    if (!url.startsWith("https://") && !url.startsWith("http://")) return
    // A web image is a request a payload chose: it loads only after the owner asks.
    var load by remember(url) { mutableStateOf(false) }
    if (load) {
        AsyncImage(model = url, contentDescription = description, modifier = sized, contentScale = fit)
    } else {
        val host = runCatching { android.net.Uri.parse(url).host }.getOrNull().orEmpty()
        TextButton(onClick = { load = true }, enabled = !ctx.provisional, modifier = modifier) {
            Icon(Icons.Rounded.Image, null, Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(if (host.isEmpty()) "Load image" else "Load image from $host")
        }
    }
}

private fun horizontal(justify: String?): Arrangement.Horizontal = when (justify) {
    "center" -> Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
    "end" -> Arrangement.spacedBy(8.dp, Alignment.End)
    "spaceAround" -> Arrangement.SpaceAround
    "spaceBetween" -> Arrangement.SpaceBetween
    "spaceEvenly" -> Arrangement.SpaceEvenly
    else -> Arrangement.spacedBy(8.dp)
}

private fun vertical(justify: String?): Arrangement.Vertical = when (justify) {
    "center" -> Arrangement.spacedBy(8.dp, Alignment.CenterVertically)
    "end" -> Arrangement.spacedBy(8.dp, Alignment.Bottom)
    "spaceAround" -> Arrangement.SpaceAround
    "spaceBetween" -> Arrangement.SpaceBetween
    "spaceEvenly" -> Arrangement.SpaceEvenly
    else -> Arrangement.spacedBy(8.dp)
}

private fun weightOf(ctx: A2uiCtx, id: String): Float? =
    ctx.doc.components[id]?.props?.get("weight").num()?.toFloat()?.takeIf { it > 0f }

@Composable
private fun A2Row(ctx: A2uiCtx, c: A2uiComponent, s: A2uiScope, depth: Int, path: Set<String>, modifier: Modifier) {
    val align = when (c.props["align"].str()) {
        "start" -> Alignment.Top
        "end" -> Alignment.Bottom
        else -> Alignment.CenterVertically
    }
    Row(modifier.fillMaxWidth(), horizontalArrangement = horizontal(c.props["justify"].str()), verticalAlignment = align) {
        childrenOf(ctx, c.props["children"], s).forEach { (id, scope) ->
            val w = weightOf(ctx, id)
            A2uiNode(ctx, id, scope, depth + 1, path, if (w != null) Modifier.weight(w) else Modifier)
        }
    }
}

@Composable
private fun A2Column(ctx: A2uiCtx, c: A2uiComponent, s: A2uiScope, depth: Int, path: Set<String>, modifier: Modifier) {
    val align = when (c.props["align"].str()) {
        "center" -> Alignment.CenterHorizontally
        "end" -> Alignment.End
        else -> Alignment.Start
    }
    Column(modifier.fillMaxWidth(), verticalArrangement = vertical(c.props["justify"].str()), horizontalAlignment = align) {
        childrenOf(ctx, c.props["children"], s).forEach { (id, scope) -> A2uiNode(ctx, id, scope, depth + 1, path) }
    }
}

@Composable
private fun A2List(ctx: A2uiCtx, c: A2uiComponent, s: A2uiScope, depth: Int, path: Set<String>, modifier: Modifier) {
    val children = childrenOf(ctx, c.props["children"], s)
    if (c.props["direction"].str() == "horizontal") {
        Row(modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            children.forEach { (id, scope) -> A2uiNode(ctx, id, scope, depth + 1, path) }
        }
    } else {
        Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            children.forEach { (id, scope) -> A2uiNode(ctx, id, scope, depth + 1, path) }
        }
    }
}

/**
 * A Card. The chat already draws every surface in an outlined card, so a
 * Card at the root uses that container instead of drawing a second border
 * inside it; a Card deeper in the tree is a quiet tonal container. No
 * outline is ever stacked on another.
 */
@Composable
private fun A2Card(ctx: A2uiCtx, c: A2uiComponent, s: A2uiScope, depth: Int, path: Set<String>, modifier: Modifier) {
    val child = c.props["child"].str()
    if (c.id == ctx.hostCard) {
        Column(modifier.fillMaxWidth()) { child?.let { A2uiNode(ctx, it, s, depth + 1, path) } }
        return
    }
    Surface(color = quietContainerColor(), shape = MaterialTheme.shapes.medium, modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            CompositionLocalProvider(LocalContainerNesting provides LocalContainerNesting.current + 1) {
                child?.let { A2uiNode(ctx, it, s, depth + 1, path) }
            }
        }
    }
}

@Composable
private fun A2Tabs(ctx: A2uiCtx, c: A2uiComponent, s: A2uiScope, depth: Int, path: Set<String>, modifier: Modifier) {
    val tabs = (c.props["tabs"] as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()
    if (tabs.isEmpty()) return
    val index = (ctx.viewOf(c, s, "tab")?.toIntOrNull() ?: 0).coerceIn(0, tabs.lastIndex)
    Column(modifier.fillMaxWidth()) {
        PrimaryScrollableTabRow(selectedTabIndex = index, edgePadding = 0.dp, containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
            tabs.forEachIndexed { i, tab ->
                Tab(selected = i == index, onClick = { ctx.setViewOf(c, s, "tab", i.toString()) }, enabled = !ctx.provisional, text = { Text(A2uiEval.string(tab["title"], s), maxLines = 1, overflow = TextOverflow.Ellipsis) })
            }
        }
        Spacer(Modifier.height(12.dp))
        tabs[index]["child"].str()?.let { A2uiNode(ctx, it, s, depth + 1, path) }
    }
}

@Composable
private fun A2Modal(ctx: A2uiCtx, c: A2uiComponent, s: A2uiScope, depth: Int, path: Set<String>, modifier: Modifier) {
    var open by remember(c.id) { mutableStateOf(false) }
    Box(modifier.clickable(enabled = !ctx.provisional, onClickLabel = "Open") { open = true }) {
        c.props["trigger"].str()?.let { A2uiNode(ctx, it, s, depth + 1, path) }
    }
    if (open) {
        Dialog(onDismissRequest = { open = false }) {
            Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                Column(Modifier.padding(24.dp)) {
                    // The dialog is itself a container one tone up.
                    CompositionLocalProvider(LocalContainerNesting provides 1) {
                        c.props["content"].str()?.let { A2uiNode(ctx, it, s, depth + 1, path) }
                    }
                    Spacer(Modifier.height(16.dp))
                    TextButton(onClick = { open = false }, modifier = Modifier.align(Alignment.End)) { Text("Close") }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- inputs

@Composable
private fun A2Button(ctx: A2uiCtx, c: A2uiComponent, s: A2uiScope, depth: Int, path: Set<String>, modifier: Modifier) {
    val enabled = actionable(ctx, c, s)
    val onClick = { runAction(ctx, c.props["action"], s) }
    val content: @Composable RowScope.() -> Unit = {
        val child = c.props["child"].str()
        val childComponent = child?.let { ctx.doc.components[it] }
        // A Text child is the button's label; anything else is drawn as is.
        if (childComponent?.type == "Text") Text(A2uiEval.string(childComponent.props["text"], s))
        else if (child != null) A2uiNode(ctx, child, s, depth + 1, path)
    }
    when (c.props["variant"].str()) {
        "primary" -> Button(onClick = onClick, enabled = enabled, modifier = modifier, content = content)
        "borderless" -> TextButton(onClick = onClick, enabled = enabled, modifier = modifier, content = content)
        else -> FilledTonalButton(onClick = onClick, enabled = enabled, modifier = modifier, content = content)
    }
}

@Composable
private fun A2TextField(ctx: A2uiCtx, c: A2uiComponent, s: A2uiScope, modifier: Modifier) {
    val bound = A2uiEval.bindingPath(c.props["value"], s)
    val value = A2uiEval.string(c.props["value"], s)
    val variant = c.props["variant"].str()
    val error = failingCheck(c, s)
    var touched by remember(c.id, s.basePath) { mutableStateOf(false) }
    HermesTextField(
        value = value,
        onValueChange = { text ->
            touched = true
            if (bound != null) {
                val v: JsonElement = if (variant == "number") text.toDoubleOrNull()?.let { JsonPrimitive(it) } ?: JsonPrimitive(text) else JsonPrimitive(text)
                ctx.setData(bound, v)
            }
        },
        enabled = ctx.enabled,
        readOnly = bound == null,
        label = A2uiEval.stringOrNull(c.props["label"], s)?.let { { Text(it) } },
        placeholder = A2uiEval.stringOrNull(c.props["placeholder"], s)?.let { { Text(it) } },
        singleLine = variant != "longText",
        minLines = if (variant == "longText") 3 else 1,
        isError = touched && error != null,
        supportingText = if (touched && error != null) ({ Text(error) }) else null,
        visualTransformation = if (variant == "obscured") PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
        keyboardOptions = KeyboardOptions(keyboardType = when (variant) {
            "number" -> KeyboardType.Decimal
            "obscured" -> KeyboardType.Password
            else -> KeyboardType.Text
        }),
        modifier = modifier.fillMaxWidth(),
    )
}

@Composable
private fun A2CheckBox(ctx: A2uiCtx, c: A2uiComponent, s: A2uiScope, modifier: Modifier) {
    val bound = A2uiEval.bindingPath(c.props["value"], s)
    val checked = A2uiEval.bool(c.props["value"], s)
    Row(
        modifier.fillMaxWidth().heightIn(min = 48.dp)
            .toggleable(checked, enabled = ctx.enabled && bound != null, role = Role.Checkbox) { v -> bound?.let { ctx.setData(it, JsonPrimitive(v)) } },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = null, enabled = ctx.enabled)
        Spacer(Modifier.width(12.dp))
        Text(A2uiEval.string(c.props["label"], s), style = MaterialTheme.typography.bodyLarge, maxLines = ctx.labelLines, overflow = TextOverflow.Ellipsis)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun A2ChoicePicker(ctx: A2uiCtx, c: A2uiComponent, s: A2uiScope, modifier: Modifier) {
    val bound = A2uiEval.bindingPath(c.props["value"], s)
    val selected = A2uiEval.stringList(c.props["value"], s)
    val single = c.props["variant"].str() != "multipleSelection"
    val options = (c.props["options"] as? JsonArray)?.mapNotNull { o ->
        val obj = o as? JsonObject ?: return@mapNotNull null
        val value = obj["value"].str() ?: return@mapNotNull null
        value to A2uiEval.string(obj["label"], s).ifEmpty { value }
    }.orEmpty()
    fun choose(value: String) {
        val next = if (single) listOf(value) else if (value in selected) selected - value else selected + value
        bound?.let { ctx.setData(it, JsonArray(next.map(::JsonPrimitive))) }
    }
    Column(modifier.fillMaxWidth()) {
        A2uiEval.stringOrNull(c.props["label"], s)?.let {
            Text(it, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(4.dp))
        }
        if (c.props["displayStyle"].str() == "chips") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                options.forEach { (value, label) ->
                    FilterChip(selected = value in selected, onClick = { choose(value) }, label = { Text(label) }, enabled = ctx.enabled && bound != null)
                }
            }
        } else {
            options.forEach { (value, label) ->
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        .toggleable(value in selected, enabled = ctx.enabled && bound != null, role = if (single) Role.RadioButton else Role.Checkbox) { choose(value) },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (single) RadioButton(selected = value in selected, onClick = null, enabled = ctx.enabled)
                    else Checkbox(checked = value in selected, onCheckedChange = null, enabled = ctx.enabled)
                    Spacer(Modifier.width(12.dp))
                    Text(label, style = MaterialTheme.typography.bodyLarge, maxLines = ctx.labelLines, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun A2Slider(ctx: A2uiCtx, c: A2uiComponent, s: A2uiScope, modifier: Modifier) {
    val bound = A2uiEval.bindingPath(c.props["value"], s)
    val min = c.props["min"].num()?.toFloat() ?: 0f
    val max = (c.props["max"].num()?.toFloat() ?: 100f).coerceAtLeast(min + 0.0001f)
    val value = (A2uiEval.number(c.props["value"], s)?.toFloat() ?: min).coerceIn(min, max)
    val steps = c.props["steps"].num()?.toInt()?.coerceIn(0, 1000) ?: 0
    val label = A2uiEval.stringOrNull(c.props["label"], s)
    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth()) {
            Text(label.orEmpty(), style = MaterialTheme.typography.labelLarge, maxLines = ctx.labelLines, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Text(JsonPrimitive(value.toDouble()).displayText().let { if (it.contains('.')) "%.2f".format(value) else it }, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
        Slider(
            value = value,
            onValueChange = { v -> bound?.let { ctx.setData(it, JsonPrimitive(if (steps > 0 || (min % 1f == 0f && max % 1f == 0f)) Math.round(v).toDouble() else v.toDouble())) } },
            valueRange = min..max,
            steps = if (steps > 1) steps - 1 else 0,
            enabled = ctx.enabled && bound != null,
            modifier = Modifier.semantics { if (label != null) contentDescription = label },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun A2DateTime(ctx: A2uiCtx, c: A2uiComponent, s: A2uiScope, modifier: Modifier) {
    val bound = A2uiEval.bindingPath(c.props["value"], s)
    val value = A2uiEval.string(c.props["value"], s)
    val enableDate = (c.props["enableDate"] as? JsonPrimitive)?.content != "false"
    val enableTime = (c.props["enableTime"] as? JsonPrimitive)?.content == "true"
    var picking by remember { mutableStateOf(0) } // 0 none, 1 date, 2 time
    val label = A2uiEval.stringOrNull(c.props["label"], s) ?: if (enableTime && !enableDate) "Time" else "Date"
    HermesTextField(
        value = value,
        onValueChange = {},
        readOnly = true,
        enabled = ctx.enabled,
        label = { Text(label) },
        trailingIcon = {
            TextButton(onClick = { picking = if (enableDate) 1 else 2 }, enabled = ctx.enabled && bound != null) { Text("Pick") }
        },
        modifier = modifier.fillMaxWidth(),
    )
    var pickedDate by remember { mutableStateOf<LocalDate?>(null) }
    if (picking == 1) {
        val state = rememberDatePickerState()
        DatePickerDialog(
            onDismissRequest = { picking = 0 },
            confirmButton = {
                TextButton(onClick = {
                    val date = state.selectedDateMillis?.let { Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate() }
                    if (date != null && bound != null) {
                        if (enableTime) { pickedDate = date; picking = 2 } else { ctx.setData(bound, JsonPrimitive(date.toString())); picking = 0 }
                    } else picking = 0
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { picking = 0 }) { Text("Cancel") } },
        ) { DatePicker(state) }
    }
    if (picking == 2) {
        val state = rememberTimePickerState()
        Dialog(onDismissRequest = { picking = 0 }) {
            androidx.compose.material3.Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    TimePicker(state)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = { picking = 0 }) { Text("Cancel") }
                        TextButton(onClick = {
                            val time = LocalTime.of(state.hour, state.minute)
                            val text = pickedDate?.let { "${it}T$time" } ?: time.toString()
                            bound?.let { ctx.setData(it, JsonPrimitive(text)) }
                            picking = 0
                        }) { Text("OK") }
                    }
                }
            }
        }
    }
}

@Composable
private fun A2Toggle(ctx: A2uiCtx, c: A2uiComponent, s: A2uiScope, modifier: Modifier) {
    val bound = A2uiEval.bindingPath(c.props["value"], s)
    val checked = A2uiEval.bool(c.props["value"], s)
    val detail = A2uiEval.stringOrNull(c.props["detail"], s)
    Row(
        modifier.fillMaxWidth().heightIn(min = 56.dp)
            .toggleable(checked, enabled = ctx.enabled, role = Role.Switch) { v ->
                bound?.let { ctx.setData(it, JsonPrimitive(v)) }
                if (c.props["action"] != null) runAction(ctx, c.props["action"], s.copy(data = bound?.let { p -> JsonPointer.set(ctx.data, p, JsonPrimitive(v)) } ?: ctx.data))
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        c.props["icon"].str()?.let {
            Icon(a2uiIcon(it), null, Modifier.size(24.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(16.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(A2uiEval.string(c.props["label"], s), style = MaterialTheme.typography.bodyLarge, maxLines = ctx.labelLines, overflow = TextOverflow.Ellipsis)
            detail?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = ctx.labelLines, overflow = TextOverflow.Ellipsis) }
        }
        Spacer(Modifier.width(12.dp))
        androidx.compose.material3.Switch(checked = checked, onCheckedChange = null, enabled = ctx.enabled)
    }
}

// ---------------------------------------------------------------- choices

@Composable
private fun A2OptionCompare(ctx: A2uiCtx, c: A2uiComponent, s: A2uiScope, modifier: Modifier) {
    val options = (c.props["options"] as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { o ->
            val recommended = (o["recommended"] as? JsonPrimitive)?.content == "true"
            // Quiet tonal containers inside the host's card; only the recommended option is ringed.
            Surface(
                color = quietContainerColor(), shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth(),
                border = if (recommended) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(o["title"].str().orEmpty(), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        if (recommended) A2Badge("Recommended", "info")
                    }
                    o["summary"].str()?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    (o["points"] as? JsonArray)?.mapNotNull { it as? JsonObject }?.forEach { p ->
                        Row(Modifier.fillMaxWidth()) {
                            Text(p["label"].str().orEmpty(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                            Text(A2uiEval.string(p["value"], s), style = MaterialTheme.typography.bodyMedium, color = toneColor(p["tone"].str()))
                        }
                    }
                    if (o["action"] != null) {
                        FilledTonalButton(onClick = { runAction(ctx, o["action"], s) }, enabled = ctx.enabled, modifier = Modifier.align(Alignment.End)) {
                            Text("Choose ${o["title"].str().orEmpty()}".trim())
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun A2DecisionCard(ctx: A2uiCtx, c: A2uiComponent, s: A2uiScope, modifier: Modifier) {
    val choices = (c.props["choices"] as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()
    val recommendation = c.props["recommendation"].str()
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(A2uiEval.string(c.props["question"], s), style = MaterialTheme.typography.titleMedium, maxLines = ctx.labelLines, overflow = TextOverflow.Ellipsis)
        A2uiEval.stringOrNull(c.props["context"], s)?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = ctx.labelLines, overflow = TextOverflow.Ellipsis) }
        choices.forEach { choice ->
            val id = choice["id"].str()
            val recommended = id != null && id == recommendation
            val content: @Composable RowScope.() -> Unit = {
                Column(Modifier.weight(1f)) {
                    Text(choice["label"].str().orEmpty())
                    choice["detail"].str()?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                }
                if (recommended) Text("Recommended", style = MaterialTheme.typography.labelSmall)
            }
            val onClick = { runAction(ctx, choice["action"], s) }
            if (recommended) Button(onClick, Modifier.fillMaxWidth(), enabled = ctx.enabled, content = content)
            else FilledTonalButton(onClick, Modifier.fillMaxWidth(), enabled = ctx.enabled, content = content)
        }
    }
}

// ---------------------------------------------------------------- helpers shared by the data components

/** Reads a value that may be a literal list or a binding to one. */
internal fun resolvedList(raw: JsonElement?, s: A2uiScope): List<JsonElement> = when (val r = A2uiEval.resolve(raw, s)) {
    is JsonArray -> r
    else -> emptyList()
}

internal fun JsonElement?.isNullish() = this == null || this is JsonNull

@Composable
internal fun ColumnScope.Caption(text: String?) {
    if (!text.isNullOrBlank()) Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
