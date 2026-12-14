package com.ryderdavid.hermes.ui.shell

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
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
import com.ryderdavid.hermes.ui.navigation.ProjectsRoute
import com.ryderdavid.hermes.ui.navigation.TopLevel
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
    val showNav = top is TopLevel || !compact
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
    val navInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val bottomInset = when {
        isBar -> with(density) { barPx.toDp() }
        showNav -> navInset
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
            CompositionLocalProvider(LocalBottomBarInset provides bottomInset) { HermesNavDisplay(backStack) }
            if (isBar) {
                // Measure only the pill (with its margins and the navigation inset), never this
                // Box: the Box also holds the SoftEdge, whose height is derived from barPx, so
                // measuring the Box made the edge grow each frame until it covered the screen.
                Box(Modifier.align(Alignment.BottomCenter)) {
                    SoftEdge(solid = with(density) { barPx.toDp() }, fromTop = false)
                    androidx.compose.material3.Surface(
                        shape = androidx.compose.foundation.shape.CircleShape,
                        color = com.ryderdavid.hermes.ui.components.floatingChromeColor(),
                        shadowElevation = com.ryderdavid.hermes.ui.components.floatingChromeShadow(),
                        border = com.ryderdavid.hermes.ui.components.floatingChromeBorder(),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .onSizeChanged { barPx = it.height }
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                            .padding(bottom = navInset),
                    ) {
                        NavigationBar(
                            containerColor = Color.Transparent,
                            tonalElevation = 0.dp,
                            windowInsets = WindowInsets(0, 0, 0, 0),
                        ) {
                            destinations.forEach { d ->
                                NavigationBarItem(
                                    selected = d.route == current,
                                    onClick = { onSelect(d) },
                                    icon = { icon(d) },
                                    label = { Text(d.label) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
