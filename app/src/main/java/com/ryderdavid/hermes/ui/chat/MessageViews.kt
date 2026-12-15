package com.ryderdavid.hermes.ui.chat

import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.automirrored.rounded.CallSplit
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
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.MenuDefaults
import com.ryderdavid.hermes.data.extensions.ReplyActionEntry
import com.ryderdavid.hermes.data.extensions.linkify
import com.ryderdavid.hermes.ui.extensions.LocalExtensions
import com.ryderdavid.hermes.ui.extensions.extensionIcon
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.mikepenz.markdown.annotator.annotatorSettings
import com.mikepenz.markdown.annotator.buildMarkdownAnnotatedString
import com.mikepenz.markdown.compose.components.markdownComponents
import com.mikepenz.markdown.compose.elements.MarkdownHighlightedCodeBlock
import com.mikepenz.markdown.compose.elements.MarkdownHighlightedCodeFence
import com.mikepenz.markdown.model.markdownAnnotator
import dev.snipme.highlights.Highlights
import dev.snipme.highlights.model.SyntaxThemes
import androidx.compose.ui.graphics.luminance
import com.mikepenz.markdown.m3.Markdown
import com.mikepenz.markdown.m3.markdownColor
import com.mikepenz.markdown.model.markdownDimens
import com.mikepenz.markdown.m3.markdownTypography
import org.intellij.markdown.MarkdownElementTypes
import org.intellij.markdown.ast.ASTNode
import com.ryderdavid.hermes.core.model.TranscriptItem
import com.ryderdavid.hermes.ui.components.TooltipIconButton
import com.ryderdavid.hermes.ui.components.CopiedNotice
import com.ryderdavid.hermes.ui.components.postHeaderNotice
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
                // A long message (a pasted log, a starter's full prompt) folds to its first
                // lines so the reply under it stays in view; the label opens it.
                var expanded by rememberSaveable(item.key) { mutableStateOf(false) }
                var folds by remember(item.key) { mutableStateOf(false) }
                Column(Modifier.padding(horizontal = if (compact) 12.dp else 16.dp, vertical = if (compact) 6.dp else 12.dp)) {
                    SelectionContainer {
                        Text(
                            item.text, style = MaterialTheme.typography.bodyLarge,
                            maxLines = if (expanded) Int.MAX_VALUE else USER_MESSAGE_FOLD_LINES,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            onTextLayout = { if (!expanded) folds = it.hasVisualOverflow },
                        )
                    }
                    if (folds) {
                        Text(
                            if (expanded) "Show less" else "Show all",
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier
                                .padding(top = 2.dp)
                                .clip(MaterialTheme.shapes.small)
                                .clickable(role = androidx.compose.ui.semantics.Role.Button) { expanded = !expanded }
                                .padding(vertical = 8.dp),
                        )
                    }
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
fun AssistantMessage(
    item: TranscriptItem.Message,
    showReasoning: Boolean,
    modifier: Modifier = Modifier,
    showMetadata: Boolean = false,
    branching: Boolean = false,
    onBranch: (() -> Unit)? = null,
    onReplyAction: ((ReplyActionEntry) -> Unit)? = null,
    /** Failed paths of this reply's file-mutation footer that a later tool call wrote (file-mutation-notice-card). */
    recoveredEdits: Set<String> = emptySet(),
) {
    val extensions = LocalExtensions.current
    Column(modifier.fillMaxWidth()) {
        if (showReasoning && !item.reasoning.isNullOrBlank()) {
            Reasoning(item.reasoning, streaming = item.streaming && item.text.isBlank())
            Spacer(Modifier.size(8.dp))
        }
        if (item.text.isNotBlank()) {
            // The gateway's file-mutation verifier footer becomes a card under the prose once the reply is whole.
            val split = remember(item.text, item.streaming) { splitFinishedReply(item.text, item.streaming) }
            val prose = split.prose
            // A finished reply shows each MEDIA: HTML file as a card, not as its path.
            // Link rules from the packs in force apply once the reply is whole, so a
            // half-written id never flickers between text and link.
            // Extension markers (::richui, ::atlas) become cards in place; while streaming they are hidden.
            val segments = if (item.streaming) null else remember(prose) {
                com.ryderdavid.hermes.data.pluginui.TranscriptMarkers.segments(prose).takeIf { s -> s.any { it !is com.ryderdavid.hermes.data.pluginui.TranscriptSegment.Text } }
            }
            if (segments != null) {
                com.ryderdavid.hermes.ui.pluginui.TranscriptSegments(segments, extensions.linkRules)
            } else {
                val shown = if (item.streaming) com.ryderdavid.hermes.data.pluginui.TranscriptMarkers.withoutMarkers(item.text) else remember(prose, extensions.linkRules) {
                    linkify(
                        com.ryderdavid.hermes.data.surfaces.MediaImages.prose(com.ryderdavid.hermes.data.surfaces.HtmlArtifacts.prose(prose)),
                        extensions.linkRules,
                    )
                }
                if (shown.isNotBlank()) SelectionContainer { MarkdownText(shown) }
            }
            split.notice?.let { FileMutationNoticeCard(it, recoveredEdits, item.key) }
            if (!item.streaming) com.ryderdavid.hermes.ui.artifacts.MediaImageAttachments(item.text)
            if (!item.streaming) com.ryderdavid.hermes.ui.artifacts.HtmlArtifactCards(item.text)
            if (!item.streaming) com.ryderdavid.hermes.ui.pluginui.MockReviewCards(
                item.text, isLatestReply = com.ryderdavid.hermes.ui.pluginui.LocalChatPluginContext.current?.latestReplyKey == item.key,
            )
        }
        if (!item.streaming && item.text.isNotBlank()) {
            ReplyActions(item.text, item.key, branching, onBranch, if (onReplyAction != null) extensions.replyActions else emptyList(), onReplyAction)
        }
        if (showMetadata) MessageMetadata(item, Modifier.padding(top = 4.dp))
    }
}

/** A message of yours longer than this folds; the reply it got matters more than its length. */
private const val USER_MESSAGE_FOLD_LINES = 6

private const val INLINE_CODE_TAG = "hermes_inline_code"

@Composable
fun MarkdownText(text: String, modifier: Modifier = Modifier) {
    val t = MaterialTheme.typography
    // The highlighter would follow the system theme; follow the app's instead.
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val highlights = remember(dark) { Highlights.Builder().theme(SyntaxThemes.atom(darkMode = dark)) }
    val pillColor = MaterialTheme.colorScheme.surfaceContainerHighest
    val inlineCodeTextColor = MaterialTheme.colorScheme.onSurface
    val codeStyle = t.bodySmall.copy(
        fontFamily = FontFamily.Monospace,
        fontSize = 12.5.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.sp,
    )
    val annotator = remember(inlineCodeTextColor) {
        markdownAnnotator(
            annotate = { content, child ->
                if (child.type == MarkdownElementTypes.CODE_SPAN) {
                    val inner = stripInlineBackticks(content.substring(child.startOffset, child.endOffset))
                    pushStringAnnotation(tag = INLINE_CODE_TAG, annotation = inner)
                    pushStyle(
                        SpanStyle(
                            fontFamily = FontFamily.Monospace,
                            fontSize = 13.5.sp,
                            letterSpacing = 0.sp,
                            color = inlineCodeTextColor,
                            background = Color.Transparent,
                        ),
                    )
                    append("\u2009")
                    append(inner)
                    append("\u2009")
                    pop()
                    pop()
                    true
                } else {
                    false
                }
            },
        )
    }
    val components = remember(highlights, pillColor) {
        markdownComponents(
            paragraph = { HermesInlineCodeText(it.content, it.node, it.typography.paragraph, pillColor) },
            text = { HermesInlineCodeText(it.content, it.node, it.typography.text, pillColor) },
            codeBlock = {
                val raw = it.content.substring(it.node.startOffset, it.node.endOffset)
                HermesCodeBlockCard(language = null, rawCode = raw) {
                    MarkdownHighlightedCodeBlock(it.content, it.node, it.typography.code, highlights, showHeader = false)
                }
            },
            codeFence = {
                val raw = it.content.substring(it.node.startOffset, it.node.endOffset)
                val (lang, code) = parseFenceMeta(raw)
                HermesCodeBlockCard(language = lang, rawCode = code) {
                    com.mikepenz.markdown.compose.elements.MarkdownHighlightedCode(code.trim('\n'), lang, it.typography.code, highlights, showHeader = false)
                }
            },
            table = { MarkdownTableBlock(it) },
        )
    }
    Markdown(
        content = text,
        colors = markdownColor(
            codeBackground = Color.Transparent,
            inlineCodeBackground = Color.Transparent,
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
                fontSize = 13.5.sp,
                letterSpacing = 0.sp,
            ),
            table = t.bodySmall,
            // Links read as links by colour and a thin underline, at the text's own weight.
            textLink = androidx.compose.ui.text.TextLinkStyles(
                style = SpanStyle(color = MaterialTheme.colorScheme.primary, textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline),
            ),
        ),
        // Cells share the reply's width, so a table never scrolls sideways.
        dimens = markdownDimens(tableCellWidth = 0.dp),
        // The code card's own header sits above the code, so the block needs no top padding.
        padding = com.mikepenz.markdown.model.markdownPadding(codeBlock = androidx.compose.foundation.layout.PaddingValues(start = 16.dp, top = 0.dp, end = 16.dp, bottom = 14.dp)),
        annotator = annotator,
        components = components,
        modifier = modifier,
    )
}

