package com.ryderdavid.hermes.ui.shell

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.rounded.GridView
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.Brush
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

/** Test tag of the Home tab's Needs you badge. */
internal const val HOME_BADGE_TAG = "home-needs-you-badge"

/**
 * One tab's icon, on the bottom bar and the rail alike. Home carries the Needs you count
 * ([homeBadge], the same number as Home's Needs you header; spec chat-needs-you) from any tab.
 */
@Composable
internal fun TabIcon(d: Destination, selected: Boolean, homeBadge: Int) {
    BadgedBox(badge = {
        if (d.route == HomeRoute && homeBadge > 0) {
            Badge { Text(homeBadge.toString(), Modifier.testTag(HOME_BADGE_TAG)) }
        }
    }) {
        AnimatedContent(selected, label = "icon") { s -> Icon(if (s) d.selectedIcon else d.icon, null) }
    }
}

internal val destinations = listOf(
    Destination(HomeRoute, "Home", FluentIcons.HomeRegular, FluentIcons.HomeFilled),
    Destination(ChatsRoute, "Chats", FluentIcons.ChatRegular, FluentIcons.ChatFilled),
    Destination(ProjectsRoute, "Projects", FluentIcons.FolderRegular, FluentIcons.FolderFilled),
    Destination(ArtifactsRoute, "Artifacts", Icons.Outlined.GridView, Icons.Rounded.GridView),
    Destination(MoreRoute, "More", FluentIcons.MoreRegular, FluentIcons.MoreFilled),
)

/** Size of the shell's round action button above the tab bar (New project on Projects). */
internal val ShellFabSize = 58.dp

/** What the shell stacks above the tab bar besides a chat box. */
enum class AdjacentFabKind { None, NewProject }

fun shouldShowBottomNav(top: NavKey?, compact: Boolean): Boolean =
    !compact || top is TopLevel || top is ProjectRoute || top is ProjectBoardRoute || top is ChatRoute

fun shouldShowShellComposer(top: NavKey?, currentTopLevel: TopLevel): Boolean = when (top) {
    is ChatRoute, is ProjectBoardRoute -> false
    is ProjectRoute -> true
    is TopLevel -> top == HomeRoute || top == ChatsRoute
    else -> false
}

fun shouldShowStackedFab(top: NavKey?): AdjacentFabKind =
    if (top is ProjectsRoute) AdjacentFabKind.NewProject else AdjacentFabKind.None

fun shouldHideBottomNavForIme(top: NavKey?, imeVisible: Boolean): Boolean =
    imeVisible && (top is ChatRoute || top is ProjectRoute || top is HomeRoute || top is ChatsRoute)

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
    val needsYou by workspace.needsYouSummary.collectAsStateWithLifecycle()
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
        TabIcon(d, selected = d.route == current, homeBadge = needsYou.count)
    }

    // Phones: the suite draws no bar; ours (HermesNavBar, solid) is drawn over the content's
    // bottom edge with a fade above it, so lists scroll underneath it and the system navigation
    // buttons sit on the same surface (no system scrim; see MainActivity). One tree for every
    // case, so the nav display keeps its state when the bar comes and goes.
    val density = LocalDensity.current
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    var newProjectAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    var quickModels by remember { mutableStateOf(ModelsState()) }
    var showQuickModels by remember { mutableStateOf(false) }
    // One chat box state per route key (home, chats, project:<id>), so a draft typed on one
    // route never shows on another. Home's draft is persisted under the key it always had.
    val homeDraft = com.ryderdavid.hermes.ui.components.rememberPersistedDraft(
        com.ryderdavid.hermes.data.chat.Drafts.key(workspace.connection.id, "home"),
    )
    val composerStates = remember(workspace.connection.id) {
        ShellComposerStates { key -> if (key == "home") homeDraft else null }
    }
    val composerConfig = shellComposerConfig(top, current)
    val quick = composerConfig?.let { composerStates.forKey(it.key) }
    // The project page's box starts a new chat in that project: it offers the Autopilot pill when
    // the project has its own board (project-chat-autopilot, hermes-app-5nz).
    val quickProjectId = composerConfig?.projectId
    val quickAutopilotTarget by androidx.compose.runtime.produceState<com.ryderdavid.hermes.ui.chat.AutopilotTarget?>(null, quickProjectId) {
        value = null
        value = quickProjectId?.let { com.ryderdavid.hermes.ui.chat.autopilotTargetFor(workspace, it) }
    }
    val defaultModel by workspace.defaultModel.collectAsStateWithLifecycle()
    val subscriptionUsage by workspace.subscriptionUsage.collectAsStateWithLifecycle()
    val extensions = com.ryderdavid.hermes.ui.extensions.LocalExtensions.current
    val hasStarters = remember(extensions) { extensions.starters.any { !it.starter.ongoing } }
    val haptics = com.ryderdavid.hermes.ui.util.LocalHaptics.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pickQuickImages = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(8)) { uris ->
        val target = quick
        if (uris.isNotEmpty() && target != null) {
            target.attaching = true
            scope.launch {
                val (added, _) = loadAttachmentsFromUris(context, uris)
                target.attachments = target.attachments + added
                target.attaching = false
            }
        }
    }
    val pickQuickFiles = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        val target = quick
        if (uris.isNotEmpty() && target != null) {
            target.attaching = true
            scope.launch {
                val (added, _) = loadAttachmentsFromUris(context, uris)
                target.attachments = target.attachments + added
                target.attaching = false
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
        ShellFrame(
            top = top,
            current = current,
            isBar = isBar,
            showNav = showNav,
            navBar = { m -> HermesNavBar(current = current, showLabels = showNavLabels, icon = icon, onSelect = onSelect, modifier = m) },
            composer = {
                if (composerConfig != null && quick != null) {
                    ShellComposerBox(
                        config = composerConfig,
                        state = quick,
                        onStartChat = { route -> backStack.add(route) },
                        onPickImages = {
                            pickQuickImages.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                        onPickFiles = { pickQuickFiles.launch(arrayOf("*/*")) },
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
                        modelLabel = ModelPicker.pillLabel(quick.model, ModelPicker.defaultName(defaultModel, quickModels.providers)),
                        modelProvider = ModelPicker.pillProvider(quick.model, defaultModel),
                        subscriptionUsage = subscriptionUsage?.forProvider(ModelPicker.pillProvider(quick.model, defaultModel)),
                        autopilotBoard = quickAutopilotTarget?.name,
                        hasStarters = hasStarters,
                        onSent = {
                            haptics.confirm()
                            focusManager.clearFocus()
                        },
                        modifier = Modifier.widthIn(max = com.ryderdavid.hermes.ui.components.ReadableWidth.dp),
                    )
                }
            },
            onNewProject = { newProjectAction?.invoke() },
            onContentScroll = {
                if (quick != null && !quick.folded) {
                    quick.folded = true
                    focusManager.clearFocus()
                }
            },
        ) {
            CompositionLocalProvider(
                com.ryderdavid.hermes.ui.components.LocalNewProjectAction provides { newProjectAction = it },
                LocalShellComposer provides if (isBar) quick else null,
            ) { HermesNavDisplay(backStack) }
        }
    }
    if (showQuickModels && quick != null) {
        ModelSheet(
            state = quickModels,
            selected = quick.model,
            onSelect = { quick.model = it; showQuickModels = false },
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
