package com.ryderdavid.hermes.ui.shell

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material3.adaptive.navigation3.ListDetailSceneStrategy
import androidx.compose.material3.adaptive.navigation3.rememberListDetailSceneStrategy
import androidx.compose.runtime.Composable
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import com.ryderdavid.hermes.ui.chat.ChatScreen
import com.ryderdavid.hermes.ui.chats.ArchivedScreen
import com.ryderdavid.hermes.ui.chats.ChatsScreen
import com.ryderdavid.hermes.ui.chats.SearchScreen
import com.ryderdavid.hermes.ui.components.MessageState
import com.ryderdavid.hermes.ui.cron.CronEditScreen
import com.ryderdavid.hermes.ui.cron.CronRunsScreen
import com.ryderdavid.hermes.ui.cron.CronScreen
import com.ryderdavid.hermes.ui.home.HomeScreen
import com.ryderdavid.hermes.ui.more.MoreScreen
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp
import androidx.window.core.layout.WindowSizeClass
import com.ryderdavid.hermes.ui.util.LocalPanes
import com.ryderdavid.hermes.ui.util.PaneState
import com.ryderdavid.hermes.ui.navigation.AboutRoute
import com.ryderdavid.hermes.ui.navigation.AppearanceRoute
import com.ryderdavid.hermes.ui.navigation.ArchivedRoute
import com.ryderdavid.hermes.ui.navigation.ChatRoute
import com.ryderdavid.hermes.ui.navigation.ChatsRoute
import com.ryderdavid.hermes.ui.navigation.CronEditRoute
import com.ryderdavid.hermes.ui.navigation.CronRoute
import com.ryderdavid.hermes.ui.navigation.CronRunsRoute
import com.ryderdavid.hermes.ui.navigation.HomeRoute
import com.ryderdavid.hermes.ui.navigation.KeysRoute
import com.ryderdavid.hermes.ui.navigation.MemoryRoute
import com.ryderdavid.hermes.ui.navigation.MoreRoute
import com.ryderdavid.hermes.ui.navigation.ProjectRoute
import com.ryderdavid.hermes.ui.navigation.ProjectsRoute
import com.ryderdavid.hermes.ui.navigation.SearchRoute
import com.ryderdavid.hermes.ui.navigation.ServerEditRoute
import com.ryderdavid.hermes.ui.navigation.ServersRoute
import com.ryderdavid.hermes.ui.navigation.SettingsRoute
import com.ryderdavid.hermes.ui.navigation.SkillsRoute
import com.ryderdavid.hermes.ui.projects.ProjectScreen
import com.ryderdavid.hermes.ui.projects.ProjectsScreen
import com.ryderdavid.hermes.ui.servers.ServerEditScreen
import com.ryderdavid.hermes.ui.servers.ServersScreen
import com.ryderdavid.hermes.ui.settings.AboutScreen
import com.ryderdavid.hermes.ui.settings.AppearanceScreen
import com.ryderdavid.hermes.ui.settings.SettingsScreen
import com.ryderdavid.hermes.ui.workspace.KeysScreen
import com.ryderdavid.hermes.ui.workspace.MemoryScreen
import com.ryderdavid.hermes.ui.workspace.SkillsScreen
import com.ryderdavid.hermes.ui.navigation.DefaultModelRoute
import com.ryderdavid.hermes.ui.navigation.ProvidersRoute
import com.ryderdavid.hermes.ui.navigation.NotificationSettingsRoute
import com.ryderdavid.hermes.ui.navigation.VoiceSettingsRoute
import com.ryderdavid.hermes.ui.settings.DefaultModelScreen
import com.ryderdavid.hermes.ui.settings.ProvidersScreen
import com.ryderdavid.hermes.ui.settings.NotificationSettingsScreen
import com.ryderdavid.hermes.ui.voice.VoicePickerScreen

