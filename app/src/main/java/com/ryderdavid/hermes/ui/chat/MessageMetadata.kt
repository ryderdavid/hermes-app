package com.ryderdavid.hermes.ui.chat

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.ryderdavid.hermes.core.model.TranscriptItem
import java.time.Instant

/**
 * The fields stored for one message, one per line, values cut at 80
 * characters: the Compose take on Flutter's "Show message metadata"
 * (stored as `verbose_mode`), for debugging.
 */
internal fun metadataLines(item: TranscriptItem.Message): List<String> = buildList {
    add("role: " + item.role.name.lowercase())
    add("key: " + item.key)
    item.timestamp?.let { ts ->
        // History timestamps arrive in seconds, live ones in milliseconds.
        val millis = if (ts < 100_000_000_000L) ts * 1000 else ts
        add("timestamp: " + Instant.ofEpochMilli(millis))
    }
    if (item.streaming) add("streaming: true")
    if (item.failed) add("failed: true")
    item.reasoning?.takeIf { it.isNotEmpty() }?.let { add("reasoning: " + it.cut()) }
    if (item.imageUris.isNotEmpty()) add("images: " + item.imageUris.joinToString().cut())
    add("length: ${item.text.length}")
}

private fun String.cut() = replace('\n', ' ').let { if (it.length > 80) it.take(80) + "…" else it }

@Composable
fun MessageMetadata(item: TranscriptItem.Message, modifier: Modifier = Modifier) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHighest, shape = MaterialTheme.shapes.small, modifier = modifier) {
        SelectionContainer {
            Text(
                metadataLines(item).joinToString("\n"),
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
    }
}
