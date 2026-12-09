package com.ryderdavid.hermes.ui.shell

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteItem
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffoldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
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
import com.ryderdavid.hermes.ui.navigation.ProjectsRoute
import com.ryderdavid.hermes.ui.navigation.SearchRoute
import com.ryderdavid.hermes.ui.navigation.TopLevel
import kotlinx.coroutines.flow.StateFlow

/** True when [MainShell] provides the compact floating bottom pill + contextual Search/Create FAB. */
val LocalCompactFloatingNav = staticCompositionLocalOf { false }

/** Incremented when the user taps the shell's contextual "New project" FAB on [ProjectsRoute]. */
val LocalNewProjectTrigger = staticCompositionLocalOf { 0 }

/** Something the system asked the app to open: a shared text, a shortcut, a notification. */
sealed interface LaunchRequest {
    data class Share(val text: String) : LaunchRequest
    data object NewChat : LaunchRequest
    data class OpenChat(val chatKey: String?, val sessionId: String?) : LaunchRequest
}

internal enum class TopLevelCreateAction(val label: String) {
    NewChat("New chat"),
    NewProject("New project"),
}

internal data class TopLevelChrome(
    val showSearch: Boolean,
    val createAction: TopLevelCreateAction?,
) {
    companion object {
        fun forRoute(route: TopLevel): TopLevelChrome = when (route) {
            HomeRoute -> TopLevelChrome(showSearch = true, createAction = TopLevelCreateAction.NewChat)
            ChatsRoute -> TopLevelChrome(showSearch = true, createAction = TopLevelCreateAction.NewChat)
            ProjectsRoute -> TopLevelChrome(showSearch = true, createAction = TopLevelCreateAction.NewProject)
            MoreRoute -> TopLevelChrome(showSearch = false, createAction = null)
        }
    }
}

private data class Destination(val route: TopLevel, val label: String, val icon: ImageVector, val selectedIcon: ImageVector)

private val destinations = listOf(
    Destination(HomeRoute, "Home", FluentIcons.HomeRegular, FluentIcons.HomeFilled),
    Destination(ChatsRoute, "Chats", FluentIcons.ChatRegular, FluentIcons.ChatFilled),
    Destination(ProjectsRoute, "Projects", FluentIcons.FolderRegular, FluentIcons.FolderFilled),
    Destination(MoreRoute, "More", FluentIcons.MoreRegular, FluentIcons.MoreFilled),
)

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
    var newProjectTrigger by remember { mutableIntStateOf(0) }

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
    val current = backStack.currentTopLevel
    val useFloatingCompactNav = compact && top is TopLevel

    CompositionLocalProvider(
        LocalCompactFloatingNav provides compact,
        LocalNewProjectTrigger provides newProjectTrigger,
    ) {
        if (compact) {
            Box(Modifier.fillMaxSize()) {
                HermesNavDisplay(backStack)
                if (useFloatingCompactNav) {
                    val chrome = TopLevelChrome.forRoute(current)
                    FloatingBottomNavDock(
                        current = current,
                        attentionCount = attention.size,
                        chrome = chrome,
                        onSelect = { d ->
                            val selected = d.route == current
                            if (selected && backStack.last() != d.route) {
                                while (backStack.last() != d.route) backStack.removeAt(backStack.lastIndex)
                            } else {
                                backStack.selectTopLevel(d.route)
                            }
                        },
                        onSearch = { backStack.add(SearchRoute) },
                        onCreate = { action ->
                            when (action) {
                                TopLevelCreateAction.NewChat -> backStack.add(ChatRoute())
                                TopLevelCreateAction.NewProject -> newProjectTrigger++
                            }
                        },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .navigationBarsPadding()
                            .padding(horizontal = 12.dp, vertical = 12.dp),
                    )
                }
            }
        } else {
            val type = NavigationSuiteScaffoldDefaults.navigationSuiteType(adaptiveInfo)
            NavigationSuiteScaffold(
                navigationSuiteType = type,
                navigationItems = {
                    destinations.forEach { d ->
                        val selected = d.route == current
                        NavigationSuiteItem(
                            selected = selected,
                            onClick = {
                                if (selected && backStack.last() != d.route) {
                                    while (backStack.last() != d.route) backStack.removeAt(backStack.lastIndex)
                                } else {
                                    backStack.selectTopLevel(d.route)
                                }
                            },
                            icon = {
                                BadgedBox(badge = {
                                    if (d.route == HomeRoute && attention.isNotEmpty()) Badge { Text(attention.size.toString()) }
                                }) {
                                    AnimatedContent(selected, label = "icon") { s -> Icon(if (s) d.selectedIcon else d.icon, null) }
                                }
                            },
                            label = { Text(d.label) },
                            navigationSuiteType = type,
                        )
                    }
                },
            ) {
                HermesNavDisplay(backStack)
            }
        }
    }
}

