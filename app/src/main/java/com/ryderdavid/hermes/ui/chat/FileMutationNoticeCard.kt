package com.ryderdavid.hermes.ui.chat

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ryderdavid.hermes.data.chat.FileMutationNotice
import com.ryderdavid.hermes.data.chat.FileMutationNotices

/** What the card says for a notice, given which of its files were written later. */
internal data class FileMutationNoticeCopy(val title: String, val body: String, val allRecovered: Boolean, val fixed: Int)

internal fun fileMutationNoticeCopy(notice: FileMutationNotice, recovered: Set<String>): FileMutationNoticeCopy {
    val fixed = notice.failures.count { it.path in recovered }
    val listed = notice.failures.size
    // Unlisted overflow files cannot be checked, so a notice with overflow is never "all recovered".
    val all = fixed == listed && notice.more == 0
    val edits = if (notice.count == 1) "1 file edit" else "${notice.count} file edits"
    return when {
        all -> FileMutationNoticeCopy(
            title = if (notice.count == 1) "Failed edit recovered" else "Failed edits recovered",
            body = "These edits failed at first. Hermes wrote ${if (listed == 1) "the file" else "each file"} successfully later in the chat.",
            allRecovered = true, fixed = fixed,
        )
        fixed > 0 -> FileMutationNoticeCopy(
            title = "$edits didn't apply · $fixed of ${notice.count} fixed later",
            body = "Hermes fixed some of these files later. The ones still marked failed may not have the changes the reply describes.",
            allRecovered = false, fixed = fixed,
        )
        else -> FileMutationNoticeCopy(
            title = "$edits didn't apply",
            body = "Hermes tried to change ${if (notice.count == 1) "this file" else "these files"}, but the edit failed. " +
                "The reply above may describe changes that aren't on disk. Check with git status before relying on it.",
            allRecovered = false, fixed = 0,
        )
    }
}

/**
 * The gateway's file-mutation verifier footer as a card (file-mutation-notice-card): what failed,
 * what it means, and which files the agent wrote successfully later.
 */
@Composable
fun FileMutationNoticeCard(notice: FileMutationNotice, recovered: Set<String>, key: String, modifier: Modifier = Modifier) {
    val copy = fileMutationNoticeCopy(notice, recovered)
    val cs = MaterialTheme.colorScheme
    var expanded by rememberSaveable(key, copy.allRecovered) { mutableStateOf(!copy.allRecovered) }
    Surface(
        modifier = modifier.fillMaxWidth().padding(top = 8.dp).animateContentSize(),
        color = cs.surfaceContainerLow,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, if (copy.allRecovered) cs.outlineVariant.copy(alpha = 0.5f) else cs.error.copy(alpha = 0.45f)),
    ) {
        Column {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button, onClickLabel = if (expanded) "Hide files" else "Show files") { expanded = !expanded }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = if (copy.allRecovered) cs.tertiaryContainer else cs.errorContainer,
                    contentColor = if (copy.allRecovered) cs.onTertiaryContainer else cs.onErrorContainer,
                    modifier = Modifier.size(32.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(if (copy.allRecovered) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline, null, Modifier.size(18.dp))
                    }
                }
                Spacer(Modifier.size(12.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        "File edit check",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (copy.allRecovered) cs.tertiary else cs.error,
                    )
                    Text(copy.title, style = MaterialTheme.typography.titleSmall, color = cs.onSurface)
                    Text(copy.body, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                }
                Icon(
                    Icons.Rounded.ExpandMore, null,
                    tint = cs.onSurfaceVariant,
                    modifier = Modifier.padding(start = 8.dp).size(20.dp).graphicsLayer { rotationZ = if (expanded) 180f else 0f },
                )
            }
            if (expanded) {
                Column(
                    Modifier.padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    notice.failures.forEach { f ->
                        val fixed = f.path in recovered
                        Surface(
                            color = cs.surfaceContainerLowest,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        f.path,
                                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                        color = cs.onSurface,
                                        maxLines = 2, overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Spacer(Modifier.size(8.dp))
                                    StatusChip(fixed)
                                }
                                Text(
                                    if (fixed) "${f.tool} failed: ${f.error}" else "${f.tool}: ${f.error}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = cs.onSurfaceVariant,
                                    maxLines = 4, overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                    if (notice.more > 0) {
                        Text(
                            "and ${notice.more} more not listed",
                            style = MaterialTheme.typography.labelMedium,
                            color = cs.onSurfaceVariant,
                            modifier = Modifier.padding(start = 4.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusChip(fixed: Boolean) {
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(50),
        color = if (fixed) cs.tertiaryContainer else cs.errorContainer,
        contentColor = if (fixed) cs.onTertiaryContainer else cs.onErrorContainer,
    ) {
        Text(
            if (fixed) "Fixed later" else "Still failed",
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

/** A reply's prose with the verifier footer taken out, and the footer, once the reply is whole. */
internal fun splitFinishedReply(text: String, streaming: Boolean) =
    if (streaming) com.ryderdavid.hermes.data.chat.SplitReply(text, null) else FileMutationNotices.split(text)
