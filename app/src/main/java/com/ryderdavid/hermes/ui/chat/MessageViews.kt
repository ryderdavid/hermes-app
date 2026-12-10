package com.ryderdavid.hermes.ui.chat

import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.clickable
import coil3.compose.AsyncImage
import com.mikepenz.markdown.compose.components.markdownComponents
import com.mikepenz.markdown.compose.elements.MarkdownHighlightedCodeBlock
import com.mikepenz.markdown.compose.elements.MarkdownHighlightedCodeFence
import dev.snipme.highlights.Highlights
import dev.snipme.highlights.model.SyntaxThemes
import androidx.compose.ui.graphics.luminance
import com.mikepenz.markdown.m3.Markdown
import com.mikepenz.markdown.m3.markdownColor
import com.mikepenz.markdown.model.markdownDimens
import com.mikepenz.markdown.m3.markdownTypography
import com.ryderdavid.hermes.core.model.TranscriptItem
import com.ryderdavid.hermes.ui.components.TooltipIconButton
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import android.content.ClipData
import androidx.compose.ui.platform.toClipEntry
import com.ryderdavid.hermes.data.prefs.ChatDensity
import com.ryderdavid.hermes.ui.voice.ReadAloudButton

/** The person's message: a tonal bubble on the end side, with a tighter corner at its tail. */
@Composable
fun UserMessage(
    item: TranscriptItem.Message,
    modifier: Modifier = Modifier,
    density: ChatDensity = ChatDensity.Comfortable,
    showMetadata: Boolean = false,
) {
    val compact = density == ChatDensity.Compact
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.End) {
        if (item.imageUris.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End), modifier = Modifier.padding(bottom = 6.dp)) {
                item.imageUris.forEach { uri ->
                    AsyncImage(
                        model = uri, contentDescription = "Attached image", contentScale = ContentScale.Crop,
                        modifier = Modifier.size(120.dp).clip(MaterialTheme.shapes.large),
                    )
                }
            }
        }
        if (item.text.isNotBlank()) {
            Surface(
                color = if (item.failed) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer,
                contentColor = if (item.failed) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onPrimaryContainer,
                shape = RoundedCornerShape(24.dp, 24.dp, 6.dp, 24.dp),
                modifier = Modifier.widthIn(max = 560.dp).padding(start = 48.dp),
            ) {
                SelectionContainer {
                    Text(
                        item.text, style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.padding(horizontal = if (compact) 12.dp else 16.dp, vertical = if (compact) 6.dp else 12.dp),
                    )
                }
            }
        }
        if (item.failed) {
            Text("Not sent", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 4.dp, end = 8.dp))
        }
        if (showMetadata) MessageMetadata(item, Modifier.padding(top = 4.dp))
    }
}

/** The agent's reply: full-width markdown, no bubble, with reasoning folded above and actions below. */
@Composable
fun AssistantMessage(item: TranscriptItem.Message, showReasoning: Boolean, modifier: Modifier = Modifier, showMetadata: Boolean = false) {
    Column(modifier.fillMaxWidth().animateContentSize()) {
        if (showReasoning && !item.reasoning.isNullOrBlank()) {
            Reasoning(item.reasoning, streaming = item.streaming && item.text.isBlank())
            Spacer(Modifier.size(8.dp))
        }
        if (item.text.isNotBlank()) {
            // A finished reply shows each MEDIA: HTML file as a card, not as its path.
            val shown = if (item.streaming) item.text else remember(item.text) { com.ryderdavid.hermes.data.surfaces.HtmlArtifacts.prose(item.text) }
            if (shown.isNotBlank()) SelectionContainer { MarkdownText(shown) }
            if (!item.streaming) com.ryderdavid.hermes.ui.artifacts.HtmlArtifactCards(item.text)
        }
        if (!item.streaming && item.text.isNotBlank()) {
            ReplyActions(item.text, item.key)
        }
        if (showMetadata) MessageMetadata(item, Modifier.padding(top = 4.dp))
    }
}

