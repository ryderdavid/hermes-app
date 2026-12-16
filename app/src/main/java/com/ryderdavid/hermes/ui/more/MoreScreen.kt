package com.ryderdavid.hermes.ui.more

import com.ryderdavid.hermes.ui.components.belowHeader
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Workspaces
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import com.ryderdavid.hermes.ui.components.FluentIcons
import com.ryderdavid.hermes.ui.components.GroupRow
import com.ryderdavid.hermes.ui.components.HermesScaffold
import com.ryderdavid.hermes.ui.components.ListGroup
import com.ryderdavid.hermes.ui.navigation.AboutRoute
import com.ryderdavid.hermes.ui.navigation.AppearanceRoute
import com.ryderdavid.hermes.ui.navigation.ArchivedRoute
import com.ryderdavid.hermes.ui.navigation.CronRoute
import com.ryderdavid.hermes.ui.navigation.KeysRoute
import com.ryderdavid.hermes.ui.navigation.MemoryRoute
import com.ryderdavid.hermes.ui.navigation.ServersRoute
import com.ryderdavid.hermes.ui.navigation.SettingsRoute
import com.ryderdavid.hermes.ui.navigation.SkillsRoute
import com.ryderdavid.hermes.ui.shell.ServerMenuButton
import com.ryderdavid.hermes.ui.util.LocalWorkspace

@Composable
fun MoreScreen(onNavigate: (NavKey) -> Unit) {
    val workspace = LocalWorkspace.current
    val uri = LocalUriHandler.current
    val hasKeys = com.ryderdavid.hermes.ui.util.hasFeature(com.ryderdavid.hermes.core.network.GatewayFeature.Keys)
    val hasDevLoop = com.ryderdavid.hermes.ui.util.hasFeature(com.ryderdavid.hermes.core.network.GatewayFeature.DevLoop)
    HermesScaffold(
        title = "More",
        topLevel = true,
        leading = { com.ryderdavid.hermes.ui.components.TabHeaderIcon(FluentIcons.MoreFilled) },
        actions = { ServerMenuButton(onNavigate) },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp).belowHeader(),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            item {
                ListGroup(title = "Automation") {
                    item { GroupRow("Scheduled jobs", supporting = "Cron prompts that run on their own", icon = FluentIcons.Clock, onClick = { onNavigate(CronRoute) }) }
                    item { GroupRow("Skills", supporting = "What Hermes knows how to do", icon = FluentIcons.Sparkle, onClick = { onNavigate(SkillsRoute) }) }
                    item { GroupRow("Extensions", supporting = "Starters, follow-ups and links for the way you work", icon = Icons.Rounded.Extension, onClick = { onNavigate(com.ryderdavid.hermes.ui.navigation.ExtensionsRoute) }) }
                    item { GroupRow("Memory", supporting = "What Hermes remembers about you", icon = Icons.Rounded.Memory, onClick = { onNavigate(MemoryRoute) }) }
                    // The dev-loop plugin; hidden where the server has none.
                    if (hasDevLoop) item {
                        GroupRow("Development", supporting = "Ask Hermes to change a skill, an extension or this app", icon = Icons.Rounded.Build, onClick = { onNavigate(com.ryderdavid.hermes.ui.navigation.DevelopmentRoute) })
                    }
                }
            }
            item {
                ListGroup(title = "Workspace") {
                    item { GroupRow("Archived chats", icon = Icons.Rounded.Inventory2, onClick = { onNavigate(ArchivedRoute) }) }
                    // Keys live on the fork's gateway (keys.*); hidden where the server has none.
                    if (workspace.usesSocket && hasKeys) item {
                        GroupRow("Keys", supporting = "Provider keys and sign-ins on the gateway", icon = Icons.Rounded.Key, onClick = { onNavigate(KeysRoute) })
                    }
                    item {
                        GroupRow(
                            "Open the dashboard", supporting = workspace.connection.dashboardBaseUrl, icon = Icons.Rounded.Dns,
                            trailing = { Icon(Icons.AutoMirrored.Rounded.OpenInNew, null) },
                            onClick = { runCatching { uri.openUri(workspace.connection.dashboardBaseUrl) } },
                        )
                    }
                    item { GroupRow("Files", supporting = "Browse files on the gateway's computer", icon = FluentIcons.FolderRegular, onClick = { onNavigate(com.ryderdavid.hermes.ui.navigation.FilesRoute()) }) }
                    item { GroupRow("Spaces", supporting = "Group chats on this phone", icon = Icons.Rounded.Workspaces, onClick = { onNavigate(com.ryderdavid.hermes.ui.navigation.SpacesRoute) }) }
                    item { GroupRow("Mind maps", supporting = "Ideas as branches, kept as Markdown notes", icon = Icons.Rounded.AccountTree, onClick = { onNavigate(com.ryderdavid.hermes.ui.navigation.MindMapsRoute) }) }
                }
            }
            item {
                ListGroup(title = "App") {
                    item { GroupRow("Settings", icon = FluentIcons.Settings, onClick = { onNavigate(SettingsRoute) }) }
                    item { GroupRow("Appearance", icon = Icons.Rounded.Palette, onClick = { onNavigate(AppearanceRoute) }) }
                    item { GroupRow("Servers", icon = Icons.Rounded.Dns, onClick = { onNavigate(ServersRoute) }) }
                    item { GroupRow("About", icon = Icons.Rounded.Info, onClick = { onNavigate(AboutRoute) }) }
                }
            }
        }
    }
}
