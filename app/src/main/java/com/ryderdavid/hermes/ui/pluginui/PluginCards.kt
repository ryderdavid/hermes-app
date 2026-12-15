package com.ryderdavid.hermes.ui.pluginui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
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
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.ryderdavid.hermes.data.pluginui.AtlasCanvasInfo
import com.ryderdavid.hermes.data.pluginui.AtlasEvent
import com.ryderdavid.hermes.data.pluginui.AtlasHost
import com.ryderdavid.hermes.data.pluginui.BoardProbe
import com.ryderdavid.hermes.data.pluginui.MockReview
import com.ryderdavid.hermes.data.pluginui.MockReviewLink
import com.ryderdavid.hermes.data.pluginui.MockReviews
import com.ryderdavid.hermes.data.pluginui.PluginFetch
import com.ryderdavid.hermes.data.pluginui.PluginUiApi
import com.ryderdavid.hermes.data.pluginui.TranscriptMarkers
import com.ryderdavid.hermes.ui.components.TooltipIconButton
import com.ryderdavid.hermes.ui.surfaces.LocalChatComposer
import com.ryderdavid.hermes.ui.surfaces.SurfaceWorkspaceDialog
import com.ryderdavid.hermes.ui.theme.LocalHermesColors
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject

private val InlineShape = RoundedCornerShape(24.dp)

/** The shared inline card: an icon, a title, a line under it and an Open button. */
@Composable
private fun OpenCard(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, subtitle: String, openLabel: String, onOpen: () -> Unit, modifier: Modifier) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = InlineShape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
    ) {
        Row(Modifier.fillMaxWidth().heightIn(min = 72.dp).padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.secondaryContainer, contentColor = MaterialTheme.colorScheme.onSecondaryContainer) {
                Icon(icon, null, Modifier.padding(10.dp).size(24.dp))
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.width(8.dp))
            Button(onClick = onOpen) { Text(openLabel) }
        }
    }
}

/** The chat composer under a full-screen view, when the view sits in a chat. */
@Composable
private fun ComposerUnder() {
    val chatComposer = LocalChatComposer.current ?: return
    Box(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 10.dp), contentAlignment = Alignment.Center) {
        chatComposer(Modifier)
    }
}

// ---- Atlas ----

/**
 * A `::atlas{id rev}` marker: the canvas's title and an Open button. Open shows the exported
 * canvas full height; what the person changes there is kept as the canvas's draft, and a canvas
 * action puts its text in the composer (never sends it). A 404 shows the marker as plain text.
 */
@Composable
fun AtlasInlineCard(canvasId: String, revision: Int?, raw: String, modifier: Modifier = Modifier) {
    val api = rememberPluginUiApi()
    var attempt by remember(canvasId) { mutableIntStateOf(0) }
    var info by remember(api, canvasId) { mutableStateOf<PluginFetch<AtlasCanvasInfo>?>(null) }
    var open by remember { mutableStateOf(false) }
    LaunchedEffect(api, canvasId, attempt) { info = api.atlasCanvas(canvasId) }
    when (val r = info) {
        null -> QuietLine("Loading canvas…", modifier, loading = true)
        PluginFetch.Missing -> SelectionContainer(modifier) { Text(raw, style = MaterialTheme.typography.bodyLarge) }
        is PluginFetch.Failed -> QuietLine("Canvas unavailable · tap to retry", modifier, onClick = { info = null; attempt++ })
        is PluginFetch.Ok -> {
            val c = r.value
            val shownRev = revision ?: c.revision
            val subtitle = if (revision != null && revision < c.revision) "Canvas · revision $shownRev (now ${c.revision})" else "Canvas · revision ${c.revision}"
            OpenCard(Icons.Rounded.Draw, c.title, subtitle, "Open", { open = true }, modifier)
            if (open) {
                SurfaceWorkspaceDialog(c.title, onDismiss = { open = false }) {
                    AtlasCanvasView(api, c, Modifier.fillMaxWidth().weight(1f))
                    ComposerUnder()
                }
            }
        }
    }
}

