package com.ryderdavid.hermes.ui.chat

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.HelpOutline
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.ryderdavid.hermes.core.model.PendingRequest
import com.ryderdavid.hermes.core.model.TranscriptItem
import com.ryderdavid.hermes.core.model.friendlyToolName
import com.ryderdavid.hermes.data.chat.RequestAnswer
import com.ryderdavid.hermes.ui.theme.LocalHermesColors

/** A request from the agent. Nothing is answered without an explicit tap. */
@Composable
fun RequestCard(
    item: TranscriptItem.Request,
    enabled: Boolean,
    onAnswer: (RequestAnswer, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    // A tap that answers the agent is felt: firm for a yes, a refusal for Deny.
    val haptics = com.ryderdavid.hermes.ui.util.LocalHaptics.current
    val answerNow = onAnswer
    @Suppress("NAME_SHADOWING")
    val onAnswer: (RequestAnswer, String) -> Unit = { answer, label ->
        if ((answer as? RequestAnswer.Approval)?.choice == "deny") haptics.reject() else haptics.confirm()
        answerNow(answer, label)
    }
    val answered = item.answered
    val (icon, title) = when (item.request) {
        is PendingRequest.Approval -> Icons.Rounded.Shield to "Approve this command?"
        is PendingRequest.Clarify -> Icons.Rounded.HelpOutline to "Hermes has a question"
        is PendingRequest.Secret -> Icons.Rounded.Key to if ((item.request as PendingRequest.Secret).isSudo) "Sudo password" else "Secret needed"
        is PendingRequest.Scope -> Icons.Rounded.FolderOpen to
            if ((item.request as PendingRequest.Scope).crossProject) "Cross-project access request" else "Project access request"
    }
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(
            containerColor = if (answered == null) LocalHermesColors.current.warningContainer else MaterialTheme.colorScheme.surfaceContainer,
            contentColor = if (answered == null) LocalHermesColors.current.onWarningContainer else MaterialTheme.colorScheme.onSurface,
        ),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Header(icon, title)
            // Once answered, the card keeps only what was asked; the controls go.
            if (answered == null) {
                when (val r = item.request) {
                    is PendingRequest.Approval -> ApprovalBody(r, enabled, onAnswer)
                    is PendingRequest.Clarify -> ClarifyBody(r, enabled, onAnswer)
                    is PendingRequest.Secret -> SecretBody(r, enabled, onAnswer)
                    is PendingRequest.Scope -> ScopeBody(r, enabled, onAnswer)
                }
            } else {
                when (val r = item.request) {
                    is PendingRequest.Approval -> CommandBlock(r.command)
                    is PendingRequest.Clarify -> r.questions.forEach { Text(it.text, style = MaterialTheme.typography.bodyMedium) }
                    is PendingRequest.Secret -> Text(r.prompt, style = MaterialTheme.typography.bodyMedium)
                    is PendingRequest.Scope -> (r.targetPath ?: r.destinationRoot)?.let { CommandBlock(it) }
                }
            }
            // Composed only when it has something to say: an empty slot would still take the column's spacing.
            if (answered != null || !enabled) AnimatedContent(answered, label = "answered") { a ->
                if (a != null) {
                    Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = MaterialTheme.shapes.medium) {
                        Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            val negative = a in setOf("Denied", "Declined", "Skipped", "Handled elsewhere")
                            Icon(
                                if (negative) Icons.Rounded.Block else Icons.Rounded.Check,
                                null,
                                Modifier.size(16.dp),
                                tint = if (negative) MaterialTheme.colorScheme.onSurfaceVariant else LocalHermesColors.current.success,
                            )
                            Spacer(Modifier.size(6.dp))
                            Text(a, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                } else if (!enabled) {
                    Text(
                        "Answer this from the desktop: this connection has no desktop gateway.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
    }
}

@Composable
private fun Header(icon: ImageVector, title: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null)
        Spacer(Modifier.size(10.dp))
        Text(title, style = MaterialTheme.typography.titleMediumEmphasized)
    }
}

@Composable
private fun CommandBlock(command: String) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerLowest, shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth()) {
        Text(
            command,
            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.horizontalScroll(rememberScrollState()).padding(14.dp),
        )
    }
}

@Composable
private fun ApprovalBody(r: PendingRequest.Approval, enabled: Boolean, onAnswer: (RequestAnswer, String) -> Unit) {
    r.description?.takeIf { it != r.command }?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
    CommandBlock(r.command)
    val full = !r.cardOnly
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = { onAnswer(RequestAnswer.Approval("deny"), "Denied") }, enabled = enabled,
                modifier = Modifier.weight(1f), shapes = ButtonDefaults.shapes(),
            ) { Text("Deny") }
            Button(
                onClick = { onAnswer(RequestAnswer.Approval("once"), "Approved once") }, enabled = enabled,
                modifier = Modifier.weight(1f), shapes = ButtonDefaults.shapes(),
            ) { Text("Approve once") }
        }
        if (full) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(
                    onClick = { onAnswer(RequestAnswer.Approval("session"), "Approved for this session") }, enabled = enabled,
                    modifier = Modifier.weight(1f), shapes = ButtonDefaults.shapes(),
                ) { Text("This session") }
                if (r.allowPermanent) {
                    FilledTonalButton(
                        onClick = { onAnswer(RequestAnswer.Approval("always"), "Always allowed") }, enabled = enabled,
                        modifier = Modifier.weight(1f), shapes = ButtonDefaults.shapes(),
                    ) { Text("Always") }
                }
            }
        }
    }
}

