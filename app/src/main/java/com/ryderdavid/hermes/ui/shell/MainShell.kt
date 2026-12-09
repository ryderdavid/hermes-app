package com.ryderdavid.hermes.ui.shell

import androidx.compose.animation.AnimatedContent
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.MoreHoriz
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
    Destination(HomeRoute, "Home", Icons.Outlined.Home, Icons.Rounded.Home),
    Destination(ChatsRoute, "Chats", Icons.Outlined.ChatBubbleOutline, Icons.Rounded.ChatBubble),
    Destination(ProjectsRoute, "Projects", Icons.Outlined.Folder, Icons.Rounded.Folder),
    Destination(MoreRoute, "More", Icons.Outlined.MoreHoriz, Icons.Rounded.MoreHoriz),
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
