package com.ryderdavid.hermes.ui.settings

import com.ryderdavid.hermes.ui.components.belowHeader
import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings as AndroidSettings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.QuestionAnswer
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ryderdavid.hermes.data.push.Delivery
import com.ryderdavid.hermes.data.push.DeliveryChoice
import com.ryderdavid.hermes.data.prefs.ClientPreferences
import com.ryderdavid.hermes.data.prefs.ClientSettings
import com.ryderdavid.hermes.data.prefs.NotificationKind
import com.ryderdavid.hermes.ui.components.GroupRow
import com.ryderdavid.hermes.ui.components.HermesScaffold
import com.ryderdavid.hermes.ui.components.ListGroup
import com.ryderdavid.hermes.ui.components.SwitchRow
import com.ryderdavid.hermes.ui.util.LocalAppContainer
import kotlinx.coroutines.launch

/**
 * The kinds this app posts today, with the Flutter client's labels. The
 * Flutter-only kinds (background task, credits, plugin) keep their stored
 * values, and travel in backups, but are not shown because nothing here
 * posts them yet.
 */
private val shownKinds = listOf(
    Triple(NotificationKind.Approval, "Approval needed", "A command is waiting for your approval or denial."),
    Triple(NotificationKind.Input, "Input needed", "Hermes asked a question or needs a password or secret."),
    Triple(NotificationKind.TurnDone, "Response complete", "A turn completed while the app was in the background."),
    Triple(NotificationKind.TurnError, "Turn failed", "A background turn ended with an error."),
    Triple(NotificationKind.Improvement, "Improvements", "A dev build is ready, an improvement failed, Hermes has a question, or a build reached main."),
)

/** Settings → Notifications (Flutter `_NotificationSettings`). */
@Composable
fun NotificationSettingsScreen(onBack: () -> Unit) {
    val container = LocalAppContainer.current
    val context = LocalContext.current
    val prefs = remember { ClientPreferences(context) }
    val client by prefs.settings.collectAsStateWithLifecycle(initialValue = ClientSettings())
    val n = client.notifications
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var granted by remember { mutableStateOf(container.notifier.permissionGranted()) }
    // Coming back from the system settings page re-reads the permission.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { granted = container.notifier.permissionGranted() }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = container.notifier.permissionGranted() }

    fun openSystemSettings() {
        context.startActivity(
            Intent(AndroidSettings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(AndroidSettings.EXTRA_APP_PACKAGE, context.packageName)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    // How improvement news arrives while the app is closed. Firebase shows only when this build
    // carries the extension and the server says it can send.
    val workspace by container.workspace.collectAsStateWithLifecycle()
    val gatewayFcm by container.push.gatewayFcm.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { scope.launch { container.push.refreshCapabilities() } }
    val choices = Delivery.choices(
        current = client.delivery,
        firebaseOffered = Delivery.firebaseOffered(container.push.extensionAvailable, gatewayFcm),
        hasSocket = workspace?.usesSocket != false,
    )

    HermesScaffold(title = "Notifications", onBack = onBack, snackbarHostState = snackbar) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 32.dp).belowHeader(),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            if (!granted) item {
                ListGroup {
                    item {
                        GroupRow(
                            "Notifications are blocked",
                            supporting = "Notifications are blocked at the OS level. Enable them for this app in Android settings.",
                            icon = Icons.Rounded.Warning,
                            onClick = {
                                if (Build.VERSION.SDK_INT >= 33) ask.launch(Manifest.permission.POST_NOTIFICATIONS) else openSystemSettings()
                            },
                        )
                    }
                    item { GroupRow("Open Android notification settings", icon = Icons.Rounded.Notifications, onClick = ::openSystemSettings) }
                }
            }
            item {
                ListGroup {
                    item {
                        SwitchRow(
                            "Enable notifications", n.enabled,
                            { v -> scope.launch { prefs.updateNotifications { it.copy(enabled = v) } } },
                            supporting = "Turning this off disables every notification below.",
                            icon = Icons.Rounded.Notifications,
                        )
                    }
                }
            }
            item {
                ListGroup(title = "Notify me when") {
                    shownKinds.forEach { (kind, label, body) ->
                        item {
                            SwitchRow(
                                label, n.kindEnabled(kind),
                                { v -> scope.launch { prefs.updateNotifications { it.withKind(kind, v) } } },
                                supporting = body,
                                icon = when (kind) {
                                    NotificationKind.Approval -> Icons.Rounded.Shield
                                    NotificationKind.Input -> Icons.Rounded.QuestionAnswer
                                    NotificationKind.TurnError -> Icons.Rounded.ErrorOutline
                                    NotificationKind.Improvement -> Icons.Rounded.SystemUpdate
                                    else -> Icons.Rounded.CheckCircle
                                },
                                enabled = n.enabled,
                            )
                        }
                    }
                }
            }
            item {
                ListGroup(title = "Deliver updates") {
                    choices.forEach { choice ->
                        item {
                            DeliveryRow(choice, selected = choice.mode == client.delivery, enabled = n.kindEnabled(NotificationKind.Improvement) && choice.enabled) {
                                scope.launch { container.push.choose(choice.mode)?.let { snackbar.showSnackbar(it) } }
                            }
                        }
                    }
                }
            }
            item {
                ListGroup(title = "Privacy") {
                    item {
                        SwitchRow(
                            "Hide content in notifications", n.hideContent,
                            { v -> scope.launch { prefs.updateNotifications { it.copy(hideContent = v) } } },
                            supporting = "Notifications only say that a reply finished or Hermes needs you. Approve and Deny move into the app.",
                            icon = Icons.Rounded.VisibilityOff,
                            enabled = n.enabled,
                        )
                    }
                }
            }
            item {
                ListGroup {
                    item {
                        GroupRow(
                            "Send test notification", icon = Icons.AutoMirrored.Rounded.Send,
                            onClick = {
                                val ok = container.notifier.sendTest()
                                scope.launch {
                                    snackbar.showSnackbar(
                                        if (ok) "Test notification sent." else "Could not send the notification — check that the OS allows notifications.",
                                    )
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}

/** One choice of "Deliver updates": a radio row with its cost in one line. */
@Composable
private fun DeliveryRow(choice: DeliveryChoice, selected: Boolean, enabled: Boolean, onChoose: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onChoose)
            .alpha(if (enabled) 1f else 0.38f)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null, enabled = enabled)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(choice.title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            Text(choice.cost, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
