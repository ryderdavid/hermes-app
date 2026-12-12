package com.ryderdavid.hermes.ui.improvements

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ryderdavid.hermes.data.selfbuild.Run
import com.ryderdavid.hermes.data.selfbuild.RunState
import com.ryderdavid.hermes.data.selfbuild.SelfBuildWire
import com.ryderdavid.hermes.data.update.InstallState
import com.ryderdavid.hermes.data.update.InstallStatus
import com.ryderdavid.hermes.ui.surfaces.rememberReducedMotion
import com.ryderdavid.hermes.ui.theme.LocalHermesColors
import com.ryderdavid.hermes.ui.util.LocalAppContainer

/** The colours a tone takes: the badge behind the glyph, and the headline. */
data class ToneColors(val container: Color, val onContainer: Color, val accent: Color)

@Composable
fun toneColors(tone: ChipTone): ToneColors {
    val scheme = MaterialTheme.colorScheme
    val extra = LocalHermesColors.current
    return when (tone) {
        ChipTone.Progress -> ToneColors(scheme.secondaryContainer, scheme.onSecondaryContainer, scheme.primary)
        ChipTone.Attention -> ToneColors(extra.warningContainer, extra.onWarningContainer, extra.warning)
        ChipTone.Ready -> ToneColors(scheme.primaryContainer, scheme.onPrimaryContainer, scheme.primary)
        ChipTone.Success -> ToneColors(extra.successContainer, extra.onSuccessContainer, extra.success)
        ChipTone.Error -> ToneColors(scheme.errorContainer, scheme.onErrorContainer, scheme.error)
        ChipTone.Quiet -> ToneColors(scheme.surfaceContainerHighest, scheme.onSurfaceVariant, scheme.onSurfaceVariant)
    }
}

fun glyphIcon(glyph: ChipGlyph): ImageVector = when (glyph) {
    ChipGlyph.Loading -> Icons.Rounded.SystemUpdate
    ChipGlyph.Question -> Icons.AutoMirrored.Rounded.HelpOutline
    ChipGlyph.Ready -> Icons.Rounded.SystemUpdate
    ChipGlyph.ReadyGateway -> Icons.Rounded.Dns
    ChipGlyph.OnMain -> Icons.Rounded.CheckCircle
    ChipGlyph.Failed -> Icons.Rounded.ErrorOutline
    ChipGlyph.Stopped -> Icons.Rounded.Block
    ChipGlyph.RolledBack -> Icons.AutoMirrored.Rounded.Undo
}

/** The run's chip model, kept current with what is installed and with any install in flight. */
@Composable
fun rememberChipModel(run: Run): ChipModel {
    val installer = LocalAppContainer.current.installer
    val states by installer.states.collectAsStateWithLifecycle()
    val installed by installer.installed.collectAsStateWithLifecycle()
    val release by installer.installedRelease.collectAsStateWithLifecycle()
    val self = LocalContext.current.packageName
    val build = run.build
    val install = build?.let { states[it.id] } ?: InstallState.Idle
    return remember(run, install, installed, release, self) {
        val marks = progressMarks(run, release)
        // A release this phone already has, or has passed, is installed: never offered again.
        val status = build?.takeIf { it.installable }?.let {
            if (marks?.done == true && it.channel == SelfBuildWire.CHANNEL_STABLE) InstallStatus.Installed else installer.status(it)
        }
        chipModel(run, status, install, self, marks)
    }
}

/** State changes cross-fade with the theme's springs, or switch at once when animations are off. */
@Composable
internal fun <T> effectSpec(): FiniteAnimationSpec<T> =
    if (rememberReducedMotion()) snap() else MaterialTheme.motionScheme.defaultEffectsSpec()