/** Strips surrounding CommonMark backticks (and one symmetric space pair) from a CODE_SPAN. */
internal fun stripInlineBackticks(raw: String): String {
    val ticks = raw.takeWhile { it == '`' }.length
    if (ticks == 0 || raw.length < ticks * 2) return raw
    val inner = raw.substring(ticks, raw.length - ticks)
    return if (inner.length >= 2 && inner.startsWith(' ') && inner.endsWith(' ') && inner.any { it != ' ' }) {
        inner.substring(1, inner.length - 1)
    } else {
        inner
    }
}

@Composable
private fun HermesInlineCodeText(
    content: String,
    node: ASTNode,
    style: TextStyle,
    pillColor: Color,
) {
    val settings = annotatorSettings()
    val annotated = remember(content, node, settings) {
        androidx.compose.ui.text.buildAnnotatedString {
            buildMarkdownAnnotatedString(content = content, node = node, annotatorSettings = settings)
        }
    }
    var layoutResult by remember(annotated) { mutableStateOf<TextLayoutResult?>(null) }
    Text(
        text = annotated,
        style = style,
        onTextLayout = { layoutResult = it },
        modifier = Modifier.drawBehind {
            val layout = layoutResult ?: return@drawBehind
            val ranges = annotated.getStringAnnotations(INLINE_CODE_TAG, 0, annotated.length)
            if (ranges.isEmpty()) return@drawBehind
            val radius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
            val padX = 2.dp.toPx()
            val insetY = 1.dp.toPx()
            for (range in ranges) {
                if (range.start >= range.end || range.end > annotated.length) continue
                val startLine = layout.getLineForOffset(range.start)
                val endLine = layout.getLineForOffset((range.end - 1).coerceAtLeast(range.start))
                for (line in startLine..endLine) {
                    val segStart = maxOf(range.start, layout.getLineStart(line))
                    val segEnd = minOf(range.end, layout.getLineEnd(line, visibleEnd = true))
                    if (segStart >= segEnd) continue
                    val left = layout.getBoundingBox(segStart).left - padX
                    val right = layout.getBoundingBox((segEnd - 1).coerceAtLeast(segStart)).right + padX
                    val top = layout.getLineTop(line) + insetY
                    val bottom = layout.getLineBottom(line) - insetY
                    if (right > left && bottom > top) {
                        drawRoundRect(
                            color = pillColor,
                            topLeft = Offset(left, top),
                            size = Size(right - left, bottom - top),
                            cornerRadius = radius,
                        )
                    }
                }
            }
        },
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
    val toastHost = com.ryderdavid.hermes.ui.components.LocalHeaderToastHost.current
    var copied by remember { mutableStateOf(false) }
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
    ) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth().height(40.dp).padding(start = 16.dp, end = 4.dp),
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
                            scope.postHeaderNotice(toastHost, CopiedNotice)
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
            Box(Modifier.fillMaxWidth()) {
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
                    Icons.Outlined.Lightbulb, null, tint = MaterialTheme.colorScheme.primary,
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

/**
 * What a finished reply offers: copy it, branch the chat from it, hear it, share it. The
 * icons sit at 40dp on a 48dp target and stay quiet (onSurfaceVariant) so they read as
 * part of the reply's footer, not as a toolbar.
 */
@Composable
private fun ReplyActions(
    text: String,
    key: String,
    branching: Boolean,
    onBranch: (() -> Unit)?,
    more: List<ReplyActionEntry> = emptyList(),
    onMore: ((ReplyActionEntry) -> Unit)? = null,
) {
    val clipboard = LocalClipboard.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptics = com.ryderdavid.hermes.ui.util.LocalHaptics.current
    var copied by remember { mutableStateOf(false) }
    val toastHost = com.ryderdavid.hermes.ui.components.LocalHeaderToastHost.current
    CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides MaterialTheme.colorScheme.onSurfaceVariant) {
        Row(Modifier.padding(top = 2.dp).offset(x = (-12).dp), verticalAlignment = Alignment.CenterVertically) {
            TooltipIconButton(if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy, if (copied) "Copied" else "Copy", {
                haptics.tick()
                scope.launch {
                    clipboard.setClipEntry(ClipData.newPlainText("Reply", text).toClipEntry())
                    scope.postHeaderNotice(toastHost, CopiedNotice)
                    copied = true
                    kotlinx.coroutines.delay(1400)
                    copied = false
                }
            })
            if (onBranch != null) {
                if (branching) {
                    Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { androidx.compose.material3.LoadingIndicator(Modifier.size(28.dp)) }
                } else {
                    TooltipIconButton(Icons.AutoMirrored.Rounded.CallSplit, "Branch in new chat", { haptics.confirm(); onBranch() })
                }
            }
            ReadAloudButton(key, text)
            TooltipIconButton(Icons.Rounded.Share, "Share", {
                context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, text) }, null))
            })
            // Follow-ups the packs in force add. A branching one needs a chat that can branch.
            val offered = more.filter { !it.action.branch || onBranch != null }
            if (onMore != null && offered.isNotEmpty() && !branching) {
                var open by remember { mutableStateOf(false) }
                Box {
                    TooltipIconButton(Icons.Rounded.MoreHoriz, "More follow-ups", { haptics.tick(); open = true })
                    DropdownMenuPopup(expanded = open, onDismissRequest = { open = false }) {
                        DropdownMenuGroup(shapes = MenuDefaults.groupShape(0, 1)) {
                            offered.forEachIndexed { i, entry ->
                                DropdownMenuItem(
                                    text = { Text(entry.action.label) },
                                    supportingText = if (entry.action.branch) { { Text("In a new branch") } } else null,
                                    leadingIcon = { Icon(extensionIcon(entry.action.icon ?: entry.extension.manifest.icon), null) },
                                    onClick = { open = false; haptics.confirm(); onMore(entry) },
                                    shape = MenuDefaults.itemShape(i, offered.size).shape,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun NoticeRow(item: TranscriptItem.Notice, modifier: Modifier = Modifier) {
    if (!item.isError && item.text.contains("self-improvement review", ignoreCase = true)) {
        SelfImprovementNoticeCard(item, modifier)
        return
    }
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

internal data class SelfImprovementSummary(
    val skillName: String?,
    val action: String,
    val headline: String,
    val why: String,
    val beforeSummary: String,
    val afterSummary: String,
)

internal fun parseSelfImprovementNotice(raw: String): SelfImprovementSummary {
    val cleaned = raw.replace("💾", "").replace("Self-improvement review:", "", ignoreCase = true).trim()
    val skillMatch = Regex("""Skill\s+'([^']+)'\s+(\w+)""", RegexOption.IGNORE_CASE).find(cleaned)
    val skill = skillMatch?.groupValues?.getOrNull(1)
    val action = skillMatch?.groupValues?.getOrNull(2)?.lowercase() ?: "updated"
    val headline = if (skill != null) "$skill · $action" else cleaned.ifEmpty { raw }
    val why = if (skill != null) {
        "Hermes reviewed this session and $action the '$skill' skill so future turns apply these rules automatically."
    } else {
        "Hermes reviewed this session and updated its local skill/memory so future turns apply what worked here."
    }
    val beforeSummary = if (skill != null) "Previous '$skill' skill instructions before this session's feedback." else "Previous behavior before this review."
    val afterSummary = if (skill != null) "Updated '$skill' skill with the new rules and corrections from this session." else cleaned.ifEmpty { raw }
    return SelfImprovementSummary(skill, action, headline, why, beforeSummary, afterSummary)
}

@Composable
private fun SelfImprovementNoticeCard(item: TranscriptItem.Notice, modifier: Modifier = Modifier) {
    var expanded by remember(item.key) { mutableStateOf(false) }
    var showBeforeAfter by remember(item.key) { mutableStateOf(false) }
    val parsed = remember(item.text) { parseSelfImprovementNotice(item.text) }
    Surface(
        modifier = modifier.fillMaxWidth().animateContentSize(),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(22.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
    ) {
        Column {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded }
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(28.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Info, null, Modifier.size(16.dp))
                    }
                }
                Spacer(Modifier.size(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        "Self-improvement review · ${parsed.action}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        parsed.skillName ?: parsed.headline,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = if (expanded) 4 else 2,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    )
                }
                Icon(
                    Icons.Rounded.ExpandMore,
                    if (expanded) "Collapse" else "Expand",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp).graphicsLayer { rotationZ = if (expanded) 180f else 0f },
                )
            }
            if (expanded) {
                Column(
                    Modifier.padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                "Why it changed",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text(parsed.why, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            if (parsed.skillName != null) "${parsed.skillName}/SKILL.md" else "SKILL.md",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Surface(
                                onClick = { showBeforeAfter = false },
                                shape = RoundedCornerShape(50),
                                color = if (!showBeforeAfter) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                            ) {
                                Text(
                                    "Diff",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (!showBeforeAfter) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                )
                            }
                            Surface(
                                onClick = { showBeforeAfter = true },
                                shape = RoundedCornerShape(50),
                                color = if (showBeforeAfter) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                            ) {
                                Text(
                                    "Before / After",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (showBeforeAfter) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                )
                            }
                        }
                    }
                    if (!showBeforeAfter) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLowest,
                            shape = RoundedCornerShape(14.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    "- ${parsed.beforeSummary}",
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                    color = MaterialTheme.colorScheme.error,
                                )
                                Text(
                                    "+ ${parsed.afterSummary}",
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                                shape = RoundedCornerShape(12.dp),
                                border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.35f)),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text("Before", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                                    Text(parsed.beforeSummary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                                shape = RoundedCornerShape(12.dp),
                                border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text("After", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                    Text(parsed.afterSummary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