@Composable
fun HermesNavDisplay(backStack: NavBackStack<NavKey>) {
    val listDetail = rememberListDetailSceneStrategy<NavKey>()
    val panes = remember { PaneState() }
    val wide = currentWindowAdaptiveInfo().windowSizeClass.isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_EXPANDED_LOWER_BOUND)
    // The list marks the chat open beside it. Focus only has meaning while a chat is open on a wide window.
    val top = backStack.lastOrNull() as? ChatRoute
    panes.openChat = if (wide && !panes.focused) top?.sessionId else null
    if (!wide || top == null) panes.focused = false
    val back: () -> Unit = { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) }
    val push: (NavKey) -> Unit = { key ->
        // A chat opened from a list replaces the chat already in the detail pane.
        if (key is ChatRoute && backStack.lastOrNull() is ChatRoute) backStack.removeAt(backStack.lastIndex)
        backStack.add(key)
    }
    val placeholder = ListDetailSceneStrategy.listPane(
        detailPlaceholder = {
            DetailPane {
                MessageState(
                    icon = com.ryderdavid.hermes.ui.components.FluentIcons.ChatRegular,
                    title = "Pick a chat",
                    body = "Choose a chat from the list, or start a new one.",
                )
            }
        },
    )

    CompositionLocalProvider(LocalPanes provides panes) {
    NavDisplay(
        backStack = backStack,
        onBack = back,
        // Focused, the chat takes the whole window: no list-detail scene, so it shows alone.
        sceneStrategies = if (panes.focused) emptyList() else listOf(listDetail),
        // Pages pan sideways: forward slides the new page in from the right, back (and the
        // back swipe, which follows the finger) slides it out to the right again. This
        // replaces Navigation 3's default back, which shrinks the page into a card and drops it.
        transitionSpec = { PagePan.forward },
        popTransitionSpec = { PagePan.back },
        predictivePopTransitionSpec = { PagePan.back },
        entryDecorators = listOf(
            rememberSaveableStateHolderNavEntryDecorator(),
            rememberViewModelStoreNavEntryDecorator(),
        ),
        entryProvider = entryProvider {
            entry<HomeRoute>(metadata = placeholder) { HomeScreen(onNavigate = push) }
            entry<ChatsRoute>(metadata = placeholder) { ChatsScreen(onNavigate = push) }
            entry<ProjectsRoute>(metadata = placeholder) { ProjectsScreen(onNavigate = push) }
            entry<com.ryderdavid.hermes.ui.navigation.ArtifactsRoute>(metadata = placeholder) { com.ryderdavid.hermes.ui.artifacts.ArtifactsScreen(onNavigate = push) }
            entry<MoreRoute> { MoreScreen(onNavigate = push) }
            entry<ProjectRoute>(metadata = placeholder) { r -> ProjectScreen(r.id, r.name, onNavigate = push, onBack = back) }
            entry<SearchRoute>(metadata = placeholder) { SearchScreen(onNavigate = push, onBack = back) }
            entry<ArchivedRoute>(metadata = placeholder) { ArchivedScreen(onNavigate = push, onBack = back) }
            entry<ChatRoute>(metadata = ListDetailSceneStrategy.detailPane()) { r ->
                DetailPane(divided = wide && !panes.focused) { ChatScreen(route = r, onBack = back, onNavigate = push) }
            }
            entry<CronRoute> { CronScreen(onNavigate = push, onBack = back) }
            entry<CronEditRoute> { r -> CronEditScreen(r.id, onBack = back) }
            entry<CronRunsRoute>(metadata = placeholder) { r -> CronRunsScreen(r.id, r.name, onNavigate = push, onBack = back) }
            entry<SkillsRoute> { SkillsScreen(onBack = back) }
            entry<MemoryRoute> { MemoryScreen(onBack = back) }
            entry<KeysRoute> { KeysScreen(onBack = back) }
            entry<SettingsRoute> { SettingsScreen(onNavigate = push, onBack = back) }
            entry<AppearanceRoute> { AppearanceScreen(onBack = back) }
            entry<AboutRoute> { AboutScreen(onBack = back) }
            entry<ServersRoute> { ServersScreen(onNavigate = push, onBack = back) }
            entry<ServerEditRoute> { r -> ServerEditScreen(r.id, onDone = back) }
            entry<com.ryderdavid.hermes.ui.navigation.FilesRoute> { r -> com.ryderdavid.hermes.ui.files.FilesScreen(r.path, r.pickForChat, r.sessionId, onBack = back) }
            entry<com.ryderdavid.hermes.ui.navigation.SpacesRoute> { com.ryderdavid.hermes.ui.spaces.SpacesScreen(onBack = back) }
            entry<com.ryderdavid.hermes.ui.navigation.GeminiRoute> { com.ryderdavid.hermes.ui.gemini.GeminiSettingsScreen(onBack = back) }
            entry<com.ryderdavid.hermes.ui.navigation.SessionSourcesRoute> { com.ryderdavid.hermes.ui.spaces.SessionSourcesScreen(onBack = back) }
            entry<NotificationSettingsRoute> { NotificationSettingsScreen(onBack = back) }
            entry<VoiceSettingsRoute> { VoicePickerScreen(onBack = back) }
            entry<DefaultModelRoute> { DefaultModelScreen(onBack = back) }
            entry<ProvidersRoute> { ProvidersScreen(onBack = back) }
            entry<com.ryderdavid.hermes.ui.navigation.ThreadRoute> { r -> com.ryderdavid.hermes.ui.threads.ThreadScreen(r, onBack = back) }
            entry<com.ryderdavid.hermes.ui.navigation.ProjectBoardRoute> { r -> com.ryderdavid.hermes.ui.boards.ProjectBoardScreen(r.projectId, r.projectName, onNavigate = push, onBack = back) }
            entry<com.ryderdavid.hermes.ui.navigation.KanbanCardRoute> { r -> com.ryderdavid.hermes.ui.boards.KanbanCardScreen(r, onNavigate = push, onBack = back) }
            entry<com.ryderdavid.hermes.ui.navigation.KanbanWorkerThreadRoute> { r -> com.ryderdavid.hermes.ui.boards.KanbanWorkerThreadScreen(r, onBack = back) }
            entry<com.ryderdavid.hermes.ui.navigation.SurfacesSettingsRoute> { com.ryderdavid.hermes.ui.surfaces.SurfacesSettingsScreen(onNavigate = push, onBack = back) }
            entry<com.ryderdavid.hermes.ui.navigation.IntelligenceRoute> { com.ryderdavid.hermes.ui.assist.IntelligenceScreen(onBack = back) }
            entry<com.ryderdavid.hermes.ui.navigation.ExtensionsRoute> { com.ryderdavid.hermes.ui.extensions.ExtensionsScreen(onNavigate = push, onBack = back) }
            entry<com.ryderdavid.hermes.ui.navigation.ExtensionRoute> { r -> com.ryderdavid.hermes.ui.extensions.ExtensionScreen(r.id, onBack = back) }
            entry<com.ryderdavid.hermes.ui.navigation.McpAppsRoute> { com.ryderdavid.hermes.ui.mcp.McpAppsSettingsScreen(onBack = back) }
            entry<com.ryderdavid.hermes.ui.navigation.MindMapsRoute> { com.ryderdavid.hermes.ui.mindmap.MindMapsScreen(onNavigate = push, onBack = back) }
            entry<com.ryderdavid.hermes.ui.navigation.MindMapRoute> { r -> com.ryderdavid.hermes.ui.mindmap.MindMapScreen(r.name, onBack = back) }
            entry<com.ryderdavid.hermes.ui.navigation.DevelopmentRoute> { com.ryderdavid.hermes.ui.devloop.DevelopmentScreen(onNavigate = push, onBack = back) }
        },
    )
    }
}

