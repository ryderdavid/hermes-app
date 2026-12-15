package com.ryderdavid.hermes.ui.artifacts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoGraph
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.RateReview
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import com.ryderdavid.hermes.data.pluginui.AtlasCanvasSummary
import com.ryderdavid.hermes.data.pluginui.MockReview
import com.ryderdavid.hermes.data.pluginui.OpenDesignProject
import com.ryderdavid.hermes.data.pluginui.PluginFetch
import com.ryderdavid.hermes.data.pluginui.RichCard
import com.ryderdavid.hermes.data.pluginui.RichViewSummary
import com.ryderdavid.hermes.ui.components.HermesScaffold
import com.ryderdavid.hermes.ui.components.MessageState
import com.ryderdavid.hermes.ui.components.TabHeaderIcon
import com.ryderdavid.hermes.ui.components.belowHeader
import com.ryderdavid.hermes.ui.pluginui.AtlasInlineCard
import com.ryderdavid.hermes.ui.pluginui.MockReviewDialog
import com.ryderdavid.hermes.ui.pluginui.RichCardView
import com.ryderdavid.hermes.ui.pluginui.rememberPluginUiApi
import com.ryderdavid.hermes.ui.shell.ServerMenuButton
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

enum class ArtifactFilter(val label: String) {
    All("All"),
    Designs("Designs"),
    Canvases("Canvases"),
    RichCards("Rich Cards"),
    Reviews("Reviews"),
}

sealed interface ArtifactEntry {
    val id: String
    val title: String
    val subtitle: String
    val sourceLabel: String
    val updatedAt: String?

    data class Canvas(val summary: AtlasCanvasSummary) : ArtifactEntry {
        override val id: String = "atlas:${summary.id}"
        override val title: String = summary.title
        override val subtitle: String = "Interactive Atlas canvas · rev ${summary.revision}"
        override val sourceLabel: String = "Atlas Canvas"
        override val updatedAt: String? = summary.updatedAt
    }

    data class Rich(val summary: RichViewSummary) : ArtifactEntry {
        override val id: String = "rich:${summary.id}"
        override val title: String = summary.title
        override val subtitle: String = summary.subtitle?.takeIf { it.isNotBlank() } ?: "Evidence-backed rich card"
        override val sourceLabel: String = "Rich Card"
        override val updatedAt: String? = summary.updatedAt
    }

    data class Review(val review: MockReview) : ArtifactEntry {
        override val id: String = "review:${review.reviewId}"
        override val title: String = review.title
        override val subtitle: String = buildString {
            review.rounds?.let { append("Round $it") }
            review.status?.takeIf { it.isNotBlank() }?.let {
                if (isNotEmpty()) append(" · ")
                append(it.replaceFirstChar { c -> c.uppercase() })
            }
            if (isEmpty()) append("Mock review board")
        }
        override val sourceLabel: String = "Mock Review"
        override val updatedAt: String? = review.updatedAt
    }