@Composable
private fun ClarifyBody(r: PendingRequest.Clarify, enabled: Boolean, onAnswer: (RequestAnswer, String) -> Unit) {
    val answers = remember { mutableStateMapOf<String, String>() }
    r.questions.forEach { q ->
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(q.text, style = MaterialTheme.typography.bodyLarge)
            if (q.choices.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    q.choices.forEach { choice ->
                        val current = answers[q.id].orEmpty()
                        val selected = if (q.multiSelect) choice in current.split(", ") else current == choice
                        FilterChip(
                            selected = selected,
                            enabled = enabled,
                            onClick = {
                                answers[q.id] = if (q.multiSelect) {
                                    val set = current.split(", ").filter { it.isNotBlank() }.toMutableSet()
                                    if (!set.add(choice)) set.remove(choice)
                                    set.joinToString(", ")
                                } else choice
                            },
                            label = { Text(choice + if (choice == q.recommended) " · suggested" else "") },
                        )
                    }
                }
            }
            var other by rememberSaveable(q.id) { mutableStateOf("") }
            OutlinedTextField(
                value = other,
                onValueChange = { other = it; answers[q.id] = it },
                enabled = enabled,
                label = { Text(if (q.choices.isEmpty()) "Your answer" else "Or type an answer") },
                shape = MaterialTheme.shapes.large,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        TextButton(onClick = { onAnswer(RequestAnswer.Clarify(r.questions.associate { it.id to "" }), "Skipped") }, enabled = enabled) { Text("Skip") }
        Spacer(Modifier.weight(1f))
        Button(
            onClick = {
                val chosen = r.questions.associate { it.id to answers[it.id].orEmpty().trim() }
                // One question: show what was chosen, so the transcript reads back the decision.
                val label = chosen.values.singleOrNull()?.let { "Answered · ${it.take(40)}" } ?: "Answered"
                onAnswer(RequestAnswer.Clarify(chosen), label)
            },
            enabled = enabled && r.questions.all { !answers[it.id].isNullOrBlank() },
            shapes = ButtonDefaults.shapes(),
        ) { Text("Send answer") }
    }
}

@Composable
private fun SecretBody(r: PendingRequest.Secret, enabled: Boolean, onAnswer: (RequestAnswer, String) -> Unit) {
    var value by remember { mutableStateOf("") }
    Text(r.prompt + (r.envVar?.let { " ($it)" } ?: ""), style = MaterialTheme.typography.bodyMedium)
    OutlinedTextField(
        value = value,
        onValueChange = { value = it },
        enabled = enabled,
        singleLine = true,
        label = { Text(if (r.isSudo) "Password" else "Value") },
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth(),
    )
    Text("Sent once to your gateway and not kept on this phone.", style = MaterialTheme.typography.bodySmall)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        TextButton(onClick = { onAnswer(RequestAnswer.Secret(null), "Declined") }, enabled = enabled) { Text("Decline") }
        Spacer(Modifier.weight(1f))
        Button(
            onClick = { onAnswer(RequestAnswer.Secret(value), "Sent"); value = "" },
            enabled = enabled && value.isNotEmpty(),
            shapes = ButtonDefaults.shapes(),
        ) { Text("Send") }
    }
}

@Composable
private fun ScopeDetail(label: String, value: String) {
    Row(verticalAlignment = Alignment.Top) {
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            color = LocalHermesColors.current.onWarningContainer.copy(alpha = 0.75f),
            modifier = Modifier.weight(0.38f),
        )
        Text(value, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(0.62f))
    }
}

/**
 * The gateway's `scope_decision`: the agent wants a folder outside this chat's project. Only the
 * choices the gateway offers are shown; binding or switching moves the whole chat to that project.
 */
@Composable
private fun ScopeBody(r: PendingRequest.Scope, enabled: Boolean, onAnswer: (RequestAnswer, String) -> Unit) {
    r.effectSummary?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
    (r.targetPath ?: r.destinationRoot)?.let { CommandBlock(it) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        ScopeDetail("Current scope", r.currentLabel)
        ScopeDetail("Destination", r.destinationLabel)
        ScopeDetail("Actor", if (r.subagentId != null || r.subagentGoal != null) "Worker${r.subagentId?.let { " ($it)" }.orEmpty()}" else "Main chat agent")
        r.subagentGoal?.let { ScopeDetail("Worker goal", it) }
        r.operation?.let { op ->
            ScopeDetail("Operation", friendlyToolName(op) + r.accessMode?.let { " · $it" }.orEmpty())
        }
    }
    val chosen = r.destinationProjectId
    val allowed = r.allowedDecisions
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if ("deny" in allowed) {
                OutlinedButton(
                    onClick = { onAnswer(RequestAnswer.Scope("deny", null), "Denied") }, enabled = enabled,
                    modifier = Modifier.weight(1f), shapes = ButtonDefaults.shapes(),
                ) { Text("Deny") }
            }
            if ("allow_once" in allowed) {
                Button(
                    onClick = { onAnswer(RequestAnswer.Scope("allow_once", null), "Allowed once") }, enabled = enabled,
                    modifier = Modifier.weight(1f), shapes = ButtonDefaults.shapes(),
                ) { Text("Allow once") }
            }
        }
        if ("bind" in allowed) {
            FilledTonalButton(
                onClick = { onAnswer(RequestAnswer.Scope("bind", chosen), "Bound to ${r.destinationLabel}") }, enabled = enabled,
                modifier = Modifier.fillMaxWidth(), shapes = ButtonDefaults.shapes(),
            ) { Text("Bind chat to ${r.destinationLabel}") }
        }
        if ("switch" in allowed) {
            FilledTonalButton(
                onClick = { onAnswer(RequestAnswer.Scope("switch", chosen), "Switched to ${r.destinationLabel}") }, enabled = enabled,
                modifier = Modifier.fillMaxWidth(), shapes = ButtonDefaults.shapes(),
            ) { Text("Switch chat to ${r.destinationLabel}") }
        }
    }
}
