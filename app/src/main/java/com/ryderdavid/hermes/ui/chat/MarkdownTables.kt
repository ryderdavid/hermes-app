package com.ryderdavid.hermes.ui.chat

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.semantics.CollectionItemInfo
import androidx.compose.ui.semantics.collectionItemInfo
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mikepenz.markdown.annotator.annotatorSettings
import com.mikepenz.markdown.annotator.buildMarkdownAnnotatedString
import com.mikepenz.markdown.compose.components.MarkdownComponentModel
import com.mikepenz.markdown.compose.elements.LocalTableRowIndex
import com.mikepenz.markdown.compose.elements.MarkdownTable
import org.intellij.markdown.ast.ASTNode
import org.intellij.markdown.flavours.gfm.GFMElementTypes.HEADER
import org.intellij.markdown.flavours.gfm.GFMElementTypes.ROW
import org.intellij.markdown.flavours.gfm.GFMTokenTypes.CELL

/** A table cell shows at most this many lines until it is expanded. */
internal const val TableCellCollapsedLines = 3

private val CellPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 6.dp)

/**
 * A phone-sized Markdown table: it always fits the reply's width (no sideways scroll), is set in a
 * small type size, and wraps each cell to [TableCellCollapsedLines] lines. A cell that is longer
 * gets a small "…" chip that expands it to its full text and collapses it again.
 */
@Composable
internal fun MarkdownTableBlock(model: MarkdownComponentModel) {
    val weights = remember(model.node, model.content) { tableColumnWeights(tableCellTexts(model.node, model.content)) }
    val border = MaterialTheme.colorScheme.outlineVariant
    Box(
        Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .background(MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        MarkdownTable(
            content = model.content,
            node = model.node,
            style = model.typography.table,
            headerBlock = { content, header, _, style ->
                TableRow(
                    content, header, style, weights, rowIndex = 0, header = true,
                    modifier = Modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh),
                )
            },
            rowBlock = { content, row, _, style ->
                val index = LocalTableRowIndex.current
                if (index > 1) HorizontalDivider(color = border.copy(alpha = 0.6f))
                TableRow(content, row, style, weights, rowIndex = index, header = false)
            },
        )
    }
}

@Composable
private fun TableRow(
    content: String,
    row: ASTNode,
    style: TextStyle,
    weights: List<Float>,
    rowIndex: Int,
    header: Boolean,
    modifier: Modifier = Modifier,
) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        row.children.filter { it.type == CELL }.forEachIndexed { col, cell ->
            Box(
                Modifier
                    .weight(weights.getOrElse(col) { 1f })
                    .padding(CellPadding)
                    .semantics {
                        if (header) heading()
                        collectionItemInfo = CollectionItemInfo(rowIndex, 1, col, 1)
                    },
            ) {
                TableCell(content, cell, if (header) style.copy(fontWeight = FontWeight.SemiBold) else style)
            }
        }
    }
}

@Composable
private fun TableCell(content: String, cell: ASTNode, style: TextStyle) {
    val settings = annotatorSettings()
    val text = buildAnnotatedString {
        pushStyle(style.toSpanStyle())
        buildMarkdownAnnotatedString(content = content, node = cell, annotatorSettings = settings)
        pop()
    }
    var expanded by rememberSaveable(content, cell.startOffset) { mutableStateOf(false) }
    var overflows by remember { mutableStateOf(false) }
    Column(Modifier.animateContentSize()) {
        Text(
            text = text,
            style = style,
            maxLines = if (expanded) Int.MAX_VALUE else TableCellCollapsedLines,
            overflow = TextOverflow.Ellipsis,
            onTextLayout = { if (!expanded) overflows = it.hasVisualOverflow },
        )
        if (overflows || expanded) {
            Box(
                Modifier
                    .padding(top = 4.dp)
                    .heightIn(min = 22.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.secondaryContainer)
                    .clickable(onClickLabel = if (expanded) "Collapse cell" else "Show full cell") { expanded = !expanded }
                    .padding(horizontal = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    if (expanded) "less" else "…",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
            }
        }
    }
}

/** The text of every cell, header row first. */
internal fun tableCellTexts(table: ASTNode, content: String): List<List<String>> =
    table.children.filter { it.type == HEADER || it.type == ROW }.map { row ->
        row.children.filter { it.type == CELL }.map { content.substring(it.startOffset, it.endOffset).trim() }
    }

/**
 * Relative column widths: a column is as wide as its longest cell (capped, so one long column does
 * not starve the rest) but never narrower than its longest word, so short columns such as an id or a
 * priority stay slim and the prose column gets the room.
 */
internal fun tableColumnWeights(rows: List<List<String>>): List<Float> {
    val columns = rows.maxOfOrNull { it.size } ?: return emptyList()
    return List(columns) { col ->
        val cells = rows.mapNotNull { it.getOrNull(col) }
        val longest = cells.maxOfOrNull { it.length } ?: 0
        val longestWord = cells.maxOfOrNull { cell -> cell.split(' ').maxOfOrNull { it.length } ?: 0 } ?: 0
        maxOf(longest.coerceAtMost(48), longestWord, 4).toFloat()
    }
}
