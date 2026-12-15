package com.ryderdavid.hermes.ui.pluginui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ryderdavid.hermes.data.extensions.CompiledLinkRule
import com.ryderdavid.hermes.data.extensions.linkify
import com.ryderdavid.hermes.data.pluginui.TranscriptSegment
import com.ryderdavid.hermes.data.surfaces.HtmlArtifacts
import com.ryderdavid.hermes.ui.chat.MarkdownText

/** A finished reply with extension markers: its prose as Markdown, each marker as its card in place. */
@Composable
fun TranscriptSegments(segments: List<TranscriptSegment>, linkRules: List<CompiledLinkRule>, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        segments.forEach { seg ->
            when (seg) {
                is TranscriptSegment.Text -> {
                    val shown = remember(seg.text, linkRules) { linkify(com.ryderdavid.hermes.data.surfaces.MediaImages.prose(HtmlArtifacts.prose(seg.text)), linkRules) }
                    if (shown.isNotBlank()) SelectionContainer { MarkdownText(shown) }
                }
                is TranscriptSegment.RichUi -> RichUiInlineCard(seg.cardId, seg.raw)
                is TranscriptSegment.Atlas -> AtlasInlineCard(seg.canvasId, seg.revision, seg.raw)
            }
        }
    }
}
