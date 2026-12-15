package com.ryderdavid.hermes.ui.chat

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.QuestionMark
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ryderdavid.hermes.core.model.PendingRequest
import com.ryderdavid.hermes.core.model.TranscriptItem
import com.ryderdavid.hermes.core.model.friendlyToolName
import com.ryderdavid.hermes.data.chat.RequestAnswer
import com.ryderdavid.hermes.ui.components.HermesTextField
import com.ryderdavid.hermes.ui.components.reducedMotion
import com.ryderdavid.hermes.ui.theme.LocalHermesColors

/** Answer labels that read as "no": the answered mark shows a block icon for these. */
private val NegativeAnswers = setOf("Denied", "Declined", "Skipped", "Handled elsewhere")

/**
 * A request from the agent. Nothing is answered without an explicit tap.
 *
 * The card sits on the neutral card surface like every other card; only the header mark is amber
 * while it waits (spec: request-card-restyle). On Home, [context] names the chat that asks and a tap
 * on the header runs [onOpenContext]; in the chat itself both are null.
 */
@Composable
fun RequestCard(
    item: TranscriptItem.Request,
    enabled: Boolean,
    onAnswer: (RequestAnswer, String) -> Unit,
    modifier: Modifier = Modifier,
    context: String? = null,
    onOpenContext: (() -> Unit)? = null,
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
        is PendingRequest.Clarify -> Icons.Rounded.QuestionMark to "Hermes has a question"
        is PendingRequest.Secret -> Icons.Rounded.Key to if ((item.request as PendingRequest.Secret).isSudo) "Sudo password" else "Secret needed"
        is PendingRequest.Scope -> Icons.Rounded.FolderOpen to
            if ((item.request as PendingRequest.Scope).crossProject) "Cross-project access request" else "Project access request"
    }
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ),
    ) {
        // 8dp inset: the 20dp option list inside the 28dp card stays concentric (28 - 8).
        Column(Modifier.padding(8.dp)) {
            Header(icon, title, context, onOpenContext, answered = answered?.let { it in NegativeAnswers })
            Column(
                Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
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
                        is PendingRequest.Clarify -> r.questions.forEach { BodyText(it.text, MaterialTheme.typography.bodyMedium) }
                        is PendingRequest.Secret -> BodyText(r.prompt, MaterialTheme.typography.bodyMedium)
                        is PendingRequest.Scope -> (r.targetPath ?: r.destinationRoot)?.let { CommandBlock(it) }
                    }
                }
                // Composed only when it has something to say: an empty slot would still take the column's spacing.
                if (answered != null || !enabled) AnimatedContent(answered, label = "answered", modifier = Modifier.padding(horizontal = 12.dp)) { a ->
                    if (a != null) {
                        Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = MaterialTheme.shapes.medium) {
                            Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                val negative = a in NegativeAnswers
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
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

/** Body text lines up with the header title: 8dp card inset + 12dp here = 20dp from the card edge. */
@Composable
private fun BodyText(text: String, style: androidx.compose.ui.text.TextStyle, modifier: Modifier = Modifier) {
    Text(text, style = style, modifier = modifier.padding(horizontal = 12.dp))
}

/**
 * The card's header: a 40dp mark (solid amber while waiting, with the same ink as ChatMark's
 * needs-attention state; neutral with a check or block once answered), the title, and on Home the
 * chat's name with a chevron. [answered] is null while waiting, else whether the answer was a no.
 */
@Composable
private fun Header(icon: ImageVector, title: String, context: String?, onOpen: (() -> Unit)?, answered: Boolean?) {
    val scheme = MaterialTheme.colorScheme
    val (fill, ink) = if (answered == null) {
        LocalHermesColors.current.warning to if (scheme.surface.luminance() >= 0.5f) Color.White else Color(0xFF2A1800)
    } else {
        scheme.surfaceContainerHighest to scheme.onSurfaceVariant
    }
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .then(if (onOpen != null) Modifier.clickable(onClickLabel = "Open the chat", role = Role.Button, onClick = onOpen) else Modifier)
            .heightIn(min = 56.dp)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(color = fill, contentColor = ink, shape = CircleShape, modifier = Modifier.size(40.dp)) {
            Box(contentAlignment = Alignment.Center) {
                val markIcon = when (answered) {
                    null -> icon
                    true -> Icons.Rounded.Block
                    false -> Icons.Rounded.Check
                }
                Icon(markIcon, null, Modifier.size(22.dp))
            }
        }
        Spacer(Modifier.size(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMediumEmphasized, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (context != null) {
                Text(
                    context,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (onOpen != null) {
            Spacer(Modifier.size(8.dp))
            Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, Modifier.size(20.dp), tint = scheme.onSurfaceVariant)
        }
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
    r.description?.takeIf { it != r.command }?.let { BodyText(it, MaterialTheme.typography.bodyMedium) }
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

/**
 * The text sent for one question. Single select: the typed text when "Something else" is active,
 * else the chosen choice. Multi select: the chosen choices in the question's own order, then any
 * typed text, joined with ", " as the gateway has always received them.
 */
internal fun clarifyAnswer(
    q: PendingRequest.Clarify.Question,
    chosen: Set<String>,
    other: String,
    otherActive: Boolean,
): String {
    val typed = other.trim().takeIf { otherActive && it.isNotEmpty() }
    return if (q.multiSelect) {
        (q.choices.filter { it in chosen } + listOfNotNull(typed)).joinToString(", ")
    } else {
        typed ?: if (otherActive) "" else q.choices.firstOrNull { it in chosen }.orEmpty()
    }
}

@Composable
private fun ClarifyBody(r: PendingRequest.Clarify, enabled: Boolean, onAnswer: (RequestAnswer, String) -> Unit) {
    val chosen = remember { mutableStateMapOf<String, Set<String>>() }
    val other = remember { mutableStateMapOf<String, String>() }
    val otherActive = remember { mutableStateMapOf<String, Boolean>() }
    fun answerFor(q: PendingRequest.Clarify.Question) =
        clarifyAnswer(q, chosen[q.id].orEmpty(), other[q.id].orEmpty(), otherActive[q.id] ?: q.choices.isEmpty())
    r.questions.forEach { q ->
        BodyText(q.text, MaterialTheme.typography.bodyLarge)
        // M3 Expressive connected list: 20dp outer / 4dp inner corners, 3dp gaps (deviation from
        // ListGroup's 2dp, see design.md). The free-text row is always the last segment.
        val count = q.choices.size + 1
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            q.choices.forEachIndexed { i, choice ->
                val selected = choice in chosen[q.id].orEmpty() && (q.multiSelect || otherActive[q.id] != true)
                OptionRow(index = i, count = count, selected = selected) { rowShape ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(rowShape)
                            .then(
                                if (q.multiSelect) {
                                    Modifier.toggleable(selected, enabled = enabled, role = Role.Checkbox) {
                                        chosen[q.id] = chosen[q.id].orEmpty().let { set -> if (choice in set) set - choice else set + choice }
                                    }
                                } else {
                                    Modifier.selectable(selected, enabled = enabled, role = Role.RadioButton) {
                                        chosen[q.id] = setOf(choice)
                                        otherActive[q.id] = false
                                    }
                                },
                            )
                            .heightIn(min = 56.dp)
                            // A radio with no onClick draws 24dp wide (20dp + 2dp padding each side), so a
                            // 12dp start puts its centre at 24dp, level with the free-text row's radio,
                            // which keeps its 48dp touch box from x = 0; 12dp after it puts the text at
                            // 48dp, where that row's field starts.
                            .padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (q.multiSelect) Checkbox(selected, onCheckedChange = null, enabled = enabled)
                        else RadioButton(selected, onClick = null, enabled = enabled)
                        Spacer(Modifier.size(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(choice, style = MaterialTheme.typography.bodyMedium)
                            if (choice == q.recommended) {
                                Spacer(Modifier.size(4.dp))
                                Surface(
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                    shape = CircleShape,
                                ) {
                                    Text("Suggested", style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp))
                                }
                            }
                        }
                    }
                }
            }
            val active = otherActive[q.id] ?: q.choices.isEmpty()
            val typed = other[q.id].orEmpty()
            OptionRow(index = count - 1, count = count, selected = q.choices.isNotEmpty() && active && typed.isNotBlank()) {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(end = 12.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    when {
                        q.choices.isEmpty() -> Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.Edit, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        q.multiSelect -> Checkbox(active && typed.isNotBlank(), onCheckedChange = { otherActive[q.id] = it }, enabled = enabled)
                        else -> RadioButton(active, onClick = { otherActive[q.id] = true }, enabled = enabled)
                    }
                    val ink = LocalContentColor.current
                    BasicTextField(
                        value = typed,
                        onValueChange = {
                            other[q.id] = it
                            if (it.isNotBlank()) otherActive[q.id] = true
                        },
                        enabled = enabled,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(color = ink),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        modifier = Modifier.weight(1f),
                        decorationBox = { field ->
                            Box {
                                if (typed.isEmpty()) {
                                    Text(
                                        if (q.choices.isEmpty()) "Your answer" else "Something else…",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                field()
                            }
                        },
                    )
                }
            }
        }
    }
    Row(
        Modifier.fillMaxWidth().padding(start = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TextButton(onClick = { onAnswer(RequestAnswer.Clarify(r.questions.associate { it.id to "" }), "Skipped") }, enabled = enabled) { Text("Skip") }
        Spacer(Modifier.weight(1f))
        Button(
            onClick = {
                val answers = r.questions.associate { it.id to answerFor(it) }
                // One question: show what was chosen, so the transcript reads back the decision.
                val label = answers.values.singleOrNull()?.let { "Answered · ${it.take(40)}" } ?: "Answered"
                onAnswer(RequestAnswer.Clarify(answers), label)
            },
            enabled = enabled && r.questions.all { answerFor(it).isNotBlank() },
            shapes = ButtonDefaults.shapes(),
        ) { Text("Send answer") }
    }
}

/**
 * One segment of the option list. A selected row rounds fully and takes secondaryContainer; the
 * corners move on the spatial spring and the colour on the effects spring (snap under reduced motion).
 */
@Composable
private fun OptionRow(index: Int, count: Int, selected: Boolean, content: @Composable (RoundedCornerShape) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val still = reducedMotion()
    val outer = 20.dp
    val inner = 4.dp
    val top by animateDpAsState(
        if (selected || index == 0) outer else inner,
        if (still) snap() else MaterialTheme.motionScheme.defaultSpatialSpec<Dp>(),
        label = "top",
    )
    val bottom by animateDpAsState(
        if (selected || index == count - 1) outer else inner,
        if (still) snap() else MaterialTheme.motionScheme.defaultSpatialSpec<Dp>(),
        label = "bottom",
    )
    // Rows lift off the card: white in light mode, one step up in dark (the app's floating-chrome rule).
    val rest = if (scheme.surface.luminance() >= 0.5f) scheme.surfaceContainerLowest else scheme.surfaceContainerHigh
    val fill by animateColorAsState(
        if (selected) scheme.secondaryContainer else rest,
        if (still) snap() else MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "fill",
    )
    val shape = RoundedCornerShape(top, top, bottom, bottom)
    Surface(
        color = fill,
        contentColor = if (selected) scheme.onSecondaryContainer else scheme.onSurface,
        shape = shape,
        modifier = Modifier.fillMaxWidth(),
    ) { content(shape) }
}

@Composable
private fun SecretBody(r: PendingRequest.Secret, enabled: Boolean, onAnswer: (RequestAnswer, String) -> Unit) {
    var value by remember { mutableStateOf("") }
    BodyText(r.prompt + (r.envVar?.let { " ($it)" } ?: ""), MaterialTheme.typography.bodyMedium)
    HermesTextField(
        value = value,
        onValueChange = { value = it },
        enabled = enabled,
        singleLine = true,
        label = { Text(if (r.isSudo) "Password" else "Value") },
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        modifier = Modifier.fillMaxWidth(),
    )
    BodyText("Sent once to your gateway and not kept on this phone.", MaterialTheme.typography.bodySmall)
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
            color = MaterialTheme.colorScheme.onSurfaceVariant,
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
    r.effectSummary?.let { BodyText(it, MaterialTheme.typography.bodyMedium) }
    (r.targetPath ?: r.destinationRoot)?.let { CommandBlock(it) }
    Column(Modifier.padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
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
