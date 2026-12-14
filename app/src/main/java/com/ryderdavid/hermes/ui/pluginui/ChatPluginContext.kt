package com.ryderdavid.hermes.ui.pluginui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import com.ryderdavid.hermes.data.pluginui.PluginUiApi
import com.ryderdavid.hermes.data.pluginui.TranscriptMarkers
import com.ryderdavid.hermes.ui.util.LocalWorkspace

/**
 * What the extension cards in a chat need from the chat around them: the chat's stored session
 * id (to find mock-review boards it made), a way to put text in the composer (Atlas `action`),
 * the newest finished reply (where boards that no message links are shown) and the review ids
 * some message already links. Null outside a chat screen: cards then work without those.
 */
data class ChatPluginContext(
    val sessionId: String?,
    val putInComposer: (String) -> Unit,
    val latestReplyKey: String? = null,
    val linkedReviewIds: Set<String> = emptySet(),
    val sendToChat: ((String) -> Unit)? = null,
)

val LocalChatPluginContext = compositionLocalOf<ChatPluginContext?> { null }

/** The review ids the mock-review links in [texts] name. */
fun linkedReviewIds(texts: List<String>): Set<String> =
    texts.flatMap { TranscriptMarkers.mockReviewLinks(it) }.map { it.reviewId }.toSet()

/** The plugin routes of the open server. */
@Composable
internal fun rememberPluginUiApi(): PluginUiApi {
    val workspace = LocalWorkspace.current
    return remember(workspace) { PluginUiApi(workspace.dashboard, workspace.connection.id) }
}