/** The glyph in its tonal circle; the expressive loading shape while Hermes is at work. */
@Composable
fun StateBadge(model: ChipModel, modifier: Modifier = Modifier, size: Int = 40) {
    val colors = toneColors(model.tone)
    val reduced = rememberReducedMotion()
    val spatial = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    Surface(color = colors.container, contentColor = colors.onContainer, shape = CircleShape, modifier = modifier.size(size.dp)) {
        AnimatedContent(
            model.glyph,
            transitionSpec = {
                if (reduced) fadeIn(snap()) togetherWith fadeOut(snap())
                else (scaleIn(spatial, initialScale = 0.6f) + fadeIn()) togetherWith (scaleOut(targetScale = 0.6f) + fadeOut())
            },
            contentAlignment = Alignment.Center,
            label = "state",
        ) { glyph ->
            Box(contentAlignment = Alignment.Center) {
                if (glyph == ChipGlyph.Loading) LoadingIndicator(Modifier.size((size * 0.8f).dp), color = colors.onContainer)
                else Icon(glyphIcon(glyph), null, Modifier.size((size * 0.55f).dp))
            }
        }
    }
}

/**
 * One run, wherever it shows: under the tagged message in a chat, on Home, on the Improvements
 * page. It updates in place as the run moves on, and its main action is always one tap.
 */
