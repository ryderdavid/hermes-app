package com.ryderdavid.hermes.ui.settings

import com.ryderdavid.hermes.ui.components.belowHeader
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Label
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.DensitySmall
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.KeyboardReturn
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.NavKey
import com.ryderdavid.hermes.BuildConfig
import com.ryderdavid.hermes.data.prefs.ColorSource
import com.ryderdavid.hermes.data.prefs.Settings
import com.ryderdavid.hermes.data.prefs.ThemeMode
import com.ryderdavid.hermes.ui.components.GroupRow
import com.ryderdavid.hermes.ui.components.HermesScaffold
import com.ryderdavid.hermes.ui.components.ListGroup
import com.ryderdavid.hermes.ui.components.SwitchRow
import com.ryderdavid.hermes.ui.navigation.AboutRoute
import com.ryderdavid.hermes.ui.navigation.AppearanceRoute
import com.ryderdavid.hermes.ui.navigation.ServersRoute
import com.ryderdavid.hermes.ui.theme.HermesSeeds
import com.ryderdavid.hermes.data.prefs.ChatDensity
import com.ryderdavid.hermes.data.prefs.ClientPreferences
import com.ryderdavid.hermes.data.prefs.ClientSettings
import com.ryderdavid.hermes.ui.backup.BackupRestoreGroup
import com.ryderdavid.hermes.ui.navigation.DefaultModelRoute
import com.ryderdavid.hermes.ui.navigation.ProvidersRoute
import com.ryderdavid.hermes.ui.navigation.NotificationSettingsRoute
import com.ryderdavid.hermes.ui.navigation.VoiceSettingsRoute
import com.ryderdavid.hermes.ui.voice.voiceSummary
import com.ryderdavid.hermes.ui.util.LocalAppContainer
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(onNavigate: (NavKey) -> Unit, onBack: () -> Unit) {
    val container = LocalAppContainer.current
    val prefs = container.preferences
    val settings by prefs.settings.collectAsStateWithLifecycle(initialValue = Settings())
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var notificationsGranted by remember {
        mutableStateOf(Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)
    }
    val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { notificationsGranted = it }
    val clientPrefs = remember { ClientPreferences(context) }
    val client by clientPrefs.settings.collectAsStateWithLifecycle(initialValue = ClientSettings())

    // Sections for backends only some gateways have (the fork's); hidden where the server has none.
    val hasGemini = com.ryderdavid.hermes.ui.util.hasFeature(com.ryderdavid.hermes.core.network.GatewayFeature.Gemini)
    val hasSurfaces = com.ryderdavid.hermes.ui.util.hasFeature(com.ryderdavid.hermes.core.network.GatewayFeature.Surfaces)
    val hasAssist = com.ryderdavid.hermes.ui.util.hasFeature(com.ryderdavid.hermes.core.network.GatewayFeature.Assist)
    HermesScaffold(title = "Settings", onBack = onBack) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 32.dp).belowHeader(),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            item {
                ListGroup(title = "General") {
                    item { GroupRow("Appearance", supporting = "Theme, colour and text size", icon = Icons.Rounded.Palette, onClick = { onNavigate(AppearanceRoute) }) }
                    item { GroupRow("Servers", supporting = "Add, edit or switch gateways", icon = Icons.Rounded.Dns, onClick = { onNavigate(ServersRoute) }) }
                }
            }
            item {
                ListGroup(title = "Chat") {
                    item { SwitchRow("Send with Enter", settings.sendOnEnter, { v -> scope.launch { prefs.setSendOnEnter(v) } }, supporting = "The keyboard's Enter key sends the message", icon = Icons.Rounded.KeyboardReturn) }
                    item { SwitchRow("Show thinking", settings.showReasoning, { v -> scope.launch { prefs.setShowReasoning(v) } }, supporting = "Fold the model's reasoning above replies", icon = Icons.Rounded.Lightbulb) }
                    item { SwitchRow("Show tool activity", settings.showToolActivity, { v -> scope.launch { prefs.setShowToolActivity(v) } }, supporting = "Each tool the agent uses, as it runs", icon = Icons.Rounded.Build) }
                    item { SwitchRow("Haptics", settings.haptics, { v -> scope.launch { prefs.setHaptics(v) } }, icon = Icons.Rounded.Vibration) }
                    item { GroupRow("Session sources", supporting = "Which kinds of chat appear in Chats", icon = Icons.Rounded.FilterList, onClick = { onNavigate(com.ryderdavid.hermes.ui.navigation.SessionSourcesRoute) }) }
                    if (hasGemini) item { GroupRow("Gemini", supporting = "Antigravity and the Gemini API", icon = Icons.Rounded.AutoAwesome, onClick = { onNavigate(com.ryderdavid.hermes.ui.navigation.GeminiRoute) }) }
                    item {
                        SwitchRow(
                            "Compact messages", client.chatDensity == ChatDensity.Compact,
                            { v -> scope.launch { clientPrefs.setChatDensity(if (v) ChatDensity.Compact else ChatDensity.Comfortable) } },
                            supporting = "Tighter bubbles so more messages fit on screen", icon = Icons.Rounded.DensitySmall,
                        )
                    }
                    item {
                        SwitchRow(
                            "Show message metadata", client.showMessageMetadata,
                            { v -> scope.launch { clientPrefs.setShowMessageMetadata(v) } },
                            supporting = "For debugging: shows each message's stored fields", icon = Icons.Rounded.BugReport,
                        )
                    }
                    if (hasSurfaces) item { GroupRow("Interactive cards", supporting = "Cards, charts, canvases and MCP apps Hermes shows in chats", icon = Icons.Rounded.Widgets, onClick = { onNavigate(com.ryderdavid.hermes.ui.navigation.SurfacesSettingsRoute) }) }
                    if (hasAssist) item { GroupRow("Intelligence", supporting = "Auto-route, topic branches, wiki capture and how rich answers get", icon = Icons.Rounded.AutoAwesome, onClick = { onNavigate(com.ryderdavid.hermes.ui.navigation.IntelligenceRoute) }) }
                }
            }
            item {
                ListGroup(title = "Notifications") {
                    if (!notificationsGranted) item {
                        GroupRow(
                            "Allow notifications", supporting = "Needed to tell you when a reply is ready or the agent needs you",
                            icon = Icons.Rounded.Notifications,
                            onClick = { if (Build.VERSION.SDK_INT >= 33) askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS) },
                        )
                    }
                    item {
                        GroupRow(
                            "Notification settings",
                            supporting = if (client.notifications.enabled) "Approvals, questions, finished and failed replies" else "Off",
                            icon = Icons.Rounded.Notifications,
                            onClick = { onNavigate(NotificationSettingsRoute) },
                        )
                    }
                    item { SwitchRow("Keep turns running", settings.keepAliveDuringTurns, { v -> scope.launch { prefs.setKeepAlive(v) } }, supporting = "Stay connected in the background while a reply streams", icon = Icons.Rounded.Sync) }
                }
            }
            item {
                ListGroup(title = "Security") {
                    item { SwitchRow("Lock with biometrics", settings.biometricLock, { v -> scope.launch { prefs.setBiometricLock(v) } }, supporting = "Ask for your fingerprint or face when opening Hermes", icon = Icons.Rounded.Fingerprint) }
                }
            }
            item {
                ListGroup(title = "Model and voice") {
                    item { GroupRow("Providers and sign-ins", supporting = "Subscriptions (ChatGPT/Codex, Claude) and API keys", icon = Icons.Rounded.Key, onClick = { onNavigate(ProvidersRoute) }) }
                    item { GroupRow("Profile default model", supporting = "The model new chats on this server use", icon = Icons.Rounded.SmartToy, onClick = { onNavigate(DefaultModelRoute) }) }
                    item { GroupRow("Read-aloud voice", supporting = voiceSummary(client.voice), icon = Icons.Rounded.RecordVoiceOver, onClick = { onNavigate(VoiceSettingsRoute) }) }
                }
            }
            item { BackupRestoreGroup() }
            item {
                ListGroup {
                    item { GroupRow("About Hermes", supporting = "Version ${BuildConfig.VERSION_NAME}", icon = Icons.Rounded.Info, onClick = { onNavigate(AboutRoute) }) }
                }
            }
        }
    }
}

