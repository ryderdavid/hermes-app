package com.ryderdavid.hermes.ui.chat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CallSplit
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import com.ryderdavid.hermes.core.model.TranscriptItem
import com.ryderdavid.hermes.data.chat.BranchLink
import com.ryderdavid.hermes.ui.navigation.ChatRoute

/** The branches that leave the chat at [item], as chips under that reply. Nothing when there are none. */
@Composable
fun BranchesFromHere(children: List<BranchLink>, item: TranscriptItem.Message, onNavigate: (NavKey) -> Unit, modifier: Modifier = Modifier) {
    if (children.isEmpty()) return
    val here = remember(children, item.text) { children.filter { it.excerpt != null && item.text.startsWith(it.excerpt) } }
    if (here.isEmpty()) return
    FlowRow(
        modifier.fillMaxWidth().padding(top = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        here.forEach { link ->
            BranchChip(
                label = link.childTitle?.takeIf { it.isNotBlank() } ?: "Branch",
                description = "Open branch: ${link.childTitle ?: "untitled"}",
                onClick = { onNavigate(ChatRoute(sessionId = link.childId)) },
            )
        }
    }
}

/** The first row of a branched chat: where it came from, one tap from going back there. */
@Composable
fun BranchOrigin(link: BranchLink, onNavigate: (NavKey) -> Unit, modifier: Modifier = Modifier, onUndo: (() -> Unit)? = null) {
    androidx.compose.foundation.layout.Column(
        modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        BranchChip(
            label = "Branched from ${link.parentTitle?.takeIf { it.isNotBlank() } ?: "another chat"}",
            description = "Open the chat this was branched from",
            onClick = { onNavigate(ChatRoute(sessionId = link.parentId)) },
            trailingArrow = true,
        )
        if (link.auto) {
            // An automatic branch says so, and is one tap from being undone.
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Started for you: this looked like a new topic.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (onUndo != null) {
                    androidx.compose.material3.TextButton(onClick = onUndo) { Text("Undo", style = MaterialTheme.typography.labelLarge) }
                }
            }
        }
    }
}

@Composable
private fun BranchChip(label: String, description: String, onClick: () -> Unit, trailingArrow: Boolean = false) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = Modifier.heightIn(min = 40.dp).semantics { contentDescription = description },
    ) {
        Row(Modifier.padding(start = 12.dp, end = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.AutoMirrored.Rounded.CallSplit, null, Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 260.dp))
            if (trailingArrow) {
                Spacer(Modifier.width(6.dp))
                Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, Modifier.size(16.dp))
            }
        }
    }
}

/** The words under a reply whose branch was asked for: waiting for the turn, retrying, or being made. */
internal fun pendingBranchLabel(pending: com.ryderdavid.hermes.data.chat.PendingBranch): String? = when (pending) {
    com.ryderdavid.hermes.data.chat.PendingBranch.None -> null
    is com.ryderdavid.hermes.data.chat.PendingBranch.Waiting ->
        if (pending.retrying) "Branch refused while busy; trying again" else "Branches when this turn finishes"
    is com.ryderdavid.hermes.data.chat.PendingBranch.Firing -> if (pending.queued) "Branching now" else null
}

/**
 * A branch queued while the chat was busy (queued-branch): a quiet pill under the pinned reply
 * with Cancel while it waits. Nothing for an immediate branch (the reply's own spinner says it).
 */
@Composable
fun PendingBranchRow(pending: com.ryderdavid.hermes.data.chat.PendingBranch, onCancel: () -> Unit, modifier: Modifier = Modifier) {
    val label = pendingBranchLabel(pending) ?: return
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = modifier.heightIn(min = 40.dp),
    ) {
        Row(Modifier.padding(start = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.AutoMirrored.Rounded.CallSplit, null, Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 260.dp))
            if (pending is com.ryderdavid.hermes.data.chat.PendingBranch.Waiting) {
                androidx.compose.material3.TextButton(onClick = onCancel) { Text("Cancel") }
            } else {
                Spacer(Modifier.width(10.dp))
            }
        }
    }
}
