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
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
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
import com.ryderdavid.hermes.ui.navigation.ArtifactsRoute
import com.ryderdavid.hermes.ui.navigation.ChatRoute
import com.ryderdavid.hermes.ui.navigation.ChatsRoute
import com.ryderdavid.hermes.ui.navigation.HomeRoute
import com.ryderdavid.hermes.ui.navigation.MoreRoute
import com.ryderdavid.hermes.ui.navigation.ProjectBoardRoute
import com.ryderdavid.hermes.ui.navigation.ProjectRoute
import com.ryderdavid.hermes.ui.navigation.ProjectsRoute
import com.ryderdavid.hermes.ui.navigation.TopLevel
import androidx.compose.foundation.layout.ime
import androidx.compose.ui.input.nestedscroll.nestedScroll
import kotlinx.coroutines.flow.StateFlow

/** Something the system asked the app to open: a shared text, a shortcut, a notification. */
sealed interface LaunchRequest {
    data class Share(val text: String) : LaunchRequest
    data object NewChat : LaunchRequest
    data class OpenChat(val chatKey: String?, val sessionId: String?) : LaunchRequest
}

internal data class Destination(val route: TopLevel, val label: String, val icon: ImageVector, val selectedIcon: ImageVector)

internal val destinations = listOf(
    Destination(HomeRoute, "Home", FluentIcons.HomeRegular, FluentIcons.HomeFilled),
    Destination(ChatsRoute, "Chats", FluentIcons.ChatRegular, FluentIcons.ChatFilled),
    Destination(ProjectsRoute, "Projects", FluentIcons.FolderRegular, FluentIcons.FolderFilled),
    Destination(ArtifactsRoute, "Artifacts", Icons.Outlined.GridView, Icons.Rounded.GridView),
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
    fabBesideBar = false,
    fabStackedAboveBar = hasAdjacentFab,
    fabSizeDp = 58,
    dockGapDp = 12,
)

/** Scroll-under bottom scrim matching ChatScreen's composer fade so cards pass under the bubble bar. */
data class BottomBubbleScrimSpec(
    val fadeHeightDp: Float,
    val alphaStops: List<Pair<Float, Float>>,
)