@Composable
fun ImprovementChip(run: Run, actions: ImprovementActions, modifier: Modifier = Modifier) {
    val model = rememberChipModel(run)
    val colors = toneColors(model.tone)
    val busyOp = actions.working[run.id]
    val asking = model.asks
    val fade = effectSpec<Float>()
    val reviewOnTop = model.primary != null && model.tonal != null && model.secondary?.action == ChipAction.Review
    Surface(
        onClick = { actions.review(run) },
        shape = MaterialTheme.shapes.extraLarge,
        color = if (asking) colors.container else MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = if (asking) colors.onContainer else MaterialTheme.colorScheme.onSurface,
        modifier = modifier.fillMaxWidth().semantics {
            contentDescription = listOfNotNull(model.headline, model.title, model.meta.takeIf { it.isNotBlank() }).joinToString(". ")
        },
    ) {
        Column(Modifier.animateContentSize(effectSpec()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StateBadge(if (asking) model.copy(tone = ChipTone.Quiet) else model)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    AnimatedContent(model.headline, transitionSpec = { fadeIn(fade) togetherWith fadeOut(fade) }, label = "headline") { headline ->
                        Text(
                            headline,
                            style = MaterialTheme.typography.labelLargeEmphasized,
                            color = if (asking) colors.onContainer else colors.accent,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        )
                    }
                    Text(model.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (model.meta.isNotBlank()) {
                        Text(
                            model.meta, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            color = if (asking) colors.onContainer.copy(alpha = 0.8f) else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                // With two buttons below there is no room for a third on a folded screen: Review sits up here.
                if (reviewOnTop) model.secondary?.let { button ->
                    TextButton(onClick = { actions.perform(run, button.action) }, modifier = Modifier.heightIn(min = 48.dp)) { Text(button.label, maxLines = 1) }
                }
            }
            AnimatedContent(model.detail, transitionSpec = { fadeIn(fade) togetherWith fadeOut(fade) }, label = "detail") { detail ->
                if (detail != null) {
                    Text(
                        detail,
                        style = if (asking) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.bodyMedium,
                        color = when {
                            asking -> colors.onContainer
                            model.tone == ChipTone.Error -> MaterialTheme.colorScheme.error
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        // A question is read whole; an error gets room; notes are a two-line taste of the sheet.
                        maxLines = if (asking) 6 else if (model.tone == ChipTone.Error) 3 else 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            // The three marks say what the test device saw; a card without them keeps the one line.
            val marks = rememberProgressMarks(run)?.takeIf { !asking && (run.state != RunState.Failed || run.promoteFailed) }
            val offered = run.build
            if (marks != null) ProgressMarksRow(run, marks)
            else if (model.deviceLine != null && offered != null) DeviceCheckCardLine(offered, model.deviceLine)
            AnimatedVisibility(model.progress != null || model.installBusy) {
                val progress = model.progress
                if (progress != null && !model.installBusy) LinearWavyProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                else LinearWavyProgressIndicator(Modifier.fillMaxWidth())
            }
            if (asking) QuestionAnswers(run, enabled = busyOp == null, onAnswer = { option, text -> actions.answer(run, option, text) })
            if (model.primary != null || model.tonal != null || (model.secondary != null && !reviewOnTop)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                    model.primary?.let { button ->
                        val working = busyOp != null && button.action == ChipAction.Retry
                        Button(
                            onClick = { actions.perform(run, button.action) },
                            enabled = busyOp == null,
                            shapes = ButtonDefaults.shapes(),
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            if (working) {
                                LoadingIndicator(Modifier.size(20.dp), color = MaterialTheme.colorScheme.onSurface)
                                Spacer(Modifier.width(8.dp))
                            }
                            Text(button.label, maxLines = 1)
                        }
                    }
                    model.tonal?.let { button ->
                        FilledTonalButton(
                            onClick = { actions.perform(run, button.action) },
                            enabled = busyOp == null,
                            shapes = ButtonDefaults.shapes(),
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) { Text(button.label, maxLines = 1) }
                    }
                    if (!reviewOnTop) model.secondary?.let { button ->
                        TextButton(onClick = { actions.perform(run, button.action) }, modifier = Modifier.heightIn(min = 48.dp)) { Text(button.label, maxLines = 1) }
                    }
                }
            }
        }
    }
}

/** A question's options as buttons; a question without options takes a typed answer. */
@Composable
fun QuestionAnswers(run: Run, enabled: Boolean, onAnswer: (optionId: String?, text: String?) -> Unit) {
    val options = run.question?.options.orEmpty().filter { it.id.isNotBlank() && it.label.isNotBlank() }
    if (options.isNotEmpty()) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            options.forEach { option ->
                FilledTonalButton(
                    onClick = { onAnswer(option.id, null) },
                    enabled = enabled,
                    shapes = ButtonDefaults.shapes(),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    ),
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text(option.label, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
        }
    } else {
        var text by rememberSaveable(run.id) { mutableStateOf("") }
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                text, { text = it },
                placeholder = { Text("Your answer") },
                shape = MaterialTheme.shapes.large,
                maxLines = 3,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            Button(onClick = { onAnswer(null, text.trim()) }, enabled = enabled && text.isNotBlank(), modifier = Modifier.heightIn(min = 48.dp)) {
                Icon(Icons.AutoMirrored.Rounded.Send, "Send the answer")
            }
        }
    }
}

/**
 * A tagged message whose run the gateway has not reported yet. It stands in for the run's chip
 * from the moment of sending ("Filing"), so the message never sits there bare. With [missed],
 * the wait is over without a run: it says so and offers to send the message again.
 */
@Composable
fun PendingImprovementChip(modifier: Modifier = Modifier, missed: Boolean = false, onSendAgain: () -> Unit = {}) {
    val fade = effectSpec<Float>()
    val model = ChipModel(
        headline = if (missed) "Hermes did not pick this up" else "Filing",
        title = "", meta = "", detail = null,
        tone = if (missed) ChipTone.Quiet else ChipTone.Progress,
        glyph = if (missed) ChipGlyph.Stopped else ChipGlyph.Loading,
        primary = null, secondary = null,
    )
    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
    ) {
        Column(Modifier.animateContentSize(effectSpec()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StateBadge(model)
                Spacer(Modifier.width(12.dp))
                AnimatedContent(missed, transitionSpec = { fadeIn(fade) togetherWith fadeOut(fade) }, label = "pending") { gone ->
                    Column {
                        Text(
                            if (gone) "Hermes did not pick this up" else "Filing",
                            style = MaterialTheme.typography.labelLargeEmphasized,
                            color = if (gone) MaterialTheme.colorScheme.onSurface else toneColors(ChipTone.Progress).accent,
                        )
                        Text(
                            if (gone) "No issue was filed for this message." else "Sending this to Hermes",
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            if (missed) {
                Button(onClick = onSendAgain, shapes = ButtonDefaults.shapes(), modifier = Modifier.heightIn(min = 48.dp)) { Text("Send again") }
            }
        }
    }
}