@Composable
private fun AtlasCanvasView(api: PluginUiApi, info: AtlasCanvasInfo, modifier: Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val plugin = LocalChatPluginContext.current
    val putInComposer by rememberUpdatedState(plugin?.putInComposer)
    val scheme = MaterialTheme.colorScheme
    val extended = LocalHermesColors.current
    val dark = scheme.surface.luminance() < 0.5f
    val background = String.format("#%06X", scheme.surface.toArgb() and 0xFFFFFF)
    val nativeCss = remember(scheme, extended, dark) { NativePluginThemeCss.atlasCanvasCss(scheme, extended, dark) }
    var page by remember(info.id) { mutableStateOf<Pair<String, String>?>(null) }
    var failure by remember(info.id) { mutableStateOf<String?>(null) }
    var attempt by remember(info.id) { mutableIntStateOf(0) }
    // The revision the canvas reports in `ready`; a draft is saved against it.
    var baseRevision by remember(info.id) { mutableIntStateOf(info.revision) }
    var pendingSave by remember { mutableStateOf<Job?>(null) }

    LaunchedEffect(info.id, attempt, nativeCss) {
        failure = null
        val draft = async { api.atlasDraft(info.id) }
        when (val export = api.atlasExport(info.id)) {
            is PluginFetch.Ok -> {
                val kept = draft.await()?.takeIf { it.baseRevision == info.revision }?.canvas
                val styledExport = NativePluginThemeCss.injectStyle(export.value, nativeCss)
                page = AtlasHost.hostPage(AtlasHost.hello(dark, kept), background) to styledExport
            }
            PluginFetch.Missing -> failure = "This canvas is no longer on the server."
            is PluginFetch.Failed -> failure = export.message
        }
    }

    val onEvent: (AtlasEvent) -> Unit = { event ->
        when (event) {
            is AtlasEvent.Ready -> event.revision?.takeIf { it >= 1 }?.let { baseRevision = it }
            is AtlasEvent.State -> if (event.changed) {
                // Typing and dragging send many states: keep the last one after a short pause.
                pendingSave?.cancel()
                val canvas: JsonObject = event.canvas
                val base = baseRevision
                pendingSave = scope.launch {
                    delay(700)
                    runCatching { api.saveAtlasDraft(info.id, canvas, base) }
                }
            }
            is AtlasEvent.Action -> putInComposer?.invoke(event.text)
            is AtlasEvent.Height, AtlasEvent.Fullscreen -> Unit
        }
    }

    Box(modifier) {
        val p = page
        when {
            failure != null -> Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                Text(failure.orEmpty(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.size(12.dp))
                Button(onClick = { attempt++ }) { Text("Try again") }
            }
            p == null -> LoadingIndicator(Modifier.align(Alignment.Center))
            else -> {
                val latest by rememberUpdatedState(onEvent)
                val host = remember(p) { AtlasCanvasWebView(context) { e -> latest(e) } }
                DisposableEffect(host) {
                    if (!host.load(p.first, p.second)) failure = "This phone's WebView is too old to show canvases."
                    onDispose { host.destroy() }
                }
                AndroidView(factory = { host.view }, modifier = Modifier.fillMaxSize())
            }
        }
    }
}

// ---- mock-review ----

/**
 * The review boards to show under one reply: every board link in its text (rendered immediately
 * with fallback metadata and enriched once the plugin list loads), plus, on the newest finished
 * reply, this chat's boards that no message links.
 */
@Composable
fun MockReviewCards(text: String, isLatestReply: Boolean, modifier: Modifier = Modifier) {
    val links = remember(text) { TranscriptMarkers.mockReviewLinks(text) }
    val plugin = LocalChatPluginContext.current
    val wantsUnlinked = isLatestReply && plugin?.sessionId != null
    if (links.isEmpty() && !wantsUnlinked) return
    val api = rememberPluginUiApi()
    var reviews by remember(api) { mutableStateOf<List<MockReview>?>(null) }
    LaunchedEffect(api, text, isLatestReply) {
        reviews = (api.mockReviews() as? PluginFetch.Ok)?.value ?: emptyList()
    }
    val all = reviews.orEmpty()
    val byId = all.associateBy { it.reviewId }
    val linked = links.map { link -> link to (byId[link.reviewId] ?: MockReviews.fallback(link)) }
    val unlinked = if (!wantsUnlinked || reviews == null) emptyList() else MockReviews.forChat(all, plugin?.sessionId)
        .filter { it.reviewId !in plugin!!.linkedReviewIds }
        .map { null to it }
    val cards = linked + unlinked
    if (cards.isEmpty()) return
    Column(modifier.fillMaxWidth().padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        cards.forEach { (link, review) -> MockReviewCard(api, review, link) }
    }
}

