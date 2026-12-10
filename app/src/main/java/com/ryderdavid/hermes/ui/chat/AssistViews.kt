package com.ryderdavid.hermes.ui.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.rounded.AltRoute
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ryderdavid.hermes.core.model.AnsweredBy
import com.ryderdavid.hermes.core.model.TranscriptItem

/*
 * What assist adds to a chat: who answered a routed turn, the "new topic" offer, and the
 * notes a round left for the wiki. Each is one quiet row; none asks for a tap to carry on.
 */

/**
 * Under a reply that auto-route sent elsewhere: which model answered, and one tap to ask the
 * chat's own model instead. Routing is never silent.
 */
@Composable
fun RouteLine(by: AnsweredBy, mainLabel: String?, onRedo: (() -> Unit)?, modifier: Modifier = Modifier) {
    val delegated = by.route == "delegate"
    val text = if (delegated) "Handed to a helper on ${by.label}" else "Answered by ${by.label}"
    Row(modifier.fillMaxWidth().heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(
            if (delegated) Icons.Rounded.Groups else Icons.Rounded.Bolt, null,
            Modifier.size(16.dp), tint = MaterialTheme.colorScheme.tertiary,
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        if (onRedo != null) {
            Spacer(Modifier.width(4.dp))
            TextButton(onClick = onRedo, modifier = Modifier.heightIn(min = 40.dp)) {
                Text(
                    if (mainLabel.isNullOrBlank()) "Ask the main model" else "Ask $mainLabel",
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * Under the person's own message when it looks like a new topic: branch it, or wave the
 * offer away. Sits at the end side, under the bubble it is about.
 */
@Composable
fun BranchOfferRow(offer: TranscriptItem.BranchOffer, onAccept: () -> Unit, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
        Surface(
            onClick = onAccept,
            enabled = !offer.busy,
            shape = CircleShape,
            color = MaterialTheme.colorScheme.tertiaryContainer,
            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
            modifier = Modifier.heightIn(min = 44.dp).semantics {
                contentDescription = "This looks like a new topic. Continue it in a branch" + (offer.title?.let { ": $it" } ?: "")
            },
        ) {
            Row(Modifier.padding(start = 12.dp, end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                if (offer.busy) LoadingIndicator(Modifier.size(22.dp)) else Icon(Icons.AutoMirrored.Rounded.CallSplit, null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Column(Modifier.widthIn(max = 240.dp).padding(vertical = 6.dp)) {
                    Text(if (offer.busy) "Starting a branch" else "New topic? Branch it", style = MaterialTheme.typography.labelLarge, maxLines = 1)
                    offer.title?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        IconButton(onClick = onDismiss, enabled = !offer.busy) {
            Icon(Icons.Rounded.Close, "Keep this topic here", Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/**
 * What the round just finished is worth keeping: a folded card of note titles. One tap
 * saves them all to the wiki; opening it shows each note, and a note can be dropped first.
 */
@Composable
fun CaptureCard(
    item: TranscriptItem.Capture,
    onSave: () -> Unit,
    onDrop: (String) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var open by rememberSaveable(item.key) { mutableStateOf(false) }
    val saved = item.saved != null
    val count = item.notes.size
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier.fillMaxWidth().animateContentSize(),
    ) {
        Column {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable(onClickLabel = if (open) "Hide the notes" else "Show the notes", role = Role.Button) { open = !open }
                    .heightIn(min = 56.dp)
                    .padding(start = 14.dp, end = 6.dp)
                    .semantics { stateDescription = if (open) "Expanded" else "Collapsed" },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    if (saved) Icons.Rounded.CheckCircle else Icons.Rounded.BookmarkAdd, null,
                    Modifier.size(20.dp), tint = if (saved) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary,
                )
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        when {
                            saved -> "Saved to your wiki"
                            count == 1 -> "1 note worth keeping"
                            else -> "$count notes worth keeping"
                        },
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Text(
                        item.error ?: item.notes.joinToString(" · ") { it.title },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (item.error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                when {
                    item.saving -> LoadingIndicator(Modifier.padding(end = 10.dp).size(28.dp))
                    !saved -> FilledTonalButton(onClick = onSave, modifier = Modifier.padding(start = 8.dp)) { Text(if (item.error != null) "Retry" else "Save") }
                }
                Icon(
                    Icons.Rounded.ExpandMore, null,
                    Modifier.padding(horizontal = 6.dp).size(20.dp).rotate(if (open) 180f else 0f),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            AnimatedVisibility(open) {
                Column(Modifier.padding(start = 14.dp, end = 6.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    item.notes.forEach { note ->
                        Row(verticalAlignment = Alignment.Top) {
                            Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                                Text(note.kindLabel().uppercase(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.tertiary)
                                Text(note.title, style = MaterialTheme.typography.titleSmall)
                                Text(note.body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 6, overflow = TextOverflow.Ellipsis)
                            }
                            if (!saved && !item.saving) {
                                IconButton(onClick = { onDrop(note.id) }) {
                                    Icon(Icons.Rounded.Close, "Don't keep ${note.title}", Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = onDismiss) { Text(if (saved) "Hide" else "Not now") }
                    }
                }
            }
        }
    }
}

private fun TranscriptItem.Capture.Note.kindLabel(): String = when (kind) {
    "decision" -> "Decision"
    "howto" -> "How-to"
    "reference" -> "Reference"
    "idea" -> "Idea"
    else -> "Fact"
}

/**
 * The first row of the model sheet: auto-route. On, every message is judged first and easy
 * ones run on [quickLabel]; the model picked below stays the chat's main model.
 */
@Composable
fun AutoRouteRow(checked: Boolean, quickLabel: String?, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = if (checked) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier
                .clickable(role = Role.Switch, onClickLabel = "Auto-route") { onChange(!checked) }
                .heightIn(min = 64.dp)
                .padding(start = 16.dp, end = 12.dp, top = 8.dp, bottom = 8.dp)
                .semantics(mergeDescendants = true) { stateDescription = if (checked) "On" else "Off" },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.AltRoute, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text("Auto-route", style = MaterialTheme.typography.titleMedium)
                Text(
                    if (quickLabel != null) "Easy asks go to $quickLabel. Hard ones stay on the model below."
                    else "Easy asks go to a faster model. Hard ones stay on the model below.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(8.dp))
            // The whole row is the control; the switch only shows the state.
            Box { Switch(checked = checked, onCheckedChange = null) }
        }
    }
}
