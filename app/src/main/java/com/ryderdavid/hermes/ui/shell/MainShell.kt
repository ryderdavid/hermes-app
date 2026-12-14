package com.ryderdavid.hermes.ui.shell

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import com.ryderdavid.hermes.data.chat.Attachment
import com.ryderdavid.hermes.core.model.ModelOption
import com.ryderdavid.hermes.core.network.friendlyMessage
import com.ryderdavid.hermes.data.extensions.Kickoffs
import com.ryderdavid.hermes.data.models.ModelPicker
import com.ryderdavid.hermes.ui.chat.Composer
import com.ryderdavid.hermes.ui.chat.ModelSheet
import com.ryderdavid.hermes.ui.chat.ModelsState
import com.ryderdavid.hermes.ui.chat.loadAttachmentsFromUris
import kotlinx.coroutines.launch
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.ryderdavid.hermes.ui.components.LocalBottomBarInset
import com.ryderdavid.hermes.ui.components.SoftEdge
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteItem
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffoldDefaults
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.window.core.layout.WindowSizeClass
import com.ryderdavid.hermes.data.workspace.Workspace
import com.ryderdavid.hermes.ui.components.FluentIcons
import com.ryderdavid.hermes.ui.navigation.ChatRoute
import com.ryderdavid.hermes.ui.navigation.ChatsRoute
import com.ryderdavid.hermes.ui.navigation.HomeRoute
import com.ryderdavid.hermes.ui.navigation.MoreRoute
import com.ryderdavid.hermes.ui.navigation.ProjectBoardRoute
import com.ryderdavid.hermes.ui.navigation.ProjectRoute
import com.ryderdavid.hermes.ui.navigation.ProjectsRoute
import com.ryderdavid.hermes.ui.navigation.TopLevel
import androidx.compose.foundation.layout.ime
import kotlinx.coroutines.flow.StateFlow

/** Something the system asked the app to open: a shared text, a shortcut, a notification. */
sealed interface LaunchRequest {
    data class Share(val text: String) : LaunchRequest
    data object NewChat : LaunchRequest
    data class OpenChat(val chatKey: String?, val sessionId: String?) : LaunchRequest
}

private data class Destination(val route: TopLevel, val label: String, val icon: ImageVector, val selectedIcon: ImageVector)

private val destinations = listOf(
    Destination(HomeRoute, "Home", FluentIcons.HomeRegular, FluentIcons.HomeFilled),
    Destination(ChatsRoute, "Chats", FluentIcons.ChatRegular, FluentIcons.ChatFilled),
    Destination(ProjectsRoute, "Projects", FluentIcons.FolderRegular, FluentIcons.FolderFilled),
    Destination(MoreRoute, "More", FluentIcons.MoreRegular, FluentIcons.MoreFilled),
)

/** Layout contract for the floating bottom bubble bar and optional adjacent FAB. */
data class BubbleBarLayoutSpec(
    val showLabels: Boolean,
    val collapsesOnScroll: Boolean,
    val barHeightDp: Int,
    val fabBesideBar: Boolean,
    val fabStackedAboveBar: Boolean,
    val fabSizeDp: Int,
    val dockGapDp: Int,
)

fun bubbleBarLayoutSpec(hasAdjacentFab: Boolean): BubbleBarLayoutSpec = BubbleBarLayoutSpec(
    showLabels = false,
    collapsesOnScroll = false,
    barHeightDp = 58,
    fabBesideBar = hasAdjacentFab,
    fabStackedAboveBar = false,
    fabSizeDp = 58,
    dockGapDp = 12,
)

/** Scroll-under bottom scrim matching ChatScreen's composer fade so cards pass under the bubble bar. */
data class BottomBubbleScrimSpec(
    val fadeHeightDp: Float,
    val alphaStops: List<Pair<Float, Float>>,
)

