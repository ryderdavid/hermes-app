package com.ryderdavid.hermes.ui.chat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ryderdavid.hermes.data.selfbuild.BuildTarget
import com.ryderdavid.hermes.data.selfbuild.SelfBuildTag

/*
 * The "@Hermes" tag in a composer (openspec: self-build). Everything here leaves the field's
 * text alone except two moments the person asked for: picking the suggestion, and finishing
 * "@her" with a space or Enter. Tinting is a visual transformation with an identity offset
 * mapping, so the keyboard's composing range is never touched (see DraftField.kt, hc-qsv).
 */

/** The field after [typed]: "@her" plus a space or Enter becomes "@Hermes ". */
internal fun completeMention(typed: TextFieldValue): TextFieldValue {
    // Only when the cursor sits at the very end: an edit in the middle of a message is not a mention being typed.
    if (!typed.selection.collapsed || typed.selection.end != typed.text.length) return typed
    val done = SelfBuildTag.completeOnSeparator(typed.text) ?: return typed
    return TextFieldValue(done, TextRange(done.length))
}

/** The field with the mention picked from the suggestion. */
internal fun pickMention(): TextFieldValue = (SelfBuildTag.MENTION + " ").let { TextFieldValue(it, TextRange(it.length)) }

/** [value] with its routing hint set to [target] (null removes it), cursor at the end. */
internal fun retarget(value: TextFieldValue, target: BuildTarget?): TextFieldValue {
    val text = SelfBuildTag.withTarget(value.text, target)
    return TextFieldValue(text, TextRange(text.length))
}

/** Tints the mention, and the routing word after it, as one token. Changes no characters. */
internal class MentionTransformation(private val color: Color, private val background: Color) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val tag = SelfBuildTag.parse(text.text) ?: return TransformedText(text, OffsetMapping.Identity)
        val styled = AnnotatedString.Builder(text).apply {
            val style = SpanStyle(color = color, background = background, fontWeight = FontWeight.SemiBold)
            addStyle(style, tag.mentionStart, tag.mentionEnd)
            if (tag.hintStart >= 0) addStyle(SpanStyle(color = color, fontWeight = FontWeight.Medium), tag.hintStart, tag.hintEnd)
        }.toAnnotatedString()
        return TransformedText(styled, OffsetMapping.Identity)
    }

    override fun equals(other: Any?) = other is MentionTransformation && other.color == color && other.background == background
    override fun hashCode() = 31 * color.hashCode() + background.hashCode()
}

/** The one suggestion "@" brings up: a tap writes the mention. */
@Composable
internal fun MentionSuggestion(onPick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        onClick = onPick,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.tertiaryContainer,
        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
        modifier = modifier.fillMaxWidth().semantics { contentDescription = "Tag Hermes: fix or improve Hermes itself" },
    ) {
        Row(Modifier.heightIn(min = 56.dp).padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.AutoFixHigh, null, Modifier.size(22.dp))
            Spacer(Modifier.width(12.dp))
            Column {
                Text("Hermes", style = MaterialTheme.typography.titleSmallEmphasized)
                Text("Fix or improve Hermes itself", style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** Under a tagged draft: what sending will do, and where to send it (neither chosen = Hermes decides). */
@Composable
internal fun TaggedHint(target: BuildTarget?, onTarget: (BuildTarget?) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            "Files an issue for Hermes and builds a fix on dev",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BuildTarget.entries.forEach { t ->
                val selected = target == t
                FilterChip(
                    selected = selected,
                    onClick = { onTarget(if (selected) null else t) },
                    label = { Text(t.label) },
                    leadingIcon = if (selected) ({ Icon(Icons.Rounded.Check, null, Modifier.size(18.dp)) }) else null,
                )
            }
        }
    }
}