@Composable
fun AppearanceScreen(onBack: () -> Unit) {
    val prefs = LocalAppContainer.current.preferences
    val settings by prefs.settings.collectAsStateWithLifecycle(initialValue = Settings())
    val a = settings.appearance
    val scope = rememberCoroutineScope()
    HermesScaffold(title = "Appearance", onBack = onBack) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 32.dp).belowHeader(),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            item { PreviewCard() }
            item {
                Column {
                    SectionLabel("Theme")
                    // Connected button group (M3 Expressive): the selected button turns fully round.
                    Row(horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween), modifier = Modifier.fillMaxWidth()) {
                        val modes = listOf(
                            Triple(ThemeMode.System, "System", Icons.Rounded.PhoneAndroid),
                            Triple(ThemeMode.Light, "Light", Icons.Rounded.LightMode),
                            Triple(ThemeMode.Dark, "Dark", Icons.Rounded.DarkMode),
                        )
                        modes.forEachIndexed { i, (mode, label, icon) ->
                            ToggleButton(
                                checked = a.themeMode == mode,
                                onCheckedChange = { scope.launch { prefs.setThemeMode(mode) } },
                                shapes = when (i) {
                                    0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                                    modes.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                                    else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                                },
                                modifier = Modifier.weight(1f).semantics { role = Role.RadioButton },
                            ) {
                                Icon(icon, null, Modifier.size(ToggleButtonDefaults.IconSize))
                                Spacer(Modifier.size(ToggleButtonDefaults.IconSpacing))
                                Text(label)
                            }
                        }
                    }
                }
            }
            item {
                Column {
                    SectionLabel("Colour")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Swatch(
                            selected = a.colorSource == ColorSource.System,
                            color = MaterialTheme.colorScheme.primary,
                            label = "Wallpaper",
                            icon = Icons.Rounded.Wallpaper,
                        ) { scope.launch { prefs.setColorSource(ColorSource.System) } }
                        Swatch(a.colorSource == ColorSource.HermesGold, HermesSeeds.HermesGold, "Hermes gold") {
                            scope.launch { prefs.setColorSource(ColorSource.HermesGold) }
                        }
                        HermesSeeds.Presets.forEach { c ->
                            val argb = c.toArgb()
                            Swatch((a.colorSource as? ColorSource.Seed)?.argb == argb, c, "Colour") {
                                scope.launch { prefs.setColorSource(ColorSource.Seed(argb)) }
                            }
                        }
                    }
                }
            }
            item {
                ListGroup {
                    item {
                        SwitchRow(
                            "Pure black", a.pureBlack, { v -> scope.launch { prefs.setPureBlack(v) } },
                            supporting = "Black backgrounds in dark theme, easier on OLED screens", icon = Icons.Rounded.DarkMode,
                        )
                    }
                }
            }
            item {
                Column {
                    SectionLabel("Navigation")
                    ListGroup {
                        item {
                            SwitchRow(
                                "Show tab labels", a.showNavLabels, { v -> scope.launch { prefs.setShowNavLabels(v) } },
                                supporting = "Names under the icons in the bottom bar", icon = Icons.AutoMirrored.Rounded.Label,
                            )
                        }
                    }
                }
            }
            item {
                Column {
                    SectionLabel("Home composer")
                    Row(horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween), modifier = Modifier.fillMaxWidth()) {
                        val styles = listOf(
                            com.ryderdavid.hermes.data.prefs.HomeComposerStyle.MorphingFab to "Floating button",
                            com.ryderdavid.hermes.data.prefs.HomeComposerStyle.Stacked to "Stacked bar",
                        )
                        styles.forEachIndexed { i, (style, label) ->
                            ToggleButton(
                                checked = a.homeComposerStyle == style,
                                onCheckedChange = { scope.launch { prefs.setHomeComposerStyle(style) } },
                                shapes = if (i == 0) ButtonGroupDefaults.connectedLeadingButtonShapes() else ButtonGroupDefaults.connectedTrailingButtonShapes(),
                                modifier = Modifier.weight(1f).semantics { role = Role.RadioButton },
                            ) {
                                Text(label)
                            }
                        }
                    }
                }
            }
            item {
                Column {
                    SectionLabel("Text size")
                    var scale by remember(a.textScale) { mutableFloatStateOf(a.textScale) }
                    Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = MaterialTheme.shapes.extraLarge) {
                        Column(Modifier.padding(20.dp)) {
                            Text("The quick brown fox", style = MaterialTheme.typography.bodyLarge.copy(fontSize = MaterialTheme.typography.bodyLarge.fontSize * (scale / a.textScale)))
                            Slider(
                                value = scale,
                                onValueChange = { scale = it },
                                onValueChangeFinished = { scope.launch { prefs.setTextScale(scale) } },
                                valueRange = 0.85f..1.3f,
                                steps = 8,
                            )
                            Text("${(scale * 100).toInt()}%", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(text, style = MaterialTheme.typography.labelLargeEmphasized, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 16.dp, bottom = 8.dp))
}

@Composable
private fun Swatch(selected: Boolean, color: Color, label: String, icon: androidx.compose.ui.graphics.vector.ImageVector? = null, onClick: () -> Unit) {
    val shape = if (selected) MaterialShapes.Cookie9Sided.toShape() else CircleShape
    Surface(
        onClick = onClick,
        color = color,
        shape = shape,
        modifier = Modifier
            .size(56.dp)
            .then(if (selected) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, shape) else Modifier)
            .semantics { contentDescription = label; this.selected = selected },
    ) {
        Box(contentAlignment = Alignment.Center) {
            when {
                selected -> Icon(Icons.Rounded.Check, null, tint = Color.White)
                icon != null -> Icon(icon, null, tint = MaterialTheme.colorScheme.onPrimary)
            }
        }
    }
}

@Composable
private fun PreviewCard() {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = MaterialTheme.shapes.extraLarge, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = MaterialTheme.shapes.extraLarge) {
                    Text("Summarise my unread mail", Modifier.padding(horizontal = 16.dp, vertical = 10.dp), color = MaterialTheme.colorScheme.onPrimaryContainer)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.AutoAwesome, null, tint = MaterialTheme.colorScheme.tertiary)
                Spacer(Modifier.size(8.dp))
                Text("Three need a reply today. The rest are newsletters.", style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}

@Composable
fun AboutScreen(onBack: () -> Unit) {
    val uri = LocalUriHandler.current
    HermesScaffold(title = "About", onBack = onBack) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 32.dp).belowHeader(),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            item {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp)) {
                    Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = MaterialShapes.Cookie12Sided.toShape(), modifier = Modifier.size(96.dp)) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(androidx.compose.ui.res.painterResource(com.ryderdavid.hermes.R.drawable.splash_glyph), null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(96.dp))
                        }
                    }
                    Spacer(Modifier.size(16.dp))
                    Text("Hermes", style = MaterialTheme.typography.headlineMediumEmphasized)
                    Text("Version ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("Native Jetpack Compose client · Material 3 Expressive", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            item {
                ListGroup {
                    item {
                        GroupRow("Source code", supporting = "github.com/ryderdavid/hermes-android", icon = Icons.Rounded.Info,
                            trailing = { Icon(Icons.AutoMirrored.Rounded.OpenInNew, null) },
                            onClick = { uri.openUri("https://github.com/ryderdavid/hermes-android") })
                    }
                    item {
                        GroupRow("Hermes Agent", supporting = "The agent this app talks to", icon = Icons.Rounded.AutoAwesome,
                            trailing = { Icon(Icons.AutoMirrored.Rounded.OpenInNew, null) },
                            onClick = { uri.openUri("https://github.com/NousResearch/hermes-agent") })
                    }
                }
            }
            item { ChannelGroup() }
            item { UpdatesGroup() }
            item {
                Text(
                    "Google Sans Flex is used under the SIL Open Font License. Google Sans Flex is a trademark of Google LLC; this app is not affiliated with Google.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
        }
    }
}