fun bottomBubbleScrimSpec(barAreaDp: Float, navInsetDp: Float): BottomBubbleScrimSpec {
    val fadeHeight = barAreaDp * 0.6f + 16f
    val solidFrom = if (fadeHeight > 0f) (1f - navInsetDp / fadeHeight).coerceIn(0.4f, 1f) else 1f
    return BottomBubbleScrimSpec(
        fadeHeightDp = fadeHeight,
        alphaStops = listOf(
            0f to 0f,
            0.55f * solidFrom to 0.85f,
            solidFrom to 1f,
            1f to 1f,
        ),
    )
}

enum class AdjacentFabKind { None, NewChat, NewProject }

/** 4-state morphing FAB for the slide-up compose bubble on Home & Chats. */
enum class ComposeFabState { ClosedEmpty, OpenEmpty, OpenWithDraft, ClosedWithDraft }

fun composeFabState(open: Boolean, draft: String, hasAttachments: Boolean = false): ComposeFabState {
    val hasDraft = draft.isNotBlank() || hasAttachments
    return when {
        !open && !hasDraft -> ComposeFabState.ClosedEmpty
        open && !hasDraft -> ComposeFabState.OpenEmpty
        open && hasDraft -> ComposeFabState.OpenWithDraft
        else -> ComposeFabState.ClosedWithDraft
    }
}

fun adjacentFabKind(route: TopLevel): AdjacentFabKind = when (route) {
    HomeRoute, ChatsRoute -> AdjacentFabKind.NewChat
    ProjectsRoute -> AdjacentFabKind.NewProject
    else -> AdjacentFabKind.None
}

fun shouldShowBottomNav(top: NavKey?, compact: Boolean): Boolean =
    !compact || top is TopLevel || top is ProjectRoute || top is ProjectBoardRoute || top is ChatRoute

fun shouldHideBottomNavForIme(top: NavKey?, imeVisible: Boolean): Boolean =
    top is ChatRoute && imeVisible

fun adjacentFabKindForRoute(top: NavKey?, currentTopLevel: TopLevel): AdjacentFabKind = when (top) {
    is ChatRoute, is ProjectBoardRoute -> AdjacentFabKind.None
    is ProjectRoute -> AdjacentFabKind.NewChat
    else -> adjacentFabKind(currentTopLevel)
}

fun shouldShowAdjacentNewChatFab(route: TopLevel): Boolean =
    adjacentFabKind(route) == AdjacentFabKind.NewChat

/** The back stack always starts at Home; another tab sits on top of it, so Back returns Home. */
fun NavBackStack<NavKey>.selectTopLevel(route: TopLevel) {
    clear()
    add(HomeRoute)
    if (route != HomeRoute) add(route)
}

val NavBackStack<NavKey>.currentTopLevel: TopLevel
    get() = lastOrNull { it is TopLevel } as? TopLevel ?: HomeRoute