/**
 * The pane beside the list. A hairline on its leading edge separates the two, so the
 * chat's floating header and the list's do not read as one row.
 */
@Composable
private fun DetailPane(divided: Boolean = true, content: @Composable () -> Unit) {
    val line = MaterialTheme.colorScheme.outlineVariant
    Box(
        if (divided) Modifier.drawWithContent {
            drawContent()
            val x = if (layoutDirection == androidx.compose.ui.unit.LayoutDirection.Ltr) 0.5.dp.toPx() else size.width - 0.5.dp.toPx()
            drawLine(line, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1.dp.toPx())
        } else Modifier,
    ) { content() }
}

/**
 * A plain sideways pan between pages. The page underneath moves a third of the way, so the two
 * read as layers. Emphasized easing with no overshoot: a page that bounces at the end of a
 * pan reads as a toy (deviation from the expressive spatial springs, recorded in the spec).
 */
private object PagePan {
    private val easing = androidx.compose.animation.core.CubicBezierEasing(0.2f, 0f, 0f, 1f)
    private fun <T> spec() = androidx.compose.animation.core.tween<T>(durationMillis = 350, easing = easing)
    private const val UNDER = 3

    val forward: androidx.compose.animation.ContentTransform
        get() = androidx.compose.animation.slideInHorizontally(spec()) { it } togetherWith
            androidx.compose.animation.slideOutHorizontally(spec()) { -it / UNDER }

    // Going back, the page being left stays on top and slides away, uncovering the one beneath.
    val back: androidx.compose.animation.ContentTransform
        get() = androidx.compose.animation.ContentTransform(
            targetContentEnter = androidx.compose.animation.slideInHorizontally(spec()) { -it / UNDER },
            initialContentExit = androidx.compose.animation.slideOutHorizontally(spec()) { it },
            targetContentZIndex = -1f,
        )
}
