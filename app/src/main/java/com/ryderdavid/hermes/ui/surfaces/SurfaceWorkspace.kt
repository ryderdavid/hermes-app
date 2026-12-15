package com.ryderdavid.hermes.ui.surfaces

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.ryderdavid.hermes.ui.components.TooltipIconButton

/**
 * The chat's own composer (same draft, attachments, model and send), for a
 * workspace that keeps the person talking to Hermes without leaving it. Null
 * outside a chat screen.
 */
val LocalChatComposer = compositionLocalOf<(@Composable (Modifier) -> Unit)?> { null }

/**
 * A full-screen workspace over the chat for a surface that needs the whole
 * screen: a live chart, a canvas, a mock studio, an MCP app or an HTML
 * artifact. Back or the close button leaves it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SurfaceWorkspaceDialog(
    title: String,
    onDismiss: () -> Unit,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        val dialogView = androidx.compose.ui.platform.LocalView.current
        val lightSurface = with(MaterialTheme.colorScheme.surface) { (0.2126f * red + 0.7152f * green + 0.0722f * blue) >= 0.5f }
        androidx.compose.runtime.SideEffect {
            val window = (dialogView.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window
            if (window != null) {
                androidx.core.view.WindowInsetsControllerCompat(window, dialogView).apply {
                    isAppearanceLightStatusBars = lightSurface
                    isAppearanceLightNavigationBars = lightSurface
                }
            }
        }
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.fillMaxSize()) {
                TopAppBar(
                    title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    navigationIcon = { TooltipIconButton(Icons.Rounded.Close, "Close", onDismiss) },
                    actions = actions,
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
                )
                Box(Modifier.fillMaxWidth().weight(1f).navigationBarsPadding().imePadding()) {
                    Column(Modifier.fillMaxSize(), content = content)
                }
            }
        }
    }
}