fun bottomBubbleScrimSpec(
    barAreaDp: Float,
    navInsetDp: Float,
    solidFloorDp: Float = navInsetDp,
): BottomBubbleScrimSpec {
    val hasAnchoredNav = solidFloorDp > navInsetDp
    val fadeHeight = if (hasAnchoredNav) {
        val composerPart = (barAreaDp - solidFloorDp).coerceAtLeast(0f)
        solidFloorDp + composerPart * 0.85f
    } else {
        barAreaDp * 0.6f + 16f
    }
    val solidTarget = if (hasAnchoredNav) solidFloorDp + 24f else navInsetDp
    val solidFrom = if (fadeHeight > 0f) (1f - solidTarget / fadeHeight).coerceIn(0.05f, 1f) else 1f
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

fun shouldShowShellComposer(top: NavKey?, currentTopLevel: TopLevel): Boolean = when (top) {
    is ChatRoute, is ProjectBoardRoute -> false
    is ProjectRoute -> true
    else -> currentTopLevel == ChatsRoute
}

fun shouldShowStackedFab(top: NavKey?, currentTopLevel: TopLevel): AdjacentFabKind = when (top) {
    is ProjectsRoute -> AdjacentFabKind.NewProject
    else -> if (top is TopLevel && currentTopLevel == ProjectsRoute) AdjacentFabKind.NewProject else AdjacentFabKind.None
}

fun shouldHideBottomNavForIme(top: NavKey?, imeVisible: Boolean): Boolean =
    imeVisible && (top is ChatRoute || top is ProjectRoute || top is HomeRoute || top is ChatsRoute)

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
    val needsYou by workspace.needsYou.collectAsStateWithLifecycle()
    val appSettings by com.ryderdavid.hermes.ui.util.LocalAppContainer.current.preferences.settings
        .collectAsStateWithLifecycle(initialValue = com.ryderdavid.hermes.data.prefs.Settings())
    val showNavLabels = appSettings.appearance.showNavLabels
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
            if (d.route == HomeRoute && needsYou.count > 0) Badge { Text(needsYou.count.toString()) }
        }) {
            AnimatedContent(d.route == current, label = "icon") { s -> Icon(if (s) d.selectedIcon else d.icon, null) }
        }
    }

    // Phones: the suite draws no bar; ours floats over the content's bottom edge on a soft
    // fade, so lists scroll underneath it and the system navigation buttons sit on the same
    // surface (no system scrim; see MainActivity). One tree for every case, so the nav
    // display keeps its state when the bar comes and goes.
    val density = LocalDensity.current
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    var navRowPx by remember { mutableIntStateOf(0) }
    var dockPx by remember { mutableIntStateOf(0) }
    var topLevelFab by remember { mutableStateOf<(@Composable () -> Unit)?>(null) }
    var newProjectAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    var quickComposerFolded by remember { mutableStateOf(true) }
    var quickDraft by remember { mutableStateOf(TextFieldValue()) }
    var quickAttachments by remember { mutableStateOf<List<Attachment>>(emptyList()) }
    var quickAttaching by remember { mutableStateOf(false) }
    var quickModel by remember { mutableStateOf<ModelOption?>(null) }
    var quickModels by remember { mutableStateOf(ModelsState()) }
    var showQuickModels by remember { mutableStateOf(false) }
    // The project page's box starts a new chat in that project: it offers the Autopilot pill when
    // the project has its own board (project-chat-autopilot, hermes-app-5nz).
    val quickProjectId = (top as? ProjectRoute)?.id
    val quickAutopilotTarget by androidx.compose.runtime.produceState<com.ryderdavid.hermes.ui.chat.AutopilotTarget?>(null, quickProjectId) {
        value = null
        value = quickProjectId?.let { com.ryderdavid.hermes.ui.chat.autopilotTargetFor(workspace, it) }
    }
    var quickAutopilot by remember(quickProjectId) { mutableStateOf(false) }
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
    val hideNavForIme = shouldHideBottomNavForIme(top, imeVisible)
    val showShellComposer = isBar && shouldShowShellComposer(top, current)
    val stackedFab = if (isBar) shouldShowStackedFab(top, current) else AdjacentFabKind.None
    val showNavRow = isBar && !hideNavForIme
    val showBottomDock = showNavRow || showShellComposer || stackedFab != AdjacentFabKind.None
    val bottomInset = when {
        top is ChatRoute && showNavRow -> with(density) { navRowPx.toDp() }
        showBottomDock && top !is ChatRoute -> with(density) { dockPx.toDp() }
        showNav && !isBar -> navInset
        else -> 0.dp
    }
    val foldShellComposerOnScroll = remember(focusManager) {
        object : androidx.compose.ui.input.nestedscroll.NestedScrollConnection {
            override fun onPreScroll(
                available: androidx.compose.ui.geometry.Offset,
                source: androidx.compose.ui.input.nestedscroll.NestedScrollSource,
            ): androidx.compose.ui.geometry.Offset {
                if (source == androidx.compose.ui.input.nestedscroll.NestedScrollSource.UserInput &&
                    kotlin.math.abs(available.y) > 4f &&
                    !quickComposerFolded
                ) {
                    quickComposerFolded = true
                    focusManager.clearFocus()
                }
                return androidx.compose.ui.geometry.Offset.Zero
            }
        }
    }
    NavigationSuiteScaffold(
        navigationSuiteType = if (isBar) NavigationSuiteType.None else type,
        navigationItems = {
            destinations.forEach { d ->
                NavigationSuiteItem(
                    selected = d.route == current,
                    onClick = { onSelect(d) },
                    icon = { icon(d) },
                    label = if (showNavLabels) ({ Text(d.label) }) else null,
                    navigationSuiteType = type,
                )
            }
        },
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .let { m ->
                    if (showShellComposer) {
                        m.nestedScroll(foldShellComposerOnScroll)
                    } else {
                        m
                    }
                },
        ) {
            CompositionLocalProvider(
                LocalBottomBarInset provides bottomInset,
                com.ryderdavid.hermes.ui.components.LocalHasFloatingBottomBar provides showBottomDock,
                com.ryderdavid.hermes.ui.components.LocalTopLevelFabHost provides { topLevelFab = it },
                com.ryderdavid.hermes.ui.components.LocalNewProjectAction provides { newProjectAction = it },
            ) { HermesNavDisplay(backStack) }
            if (showBottomDock) {
                val spec = bubbleBarLayoutSpec(hasAdjacentFab = stackedFab != AdjacentFabKind.None)
                val barAreaDp = with(density) { (if (top is ChatRoute) navRowPx else dockPx).toDp() }
                val solidFloorDp = if (showNavRow) with(density) { navRowPx.toDp().value } else navInset.value
                val scrimSpec = bottomBubbleScrimSpec(barAreaDp.value, navInset.value, solidFloorDp)
                val surface = MaterialTheme.colorScheme.surface
                val screenOwnsComposer = top is HomeRoute || top is ChatRoute
                val effectiveFadeHeight = if (screenOwnsComposer) {
                    solidFloorDp
                } else {
                    maxOf(scrimSpec.fadeHeightDp, solidFloorDp + 28f)
                }
                val scrimStops = if (!screenOwnsComposer && effectiveFadeHeight > scrimSpec.fadeHeightDp + 0.5f) {
                    val solidStart = ((effectiveFadeHeight - solidFloorDp) / effectiveFadeHeight).coerceIn(0.15f, 0.92f)
                    arrayOf(
                        0f to surface.copy(alpha = 0f),
                        (solidStart * 0.55f) to surface.copy(alpha = 0.45f),
                        solidStart to surface.copy(alpha = 1f),
                        1f to surface.copy(alpha = 1f),
                    )
                } else {
                    scrimSpec.alphaStops
                        .map { (pos, alpha) -> pos to surface.copy(alpha = alpha) }
                        .toTypedArray()
                }
                // Measure only the dock column (with its margins), never this outer Box:
                // the Box also holds the scrim, whose height is derived from dockPx.
                Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().imePadding()) {
                    if (!screenOwnsComposer) {
                        Box(
                            Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .height(effectiveFadeHeight.dp)
                                .background(Brush.verticalGradient(*scrimStops)),
                        )
                    }
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .padding(bottom = if (imeVisible || showNavRow) 0.dp else navInset)
                            .onSizeChanged { dockPx = it.height },
                    ) {
                        if (showShellComposer) {
                            Box(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = if (showNavRow) 8.dp else 10.dp)) {
                                Composer(
                                    text = quickDraft,
                                    onTextChange = {
                                        quickDraft = it
                                        if (it.text.isNotEmpty()) quickComposerFolded = false
                                    },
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
                                            val autopilotToUse = quickAutopilot && quickAutopilotTarget != null
                                            quickDraft = TextFieldValue()
                                            quickAttachments = emptyList()
                                            quickAutopilot = false
                                            quickComposerFolded = true
                                            focusManager.clearFocus()
                                            backStack.add(
                                                ChatRoute(
                                                    projectId = quickProjectId,
                                                    kickoff = Kickoffs.put(
                                                        prompt = prompt,
                                                        model = modelToUse,
                                                        attachments = attachmentsToSend,
                                                        autopilot = autopilotToUse,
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
                                    folded = quickComposerFolded && quickDraft.text.isEmpty() && quickAttachments.isEmpty(),
                                    onUnfold = { quickComposerFolded = false },
                                    autopilot = if (quickAutopilotTarget != null) quickAutopilot else null,
                                    onToggleAutopilot = { quickAutopilot = !quickAutopilot },
                                    autopilotBoard = quickAutopilotTarget?.name,
                                )
                            }
                        } else if (stackedFab == AdjacentFabKind.NewProject) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(end = 16.dp, bottom = 16.dp),
                                contentAlignment = Alignment.CenterEnd,
                            ) {
                                FloatingActionButton(
                                    onClick = { newProjectAction?.invoke() },
                                    shape = CircleShape,
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(spec.fabSizeDp.dp),
                                ) {
                                    Icon(FluentIcons.FolderAddFilled, contentDescription = "New project")
                                }
                            }
                        }
                        if (showNavRow) {
                            HermesNavBar(
                                current = current,
                                showLabels = showNavLabels,
                                icon = icon,
                                onSelect = onSelect,
                                modifier = Modifier.fillMaxWidth().onSizeChanged { navRowPx = it.height },
                            )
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

/** Bar height with no labels (Appearance > Show tab labels off); M3's default is 80dp. */
internal val IconOnlyNavBarHeight = 64.dp

/**
 * The phone's bottom bar (hermes-app-1vt). With [showLabels] off every tab, the selected one too,
 * is icon only and the bar is [IconOnlyNavBarHeight] tall instead of 80dp; each tab keeps its
 * name as its content description for TalkBack. The system navigation inset is padded outside
 * the fixed height, so the size reported through [modifier] includes it and the shell's content
 * padding and scrim follow the shorter bar.
 */
@Composable
internal fun HermesNavBar(
    current: TopLevel,
    showLabels: Boolean,
    icon: @Composable (Destination) -> Unit,
    onSelect: (Destination) -> Unit,
    modifier: Modifier = Modifier,
) {
    val container = MaterialTheme.colorScheme.surface
    NavigationBar(
        modifier = modifier
            .background(container)
            .windowInsetsPadding(androidx.compose.material3.NavigationBarDefaults.windowInsets)
            .then(if (showLabels) Modifier else Modifier.height(IconOnlyNavBarHeight)),
        containerColor = container,
        tonalElevation = 0.dp,
        windowInsets = WindowInsets(0, 0, 0, 0),
    ) {
        val navItemColors = androidx.compose.material3.NavigationBarItemDefaults.colors(
            selectedIconColor = MaterialTheme.colorScheme.onSecondaryContainer,
            selectedTextColor = MaterialTheme.colorScheme.onSurface,
            indicatorColor = MaterialTheme.colorScheme.secondaryContainer,
            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        destinations.forEach { d ->
            NavigationBarItem(
                selected = d.route == current,
                onClick = { onSelect(d) },
                icon = { icon(d) },
                label = if (showLabels) ({ Text(d.label, maxLines = 1) }) else null,
                alwaysShowLabel = showLabels,
                colors = navItemColors,
                modifier = Modifier.semantics { contentDescription = d.label },
            )
        }
    }
}
