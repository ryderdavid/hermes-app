package com.ryderdavid.hermes.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.TextButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.ryderdavid.hermes.core.network.ReconnectPolicy
import com.ryderdavid.hermes.core.network.SocketState

/** Centered M3 Expressive loading indicator (the morphing shape loader). */
@Composable
fun LoadingState(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        LoadingIndicator(Modifier.size(56.dp))
    }
}

internal data class EmptyStateSizing(
    val badgeDp: Int,
    val iconDp: Int,
    val verticalPaddingDp: Int,
    val spacingDp: Int,
    val showBody: Boolean,
) {
    companion object {
        /** Scales the hero badge down on tight viewports (e.g., IME open) while keeping it 1:1 square. */
        fun forHeight(availableHeightDp: Float): EmptyStateSizing = when {
            availableHeightDp >= 260f -> EmptyStateSizing(96, 40, 32, 12, showBody = true)
            availableHeightDp >= 180f -> EmptyStateSizing(72, 32, 16, 8, showBody = true)
            else -> EmptyStateSizing(56, 26, 8, 6, showBody = availableHeightDp >= 140f)
        }
    }
}

/**
 * Empty or error state: the icon sits in an M3 Expressive "cookie" shape,
 * then a headline, a line of guidance and an optional action.
 */
@Composable
fun MessageState(
    icon: ImageVector,
    title: String,
    modifier: Modifier = Modifier,
    body: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    isError: Boolean = false,
    extra: (@Composable () -> Unit)? = null,
) {
    BoxWithConstraints(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val sizing = EmptyStateSizing.forHeight(maxHeight.value)
        // Inside a lazy list item the height is unbounded, and a vertical
        // scroller there throws; the list already scrolls, so skip ours.
        val scroll = if (constraints.hasBoundedHeight) Modifier.verticalScroll(rememberScrollState()) else Modifier
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(sizing.spacingDp.dp),
            modifier = Modifier
                .widthIn(max = 420.dp)
                .then(scroll)
                .padding(horizontal = 32.dp, vertical = sizing.verticalPaddingDp.dp),
        ) {
            val container = if (isError) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer
            val onContainer = if (isError) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onPrimaryContainer
            Surface(
                color = container,
                shape = MaterialShapes.Cookie9Sided.toShape(),
                modifier = Modifier.requiredSize(sizing.badgeDp.dp).aspectRatio(1f),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(icon, null, tint = onContainer, modifier = Modifier.size(sizing.iconDp.dp))
                }
            }
            Text(
                title,
                style = MaterialTheme.typography.headlineSmallEmphasized,
                textAlign = TextAlign.Center,
            )
            if (body != null && sizing.showBody) {
                Text(
                    body,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
            if (actionLabel != null && onAction != null) {
                Button(onClick = onAction, modifier = Modifier.padding(top = 8.dp)) { Text(actionLabel) }
            }
            extra?.invoke()
        }
    }
}

/** "Reconnecting to Mac Studio…" */
fun reconnectingLabel(serverName: String): String = "Reconnecting to $serverName\u2026"

/**
 * A whole page waiting on the gateway socket: the expressive loading
 * indicator, what is happening in words, and a low-emphasis "Try now"
 * that reconnects at once instead of waiting out the backoff.
 */
@Composable
fun ReconnectingState(
    serverName: String,
    onTryNow: () -> Unit,
    modifier: Modifier = Modifier,
    body: String? = null,
) {
    Box(modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.widthIn(max = 420.dp),
        ) {
            LoadingIndicator(Modifier.size(56.dp))
            Text(reconnectingLabel(serverName), style = MaterialTheme.typography.headlineSmallEmphasized, textAlign = TextAlign.Center)
            if (body != null) {
                Text(body, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            }
            TextButton(onClick = onTryNow) { Text("Try now") }
        }
    }
}

/**
 * A page section waiting on the gateway socket, in place of a bare spinner.
 * [onTryNow] null leaves the action off (another note on the page has it).
 */
@Composable
fun ReconnectingNote(
    text: String,
    modifier: Modifier = Modifier,
    detail: String? = null,
    onTryNow: (() -> Unit)? = null,
) {
    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(start = 12.dp, top = 8.dp, end = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            LoadingIndicator(Modifier.size(40.dp))
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                Text(text, style = MaterialTheme.typography.bodyLarge)
                if (detail != null) {
                    Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (onTryNow != null) TextButton(onClick = onTryNow) { Text("Try now") }
        }
    }
}

/**
 * Reloads a screen's data when the socket comes back, if its last load failed
 * (typically a 20 s wait for the socket that ran out), so it never sits on an
 * error once the connection is back.
 */
@Composable
fun ReloadWhenReconnected(socketState: SocketState, loadFailed: Boolean, reload: () -> Unit) {
    val failed by rememberUpdatedState(loadFailed)
    val currentReload by rememberUpdatedState(reload)
    var wasReady by remember { mutableStateOf(socketState == SocketState.Ready) }
    LaunchedEffect(socketState) {
        val ready = socketState == SocketState.Ready
        if (ReconnectPolicy.shouldReloadOnReady(wasReady, ready, failed)) currentReload()
        wasReady = ready
    }
}