@Composable
private fun MockReviewCard(api: PluginUiApi, review: MockReview, link: MockReviewLink?) {
    var open by remember { mutableStateOf(false) }
    val subtitle = listOfNotNull(
        "Review board",
        review.status?.replaceFirstChar { it.uppercase() },
        review.rounds?.let { if (it == 1) "1 round" else "$it rounds" },
    ).joinToString(" · ")
    OpenCard(Icons.Rounded.Dashboard, review.title, subtitle, "Open", { open = true }, Modifier)
    if (open) {
        MockReviewDialog(api = api, review = review, link = link, onDismiss = { open = false })
    }
}

/** Full-screen in-app dialog showing a live or read-only Mock Review board. */
@Composable
fun MockReviewDialog(
    api: PluginUiApi,
    review: MockReview,
    onDismiss: () -> Unit,
    link: MockReviewLink? = null,
) {
    val url = MockReviews.boardUrl(link, review)
    SurfaceWorkspaceDialog(review.title, onDismiss = onDismiss, actions = {
        val context = LocalContext.current
        if (url != null) TooltipIconButton(Icons.AutoMirrored.Rounded.OpenInNew, "Open in browser", { openExternally(context, url) })
    }) {
        MockBoardView(api, review, url, Modifier.fillMaxWidth().weight(1f))
    }
}

/**
 * The live board when its server answers; otherwise the plugin's read-only page, with a line saying so.
 *
 * No sign-in yet: the board server treats loopback as its owner, so a phone on `adb reverse
 * tcp:8790 tcp:8790` gets the owner's board. Over the tailnet the board would need (not done):
 * the board server published there (`tailscale serve --https=8790 http://127.0.0.1:8790`), the
 * plugin's `public_base` (or `default_host: tailnet`) so the links it writes name that address,
 * and an owner sign-in: a one-time `hermes mockreview login` link opened in this WebView, whose
 * `mr_session` cookie the WebView then keeps (cookies are on and flushed here for that reason).
 */
@Composable
private fun MockBoardView(api: PluginUiApi, review: MockReview, url: String?, modifier: Modifier) {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    val extended = LocalHermesColors.current
    val isDark = scheme.surface.luminance() < 0.5f
    val nativeCss = remember(scheme, extended, isDark) { NativePluginThemeCss.mockBoardCss(scheme, extended, isDark) }
    // null while checking; true = live board; false = read-only copy.
    var live by remember(review.reviewId) { mutableStateOf<Boolean?>(null) }
    var readOnly by remember(review.reviewId) { mutableStateOf<PluginFetch<String>?>(null) }
    LaunchedEffect(review.reviewId, url) {
        live = url != null && BoardProbe.reachable(url)
        if (live == false) readOnly = api.mockReviewView(review.reviewId)
    }
    Column(modifier) {
        when (live) {
            null -> Box(Modifier.fillMaxSize()) { LoadingIndicator(Modifier.align(Alignment.Center)) }
            true -> {
                val plugin = LocalChatPluginContext.current
                val sendToChat by rememberUpdatedState(plugin?.sendToChat)
                val board = remember(url, review.reviewId) {
                    MockBoardWebView(context, onFeedbackSubmitted = {
                        sendToChat?.invoke("Check feedback for mock review ${review.reviewId}")
                    }).also {
                        it.setDarkTheme(isDark)
                        it.setNativeThemeCss(nativeCss)
                    }
                }
                LaunchedEffect(board, isDark, nativeCss) {
                    board.setDarkTheme(isDark)
                    board.setNativeThemeCss(nativeCss)
                }
                DisposableEffect(board) {
                    board.loadBoard(url!!)
                    onDispose { board.destroy() }
                }
                AndroidView(factory = { board.view }, modifier = Modifier.fillMaxSize())
            }
            false -> {
                Text(
                    "The live board is not reachable from this phone; this is a read-only copy of the latest round.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
                when (val r = readOnly) {
                    null -> Box(Modifier.fillMaxSize()) { LoadingIndicator(Modifier.align(Alignment.Center)) }
                    is PluginFetch.Ok -> {
                        val board = remember(r.value) {
                            MockBoardWebView(context).also {
                                it.setDarkTheme(isDark)
                                it.setNativeThemeCss(nativeCss)
                            }
                        }
                        LaunchedEffect(board, isDark, nativeCss) {
                            board.setDarkTheme(isDark)
                            board.setNativeThemeCss(nativeCss)
                        }
                        DisposableEffect(board) {
                            board.loadReadOnly(r.value)
                            onDispose { board.destroy() }
                        }
                        AndroidView(factory = { board.view }, modifier = Modifier.fillMaxSize())
                    }
                    else -> Text("This board could not be loaded.", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(16.dp))
                }
            }
        }
    }
}