    data class Design(val project: OpenDesignProject) : ArtifactEntry {
        override val id: String = "opendesign:${project.id}"
        override val title: String = project.title
        override val subtitle: String = project.designSystem?.let { "OpenDesign · $it" } ?: "OpenDesign prototype"
        override val sourceLabel: String = "OpenDesign"
        override val updatedAt: String? = project.updatedAt
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArtifactsScreen(onNavigate: (NavKey) -> Unit) {
    val api = rememberPluginUiApi()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var filter by rememberSaveable { mutableStateOf(ArtifactFilter.All) }
    var loading by remember { mutableStateOf(true) }
    var refreshing by remember { mutableStateOf(false) }
    var items by remember { mutableStateOf<List<ArtifactEntry>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }

    var selectedCanvas by remember { mutableStateOf<AtlasCanvasSummary?>(null) }
    var selectedRichCard by remember { mutableStateOf<RichCard?>(null) }
    var selectedReview by remember { mutableStateOf<MockReview?>(null) }
    var selectedDesign by remember { mutableStateOf<Pair<OpenDesignProject, String>?>(null) }
    var loadingId by remember { mutableStateOf<String?>(null) }

    suspend fun load(fresh: Boolean) {
        val (canvases, views, reviews, designs) = coroutineScope {
            val c = async { api.atlasCanvases() }
            val v = async { api.richViews() }
            val r = async { api.mockReviews(fresh = fresh) }
            val d = async { api.openDesignProjects() }
            listOf(c.await(), v.await(), r.await(), d.await())
        }
        @Suppress("UNCHECKED_CAST")
        val canvasesFetch = canvases as PluginFetch<List<AtlasCanvasSummary>>
        @Suppress("UNCHECKED_CAST")
        val viewsFetch = views as PluginFetch<List<RichViewSummary>>
        @Suppress("UNCHECKED_CAST")
        val reviewsFetch = reviews as PluginFetch<List<MockReview>>
        @Suppress("UNCHECKED_CAST")
        val designsFetch = designs as PluginFetch<List<OpenDesignProject>>

        val combined = buildList {
            if (designsFetch is PluginFetch.Ok) designsFetch.value.forEach { add(ArtifactEntry.Design(it)) }
            if (canvasesFetch is PluginFetch.Ok) canvasesFetch.value.forEach { add(ArtifactEntry.Canvas(it)) }
            if (viewsFetch is PluginFetch.Ok) viewsFetch.value.forEach { add(ArtifactEntry.Rich(it)) }
            if (reviewsFetch is PluginFetch.Ok) reviewsFetch.value.forEach { add(ArtifactEntry.Review(it)) }
        }.sortedByDescending { it.updatedAt ?: "" }

        val failures = listOf(canvasesFetch, viewsFetch, reviewsFetch, designsFetch).filterIsInstance<PluginFetch.Failed>()
        items = combined
        error = if (combined.isEmpty() && failures.size == 4) failures.first().message else null
        loading = false
        refreshing = false
    }

    LaunchedEffect(api) { load(fresh = false) }

    val filtered = remember(items, filter) {
        when (filter) {
            ArtifactFilter.All -> items
            ArtifactFilter.Designs -> items.filterIsInstance<ArtifactEntry.Design>()
            ArtifactFilter.Canvases -> items.filterIsInstance<ArtifactEntry.Canvas>()
            ArtifactFilter.RichCards -> items.filterIsInstance<ArtifactEntry.Rich>()
            ArtifactFilter.Reviews -> items.filterIsInstance<ArtifactEntry.Review>()
        }
    }

    HermesScaffold(
        title = "Artifacts",
        topLevel = true,
        leading = { TabHeaderIcon(Icons.Rounded.GridView) },
        actions = { ServerMenuButton(onNavigate) },
    ) { padding ->
        val pullState = rememberPullToRefreshState()
        PullToRefreshBox(
            isRefreshing = refreshing,
            onRefresh = {
                refreshing = true
                scope.launch { load(fresh = true) }
            },
            state = pullState,
            indicator = {
                PullToRefreshDefaults.LoadingIndicator(
                    state = pullState,
                    isRefreshing = refreshing,
                    modifier = Modifier.align(Alignment.TopCenter),
                )
            },
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 8.dp, bottom = 104.dp).belowHeader(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item(key = "filters") {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(ArtifactFilter.entries) { f ->
                            FilterChip(
                                selected = filter == f,
                                onClick = { filter = f },
                                label = { Text(f.label) },
                            )
                        }
                    }
                }

                when {
                    loading -> {
                        item(key = "loading") {
                            Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 48.dp), contentAlignment = Alignment.Center) {
                                LoadingIndicator()
                            }
                        }
                    }
                    error != null -> {
                        item(key = "error") {
                            MessageState(
                                icon = Icons.Rounded.GridView,
                                title = "Couldn't load artifacts",
                                body = error ?: "Check your server connection and pull to refresh.",
                                modifier = Modifier.padding(horizontal = 16.dp),
                            )
                        }
                    }
                    filtered.isEmpty() -> {
                        item(key = "empty") {
                            MessageState(
                                icon = Icons.Rounded.GridView,
                                title = if (filter == ArtifactFilter.All) "No artifacts yet" else "No ${filter.label.lowercase()}",
                                body = "OpenDesign prototypes, Atlas canvases, Rich UI cards, and Mock Review boards created in Hermes appear here.",
                                modifier = Modifier.padding(horizontal = 16.dp),
                            )
                        }
                    }
                    else -> {
                        items(filtered, key = { it.id }) { entry ->
                            ArtifactRowCard(
                                entry = entry,
                                busy = (entry is ArtifactEntry.Rich && loadingId == entry.id) ||
                                    (entry is ArtifactEntry.Design && loadingId == entry.id),
                                modifier = Modifier.padding(horizontal = 16.dp),
                                onClick = {
                                    when (entry) {
                                        is ArtifactEntry.Canvas -> selectedCanvas = entry.summary
                                        is ArtifactEntry.Review -> selectedReview = entry.review
                                        is ArtifactEntry.Rich -> {
                                            loadingId = entry.id
                                            scope.launch {
                                                val fetched = api.richCard(entry.summary.id)
                                                loadingId = null
                                                if (fetched is PluginFetch.Ok) {
                                                    selectedRichCard = fetched.value
                                                }
                                            }
                                        }
                                        is ArtifactEntry.Design -> {
                                            loadingId = entry.id
                                            scope.launch {
                                                val fetched = api.openDesignPreview(entry.project.id)
                                                loadingId = null
                                                if (fetched is PluginFetch.Ok) {
                                                    selectedDesign = entry.project to fetched.value
                                                }
                                            }
                                        }
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }
    }

    selectedDesign?.let { (project, html) ->
        val darkTheme = with(MaterialTheme.colorScheme.surface) { (0.2126f * red + 0.7152f * green + 0.0722f * blue) < 0.5f }
        com.ryderdavid.hermes.ui.surfaces.SurfaceWorkspaceDialog(
            title = project.title,
            onDismiss = { selectedDesign = null },
        ) {
            val page = remember { com.ryderdavid.hermes.ui.webhost.ArtifactWebView(context, inline = false) }
            androidx.compose.runtime.DisposableEffect(page) { onDispose { page.destroy() } }
            LaunchedEffect(html, darkTheme) { page.load(html, darkTheme = darkTheme) }
            com.ryderdavid.hermes.ui.webhost.HostedView(page.view, modifier = Modifier.fillMaxSize())
        }
    }

    selectedCanvas?.let { canvas ->
        ModalBottomSheet(onDismissRequest = { selectedCanvas = null }) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                Text(canvas.title, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(12.dp))
                AtlasInlineCard(
                    canvasId = canvas.id,
                    revision = canvas.revision,
                    raw = canvas.title,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    selectedRichCard?.let { card ->
        ModalBottomSheet(onDismissRequest = { selectedRichCard = null }) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                RichCardView(card = card, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    selectedReview?.let { review ->
        MockReviewDialog(
            api = api,
            review = review,
            onDismiss = { selectedReview = null },
        )
    }
}

@Composable
private fun ArtifactRowCard(
    entry: ArtifactEntry,
    busy: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val icon: ImageVector = when (entry) {
        is ArtifactEntry.Canvas -> Icons.Rounded.Dashboard
        is ArtifactEntry.Rich -> Icons.Rounded.AutoGraph
        is ArtifactEntry.Review -> Icons.Rounded.RateReview
        is ArtifactEntry.Design -> Icons.Rounded.Palette
    }
    val badgeBg = when (entry) {
        is ArtifactEntry.Canvas -> MaterialTheme.colorScheme.primaryContainer
        is ArtifactEntry.Rich -> MaterialTheme.colorScheme.secondaryContainer
        is ArtifactEntry.Review -> MaterialTheme.colorScheme.tertiaryContainer
        is ArtifactEntry.Design -> MaterialTheme.colorScheme.primaryContainer
    }
    val badgeFg = when (entry) {
        is ArtifactEntry.Canvas -> MaterialTheme.colorScheme.onPrimaryContainer
        is ArtifactEntry.Rich -> MaterialTheme.colorScheme.onSecondaryContainer
        is ArtifactEntry.Review -> MaterialTheme.colorScheme.onTertiaryContainer
        is ArtifactEntry.Design -> MaterialTheme.colorScheme.onPrimaryContainer
    }

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = badgeBg,
                contentColor = badgeFg,
                modifier = Modifier.size(40.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    if (busy) {
                        LoadingIndicator(Modifier.size(20.dp))
                    } else {
                        Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
                    }
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    entry.title,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    entry.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(6.dp))
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = badgeBg,
                    contentColor = badgeFg,
                ) {
                    Text(
                        entry.sourceLabel,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
            }
        }
    }
}