@Composable
fun MainShell(workspace: Workspace, launchRequests: StateFlow<LaunchRequest?>, onLaunchHandled: () -> Unit) {
    val backStack = rememberNavBackStack(HomeRoute)
    val adaptiveInfo = currentWindowAdaptiveInfo()
    val compact = !adaptiveInfo.windowSizeClass.isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_MEDIUM_LOWER_BOUND)
    val attention by workspace.attention.collectAsStateWithLifecycle()
    val launch by launchRequests.collectAsStateWithLifecycle()

    LaunchedEffect(launch) {
        when (val request = launch) {
            null -> return@LaunchedEffect
            is LaunchRequest.Share -> backStack.add(ChatRoute(prefill = request.text))
            LaunchRequest.NewChat -> backStack.add(ChatRoute())
            is LaunchRequest.OpenChat -> backStack.add(ChatRoute(sessionId = request.sessionId, chatKey = request.chatKey))
        }
        onLaunchHandled()
    }

    val top = backStack.lastOrNull()
    val showNav = shouldShowBottomNav(top, compact)
    val type = if (showNav) NavigationSuiteScaffoldDefaults.navigationSuiteType(adaptiveInfo) else NavigationSuiteType.None
    val current = backStack.currentTopLevel

    val isBar = type == NavigationSuiteType.NavigationBar ||
        type == NavigationSuiteType.ShortNavigationBarCompact ||
        type == NavigationSuiteType.ShortNavigationBarMedium
    val onSelect: (Destination) -> Unit = { d ->
        if (d.route == current && backStack.last() != d.route) {
            while (backStack.last() != d.route) backStack.removeAt(backStack.lastIndex)
        } else {
            backStack.selectTopLevel(d.route)
        }
    }
    val icon: @Composable (Destination) -> Unit = { d ->
        BadgedBox(badge = {
            if (d.route == HomeRoute && attention.isNotEmpty()) Badge { Text(attention.size.toString()) }
        }) {
            AnimatedContent(d.route == current, label = "icon") { s -> Icon(if (s) d.selectedIcon else d.icon, null) }
        }
    }

    // Phones: the suite draws no bar; ours floats over the content's bottom edge on a soft
    // fade, so lists scroll underneath it and the system navigation buttons sit on the same
    // surface (no system scrim; see MainActivity). One tree for every case, so the nav
    // display keeps its state when the bar comes and goes.
    val density = LocalDensity.current
    var barPx by remember { mutableIntStateOf(0) }
    var topLevelFab by remember { mutableStateOf<(@Composable () -> Unit)?>(null) }
    var newProjectAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    var quickComposeOpen by remember { mutableStateOf(false) }
    var quickDraft by remember { mutableStateOf(TextFieldValue()) }
    var quickAttachments by remember { mutableStateOf<List<Attachment>>(emptyList()) }
    var quickAttaching by remember { mutableStateOf(false) }
    var quickModel by remember { mutableStateOf<ModelOption?>(null) }
    var quickModels by remember { mutableStateOf(ModelsState()) }
    var showQuickModels by remember { mutableStateOf(false) }
    val defaultModel by workspace.defaultModel.collectAsStateWithLifecycle()
    val subscriptionUsage by workspace.subscriptionUsage.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pickQuickImages = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(8)) { uris ->
        if (uris.isNotEmpty()) {
            quickAttaching = true
            scope.launch {
                val (added, _) = loadAttachmentsFromUris(context, uris)
                quickAttachments = quickAttachments + added
                quickAttaching = false
            }
        }
    }
    val pickQuickFiles = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) {
            quickAttaching = true
            scope.launch {
                val (added, _) = loadAttachmentsFromUris(context, uris)
                quickAttachments = quickAttachments + added
                quickAttaching = false
            }
        }
    }
    val navInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val imeVisible = WindowInsets.ime.getBottom(density) > 0
    val effectiveBar = isBar && !shouldHideBottomNavForIme(top, imeVisible)
    val bottomInset = when {
        effectiveBar -> with(density) { barPx.toDp() }
        showNav && !isBar -> navInset
        else -> 0.dp
    }
    NavigationSuiteScaffold(
        navigationSuiteType = if (isBar) NavigationSuiteType.None else type,
        navigationItems = {
            destinations.forEach { d ->
                NavigationSuiteItem(
                    selected = d.route == current,
                    onClick = { onSelect(d) },
                    icon = { icon(d) },
                    label = { Text(d.label) },
                    navigationSuiteType = type,
                )
            }
        },
    ) {
        Box(Modifier.fillMaxSize()) {
            CompositionLocalProvider(
                LocalBottomBarInset provides bottomInset,
                com.ryderdavid.hermes.ui.components.LocalHasFloatingBottomBar provides effectiveBar,
                com.ryderdavid.hermes.ui.components.LocalTopLevelFabHost provides { topLevelFab = it },
                com.ryderdavid.hermes.ui.components.LocalNewProjectAction provides { newProjectAction = it },
            ) { HermesNavDisplay(backStack) }
            if (effectiveBar) {
                val fabKind = adjacentFabKindForRoute(top, current)
                val spec = bubbleBarLayoutSpec(hasAdjacentFab = fabKind != AdjacentFabKind.None)
                val barAreaDp = with(density) { barPx.toDp() }
                val scrimSpec = bottomBubbleScrimSpec(barAreaDp.value, navInset.value)
                val surface = MaterialTheme.colorScheme.surface
                val scrimStops = scrimSpec.alphaStops
                    .map { (pos, alpha) -> pos to surface.copy(alpha = alpha) }
                    .toTypedArray()
                // Measure only the dock row (with its margins and the navigation inset), never this
                // Box: the Box also holds the scrim, whose height is derived from barPx.
                Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().imePadding()) {
                    Box(
                        Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .height(scrimSpec.fadeHeightDp.dp)
                            .background(Brush.verticalGradient(*scrimStops)),
                    )
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .padding(bottom = navInset),
                    ) {
                        AnimatedVisibility(
                            visible = quickComposeOpen && fabKind == AdjacentFabKind.NewChat,
                            enter = slideInVertically(spring(dampingRatio = 0.72f, stiffness = 380f)) { it / 2 } +
                                fadeIn() +
                                scaleIn(spring(dampingRatio = 0.72f, stiffness = 380f), initialScale = 0.92f),
                            exit = slideOutVertically(spring(dampingRatio = 1f, stiffness = 500f)) { it / 2 } +
                                fadeOut() +
                                scaleOut(targetScale = 0.94f),
                        ) {
                            Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
                                Composer(
                                    text = quickDraft,
                                    onTextChange = { quickDraft = it },
                                    attachments = quickAttachments,
                                    attaching = quickAttaching,
                                    running = false,
                                    canSend = quickDraft.text.isNotBlank() || quickAttachments.isNotEmpty(),
                                    sendOnEnter = false,
                                    modelLabel = ModelPicker.pillLabel(
                                        quickModel,
                                        ModelPicker.defaultName(defaultModel, quickModels.providers),
                                    ),
                                    modelProvider = ModelPicker.pillProvider(quickModel, defaultModel),
                                    subscriptionUsage = subscriptionUsage?.forProvider(
                                        ModelPicker.pillProvider(quickModel, defaultModel),
                                    ),
                                    onSend = {
                                        val prompt = quickDraft.text.trim()
                                        if (prompt.isNotEmpty() || quickAttachments.isNotEmpty()) {
                                            val attachmentsToSend = quickAttachments
                                            val modelToUse = quickModel
                                            quickDraft = TextFieldValue()
                                            quickAttachments = emptyList()
                                            quickComposeOpen = false
                                            backStack.add(
                                                ChatRoute(
                                                    projectId = (top as? ProjectRoute)?.id,
                                                    kickoff = Kickoffs.put(
                                                        prompt = prompt,
                                                        model = modelToUse,
                                                        attachments = attachmentsToSend,
                                                    ),
                                                ),
                                            )
                                        }
                                    },
                                    onStop = {},
                                    onPickImages = {
                                        pickQuickImages.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                        )
                                    },
                                    onPickFiles = { pickQuickFiles.launch(arrayOf("*/*")) },
                                    onRemoveAttachment = { a -> quickAttachments = quickAttachments - a },
                                    onOpenModels = {
                                        showQuickModels = true
                                        if (quickModels.providers.isEmpty() && !quickModels.loading) {
                                            quickModels = ModelsState(loading = true)
                                            scope.launch {
                                                quickModels = try {
                                                    ModelsState(providers = workspace.modelProviders())
                                                } catch (e: Throwable) {
                                                    if (e is kotlinx.coroutines.CancellationException) throw e
                                                    ModelsState(error = e.friendlyMessage())
                                                }
                                            }
                                        }
                                    },
                                    listening = false,
                                    folded = false,
                                    onUnfold = {},
                                )
                            }
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(spec.dockGapDp.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .onSizeChanged { barPx = it.height }
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                        ) {
                            androidx.compose.material3.Surface(
                                shape = CircleShape,
                                color = com.ryderdavid.hermes.ui.components.floatingChromeColor(),
                                shadowElevation = com.ryderdavid.hermes.ui.components.floatingChromeShadow(),
                                border = com.ryderdavid.hermes.ui.components.floatingChromeBorder(),
                                modifier = Modifier
                                    .weight(1f, fill = true)
                                    .height(spec.barHeightDp.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceEvenly,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(horizontal = 6.dp),
                                ) {
                                    destinations.forEach { d ->
                                        val selected = d.route == current
                                        androidx.compose.material3.Surface(
                                            onClick = { onSelect(d) },
                                            shape = CircleShape,
                                            color = if (selected) {
                                                MaterialTheme.colorScheme.secondaryContainer
                                            } else {
                                                Color.Transparent
                                            },
                                            contentColor = if (selected) {
                                                MaterialTheme.colorScheme.onSecondaryContainer
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(46.dp)
                                                .semantics { contentDescription = d.label },
                                        ) {
                                            Box(contentAlignment = Alignment.Center) { icon(d) }
                                        }
                                    }
                                }
                            }
                            when (fabKind) {
                                AdjacentFabKind.NewChat -> {
                                    val fabState = composeFabState(quickComposeOpen, quickDraft.text, quickAttachments.isNotEmpty())
                                    val isOpenState = fabState == ComposeFabState.OpenEmpty || fabState == ComposeFabState.OpenWithDraft
                                    val corner by animateDpAsState(
                                        targetValue = if (isOpenState) 20.dp else 29.dp,
                                        animationSpec = spring(dampingRatio = 0.72f, stiffness = 380f),
                                        label = "fab-corner",
                                    )
                                    val containerColor by animateColorAsState(
                                        targetValue = if (isOpenState) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.primary,
                                        label = "fab-bg",
                                    )
                                    val contentColor by animateColorAsState(
                                        targetValue = if (isOpenState) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onPrimary,
                                        label = "fab-fg",
                                    )
                                    FloatingActionButton(
                                        onClick = { quickComposeOpen = !quickComposeOpen },
                                        shape = RoundedCornerShape(corner),
                                        containerColor = containerColor,
                                        contentColor = contentColor,
                                        modifier = Modifier.size(spec.fabSizeDp.dp),
                                    ) {
                                        AnimatedContent(fabState, label = "fab-icon") { st ->
                                            when (st) {
                                                ComposeFabState.ClosedEmpty -> Icon(FluentIcons.ChatAddFilled, contentDescription = "New chat")
                                                ComposeFabState.OpenEmpty -> Icon(Icons.Rounded.Close, contentDescription = "Close composer")
                                                ComposeFabState.OpenWithDraft -> Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Hide draft")
                                                ComposeFabState.ClosedWithDraft -> BadgedBox(badge = { Badge() }) {
                                                    Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = "Resume draft")
                                                }
                                            }
                                        }
                                    }
                                }
                                AdjacentFabKind.NewProject -> FloatingActionButton(
                                    onClick = { newProjectAction?.invoke() },
                                    shape = CircleShape,
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(spec.fabSizeDp.dp),
                                ) {
                                    Icon(FluentIcons.FolderAddFilled, contentDescription = "New project")
                                }
                                AdjacentFabKind.None -> Unit
                            }
                        }
                    }
                }
            }
        }
    }
    if (showQuickModels) {
        ModelSheet(
            state = quickModels,
            selected = quickModel,
            onSelect = { quickModel = it; showQuickModels = false },
            onDismiss = { showQuickModels = false },
            title = "Model for the new chat",
        )
    }
}