@Composable
private fun FloatingBottomNavDock(
    current: TopLevel,
    attentionCount: Int,
    chrome: TopLevelChrome,
    onSelect: (Destination) -> Unit,
    onSearch: () -> Unit,
    onCreate: (TopLevelCreateAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 3.dp,
            shadowElevation = 6.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                destinations.forEach { d ->
                    val isSelected = d.route == current
                    FloatingNavItem(
                        destination = d,
                        selected = isSelected,
                        badgeCount = if (d.route == HomeRoute) attentionCount else 0,
                        onClick = { onSelect(d) },
                    )
                }
                AnimatedVisibility(
                    visible = chrome.showSearch,
                    enter = fadeIn() + expandHorizontally(),
                    exit = fadeOut() + shrinkHorizontally(),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        VerticalDivider(
                            modifier = Modifier.height(24.dp).padding(horizontal = 2.dp),
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                        )
                        IconButton(
                            onClick = onSearch,
                            modifier = Modifier.size(44.dp),
                        ) {
                            Icon(
                                FluentIcons.Search,
                                contentDescription = "Search",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = chrome.createAction != null,
            enter = fadeIn() + scaleIn(initialScale = 0.75f),
            exit = fadeOut() + scaleOut(targetScale = 0.75f),
        ) {
            val action = chrome.createAction
            if (action != null) {
                FloatingActionButton(
                    onClick = { onCreate(action) },
                    shape = RoundedCornerShape(20.dp),
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 6.dp),
                    modifier = Modifier.size(58.dp),
                ) {
                    AnimatedContent(targetState = action, label = "create-icon") { target ->
                        val icon = when (target) {
                            TopLevelCreateAction.NewChat -> FluentIcons.ChatAddFilled
                            TopLevelCreateAction.NewProject -> FluentIcons.FolderAddFilled
                        }
                        Icon(icon, contentDescription = target.label, modifier = Modifier.size(24.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun FloatingNavItem(
    destination: Destination,
    selected: Boolean,
    badgeCount: Int,
    onClick: () -> Unit,
) {
    val container = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent
    val content = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
    Surface(
        color = container,
        shape = CircleShape,
        modifier = Modifier
            .clip(CircleShape)
            .clickable(role = Role.Tab, onClick = onClick)
            .semantics {
                this.selected = selected
                contentDescription = destination.label
            },
    ) {
        Column(
            modifier = Modifier
                .widthIn(min = if (selected) 56.dp else 48.dp)
                .height(48.dp)
                .padding(horizontal = if (selected) 10.dp else 6.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            BadgedBox(badge = {
                if (badgeCount > 0) Badge { Text(badgeCount.toString()) }
            }) {
                AnimatedContent(selected, label = "nav-icon") { s ->
                    Icon(
                        if (s) destination.selectedIcon else destination.icon,
                        contentDescription = null,
                        tint = content,
                        modifier = Modifier.size(21.dp),
                    )
                }
            }
            Text(
                destination.label,
                style = MaterialTheme.typography.labelSmall,
                color = content,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