@Composable
fun MarkdownText(text: String, modifier: Modifier = Modifier) {
    val t = MaterialTheme.typography
    // The highlighter would follow the system theme; follow the app's instead.
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val highlights = remember(dark) { Highlights.Builder().theme(SyntaxThemes.atom(darkMode = dark)) }
    val codeStyle = t.bodySmall.copy(
        fontFamily = FontFamily.Monospace,
        fontSize = androidx.compose.ui.unit.TextUnit(12.5f, androidx.compose.ui.unit.TextUnitType.Sp),
        lineHeight = androidx.compose.ui.unit.TextUnit(18f, androidx.compose.ui.unit.TextUnitType.Sp),
        letterSpacing = androidx.compose.ui.unit.TextUnit(0f, androidx.compose.ui.unit.TextUnitType.Sp),
    )
    val components = remember(highlights) {
        markdownComponents(
            codeBlock = {
                val raw = it.content.substring(it.node.startOffset, it.node.endOffset)
                HermesCodeBlockCard(language = null, rawCode = raw) {
                    MarkdownHighlightedCodeBlock(it.content, it.node, it.typography.code, highlights)
                }
            },
            codeFence = {
                val raw = it.content.substring(it.node.startOffset, it.node.endOffset)
                val (lang, code) = parseFenceMeta(raw)
                HermesCodeBlockCard(language = lang, rawCode = code) {
                    MarkdownHighlightedCodeFence(it.content, it.node, it.typography.code, highlights)
                }
            },
            table = { MarkdownTableBlock(it) },
        )
    }
    Markdown(
        content = text,
        colors = markdownColor(
            codeBackground = androidx.compose.ui.graphics.Color.Transparent,
            inlineCodeBackground = MaterialTheme.colorScheme.surfaceContainerHighest,
        ),
        typography = markdownTypography(
            h1 = t.headlineSmallEmphasized,
            h2 = t.titleLargeEmphasized,
            h3 = t.titleMediumEmphasized,
            h4 = t.titleMedium,
            h5 = t.titleSmall,
            h6 = t.titleSmall,
            text = t.bodyLarge,
            paragraph = t.bodyLarge,
            code = codeStyle,
            inlineCode = t.bodyMedium.copy(
                fontFamily = FontFamily.Monospace,
                letterSpacing = androidx.compose.ui.unit.TextUnit(0f, androidx.compose.ui.unit.TextUnitType.Sp),
            ),
            table = t.bodySmall,
        ),
        // Cells share the reply's width, so a table never scrolls sideways.
        dimens = markdownDimens(tableCellWidth = 0.dp),
        components = components,
        modifier = modifier,
    )
}

/** Extracts the language label and inner code body from a raw Markdown fenced code block. */
internal fun parseFenceMeta(raw: String): Pair<String?, String> {
    val lines = raw.lines()
    if (lines.isEmpty()) return null to raw
    val first = lines.first().trim()
    val fenceChar = first.firstOrNull()?.takeIf { it == '`' || it == '~' }
    val lang = if (fenceChar != null) {
        first.dropWhile { it == fenceChar }.trim().takeIf { it.isNotEmpty() }
    } else null
    val bodyLines = lines.drop(1).let { rest ->
        val last = rest.lastOrNull()?.trim().orEmpty()
        if (fenceChar != null && last.isNotEmpty() && last.all { it == fenceChar }) rest.dropLast(1) else rest
    }
    return lang to bodyLines.joinToString("\n")
}

@Composable
private fun HermesCodeBlockCard(
    language: String?,
    rawCode: String,
    content: @Composable () -> Unit,
) {
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    var copied by remember { mutableStateOf(false) }
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
    ) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 6.dp, top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = language ?: "code",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                androidx.compose.material3.TextButton(
                    onClick = {
                        scope.launch {
                            clipboard.setClipEntry(ClipData.newPlainText("code", rawCode).toClipEntry())
                            copied = true
                            kotlinx.coroutines.delay(1400)
                            copied = false
                        }
                    },
                ) {
                    Icon(Icons.Rounded.ContentCopy, null, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.size(4.dp))
                    Text(if (copied) "Copied" else "Copy", style = MaterialTheme.typography.labelMedium)
                }
            }
            Box(Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, bottom = 6.dp)) {
                content()
            }
        }
    }
}

@Composable
private fun Reasoning(text: String, streaming: Boolean) {
    var open by rememberSaveable { mutableStateOf(false) }
    val transition = rememberInfiniteTransition(label = "thinking")
    val alpha by transition.animateFloat(0.5f, 1f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "alpha")
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.clip(MaterialTheme.shapes.large).clickable { open = !open },
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp).animateContentSize()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Outlined.Lightbulb, null, tint = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.size(18.dp).then(if (streaming) Modifier.graphicsAlpha(alpha) else Modifier),
                )
                Spacer(Modifier.size(8.dp))
                Text(
                    if (streaming) "Thinking…" else "Thought process",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Icon(Icons.Rounded.ExpandMore, null, modifier = Modifier.size(18.dp).rotate(if (open) 180f else 0f), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            AnimatedVisibility(open) {
                Text(
                    text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
    }
}

private fun Modifier.graphicsAlpha(value: Float) = graphicsLayer { alpha = value }

@Composable
private fun ReplyActions(text: String, key: String) {
    val clipboard = LocalClipboard.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    Row(Modifier.padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(0.dp)) {
        TooltipIconButton(Icons.Rounded.ContentCopy, "Copy", {
            scope.launch { clipboard.setClipEntry(ClipData.newPlainText("Reply", text).toClipEntry()) }
        })
        TooltipIconButton(Icons.Rounded.Share, "Share", {
            context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, text) }, null))
        })
        ReadAloudButton(key, text)
    }
}

@Composable
fun NoticeRow(item: TranscriptItem.Notice, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Surface(
            color = if (item.isError) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = if (item.isError) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurfaceVariant,
            shape = RoundedCornerShape(50),
        ) {
            Row(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(if (item.isError) Icons.Rounded.ErrorOutline else Icons.Rounded.Info, null, Modifier.size(16.dp))
                Spacer(Modifier.size(8.dp))
                Text(item.text, style = MaterialTheme.typography.labelLarge, maxLines = 3)
            }
        }
    }
}
