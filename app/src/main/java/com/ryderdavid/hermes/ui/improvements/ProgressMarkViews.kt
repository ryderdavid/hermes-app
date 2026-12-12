package com.ryderdavid.hermes.ui.improvements

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.QuestionMark
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ryderdavid.hermes.data.selfbuild.Build
import com.ryderdavid.hermes.data.selfbuild.EpicBead
import com.ryderdavid.hermes.data.selfbuild.ProgressDevice
import com.ryderdavid.hermes.data.selfbuild.Run
import com.ryderdavid.hermes.data.selfbuild.SelfBuildWire
import com.ryderdavid.hermes.data.update.InstallState
import com.ryderdavid.hermes.ui.components.reducedMotion
import com.ryderdavid.hermes.ui.theme.LocalHermesColors
import com.ryderdavid.hermes.ui.util.LocalAppContainer
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.sin

/** The run's three marks, kept current with the release app installed on this phone. */
@Composable
fun rememberProgressMarks(run: Run): ProgressMarks? {
    val installed by LocalAppContainer.current.installer.installedRelease.collectAsStateWithLifecycle()
    return remember(run, installed) { progressMarks(run, installed) }
}

/** Size of a mark on a run card; the track is drawn through the middle of this band. */
private val CardMarkSize = 44.dp

/** Space left clear around each mark where the track meets it (Expressive gapped track). */
private val TrackGap = 4.dp

/**
 * One mark: a tonal container in the Material shape for its [state] ([MarkState.shape]), holding
 * a glyph. A mark that turns done while on screen springs in and draws its check; reduced motion
 * shows every state still and finished. Decorative: callers give the semantics.
 */
@Composable
internal fun MarkNode(state: MarkState, number: Int, size: Dp, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val extra = LocalHermesColors.current
    val still = reducedMotion()
    val pop = remember { Animatable(1f) }
    val draw = remember { Animatable(1f) }
    var seen by remember { mutableStateOf<MarkState?>(null) }
    LaunchedEffect(state) {
        if (!still && justCompleted(seen, state)) {
            pop.snapTo(0f)
            draw.snapTo(0f)
            launch { pop.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMediumLow)) }
            delay(180)
            draw.animateTo(1f, tween(360))
        }
        seen = state
    }
    val glyph = size * 0.5f
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        when (state.shape) {
            MarkShape.Cookie -> {
                Box(
                    Modifier.fillMaxSize()
                        .graphicsLayer {
                            val p = pop.value
                            scaleX = 0.55f + 0.45f * p
                            scaleY = 0.55f + 0.45f * p
                            rotationZ = -40f * (1f - p)
                        }
                        .background(extra.successContainer, MaterialShapes.Cookie9Sided.toShape()),
                )
                val ink = extra.onSuccessContainer
                Canvas(Modifier.size(glyph)) { drawCheck(ink, draw.value) }
            }
            MarkShape.Burst -> {
                Box(Modifier.fillMaxSize().background(scheme.errorContainer, MaterialShapes.SoftBurst.toShape()))
                Icon(Icons.Rounded.Close, null, Modifier.size(glyph), tint = scheme.onErrorContainer)
            }
            MarkShape.Diamond -> {
                Box(Modifier.fillMaxSize().background(extra.warningContainer, MaterialShapes.Diamond.toShape()))
                Icon(Icons.Rounded.Remove, null, Modifier.size(glyph), tint = extra.onWarningContainer)
            }
            MarkShape.Ring -> {
                val ring = scheme.outlineVariant
                Canvas(Modifier.fillMaxSize()) {
                    drawCircle(ring, radius = this.size.minDimension * 0.39f, style = Stroke(2.5.dp.toPx()))
                }
                Text(
                    "$number",
                    style = if (size >= 40.dp) MaterialTheme.typography.labelLarge else MaterialTheme.typography.labelMedium,
                    color = scheme.onSurfaceVariant,
                )
            }
            MarkShape.DashedRing -> {
                val ring = scheme.onSurfaceVariant
                Canvas(Modifier.fillMaxSize()) {
                    val dash = 4.dp.toPx()
                    drawCircle(
                        ring, radius = this.size.minDimension * 0.39f,
                        style = Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(dash, dash))),
                    )
                }
                Icon(Icons.Rounded.QuestionMark, null, Modifier.size(size * 0.42f), tint = ring)
            }
            MarkShape.Loading -> {
                if (still) {
                    // The loading mark held still: a primary shape in its container.
                    Box(Modifier.fillMaxSize().background(scheme.primaryContainer, CircleShape), contentAlignment = Alignment.Center) {
                        Box(Modifier.size(size * 0.6f).background(scheme.primary, MaterialShapes.Cookie4Sided.toShape()))
                    }
                } else {
                    ContainedLoadingIndicator(
                        Modifier.fillMaxSize(),
                        containerColor = scheme.primaryContainer,
                        indicatorColor = scheme.primary,
                    )
                }
            }
        }
    }
}

/** A rounded check drawn on a 24-unit grid, [progress] of its length (0 to 1). */
private fun DrawScope.drawCheck(color: Color, progress: Float) {
    val u = size.minDimension / 24f
    val full = Path().apply {
        moveTo(5.5f * u, 12.5f * u)
        lineTo(9.7f * u, 16.7f * u)
        lineTo(18.5f * u, 8f * u)
    }
    val path = if (progress >= 1f) full else Path().also { out ->
        val measure = PathMeasure().apply { setPath(full, false) }
        measure.getSegment(0f, measure.length * progress.coerceIn(0f, 1f), out, true)
    }
    drawPath(path, color, style = Stroke(width = 2.6f * u, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

/**
 * The build whose screenshot belongs to the test device mark, or null: the mark may show the dev
 * build's result after a promote, and that build is no longer the run's.
 */
private fun screenshotBuild(run: Run): Build? {
    val build = run.build ?: return null
    val from = run.marksSource.device?.from ?: return null
    val shown = if (build.channel == SelfBuildWire.CHANNEL_STABLE) ProgressDevice.FROM_RELEASE else ProgressDevice.FROM_DEV
    return build.takeIf { from == shown && it.deviceCheck?.hasScreenshot == true && it.id.isNotBlank() }
}

/**
 * The three marks side by side on a run's card, joined by one gapped track, each with its name and
 * a few words under it. TalkBack reads each as one sentence. The test device mark opens the
 * device's screenshot when there is one, and carries an image badge to say so.
 */
@Composable
internal fun ProgressMarksRow(run: Run, marks: ProgressMarks, modifier: Modifier = Modifier) {
    val shot = screenshotBuild(run)
    var showing by remember(run.id) { mutableStateOf(false) }
    val segments = remember(marks) { trackSegments(marks) }
    val scheme = MaterialTheme.colorScheme
    val plain = scheme.outlineVariant
    val done = LocalHermesColors.current.success
    val moving = scheme.primary
    val animate = !reducedMotion() && TrackSegment.Moving in segments
    val phase = if (animate) {
        rememberInfiniteTransition(label = "track").animateFloat(
            0f, 1f, infiniteRepeatable(tween(1000, easing = LinearEasing)), label = "wave",
        )
    } else null
    val spacing = 4.dp
    Row(
        modifier.fillMaxWidth().drawBehind {
            val gap = spacing.toPx()
            val col = (size.width - 2 * gap) / 3f
            val y = CardMarkSize.toPx() / 2f
            val clear = CardMarkSize.toPx() / 2f + TrackGap.toPx()
            segments.forEachIndexed { i, segment ->
                val start = i * (col + gap) + col / 2f + clear
                val end = (i + 1) * (col + gap) + col / 2f - clear
                if (end - start <= 0f) return@forEachIndexed
                when (segment) {
                    TrackSegment.Moving -> drawWave(moving, start, end, y, phase?.value ?: 0f)
                    else -> drawLine(
                        if (segment == TrackSegment.Done) done else plain,
                        Offset(start, y), Offset(end, y), strokeWidth = 4.dp.toPx(), cap = StrokeCap.Round,
                    )
                }
            }
        },
        horizontalArrangement = Arrangement.spacedBy(spacing),
    ) {
        marks.all.forEachIndexed { index, mark ->
            val tappable = index == 0 && shot != null
            val tap = if (tappable) Modifier
                .clip(MaterialTheme.shapes.medium)
                .clickable(onClickLabel = "See the screenshot", role = Role.Button) { showing = true }
            else Modifier
            MarkColumn(mark, index + 1, badge = tappable, modifier = Modifier.weight(1f).then(tap))
        }
    }
    if (showing && shot != null) DeviceScreenshotDialog(shot) { showing = false }
}

/** The track's moving segment: a primary wave travelling toward the mark under way. */
private fun DrawScope.drawWave(color: Color, start: Float, end: Float, y: Float, phase: Float) {
    val wavelength = 10.dp.toPx()
    val amplitude = 2.5.dp.toPx()
    val step = 1.dp.toPx()
    val path = Path()
    var x = start
    while (x <= end) {
        val py = y + amplitude * sin(((x - start) / wavelength - phase) * 2 * PI).toFloat()
        if (x == start) path.moveTo(x, py) else path.lineTo(x, py)
        x += step
    }
    drawPath(path, color, style = Stroke(3.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
}

@Composable
private fun MarkColumn(mark: Mark, number: Int, badge: Boolean, modifier: Modifier = Modifier) {
    Column(
        modifier.heightIn(min = 48.dp).padding(bottom = 4.dp).clearAndSetSemantics { contentDescription = mark.sentence },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Box {
            MarkNode(mark.state, number, CardMarkSize)
            if (badge) ScreenshotBadge(Modifier.align(Alignment.BottomEnd).offset(x = 6.dp, y = 2.dp))
        }
        Text(
            mark.label, style = MaterialTheme.typography.labelMediumEmphasized, textAlign = TextAlign.Center,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp),
        )
        Text(
            mark.text, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center,
            color = if (mark.state == MarkState.Failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 3, overflow = TextOverflow.Ellipsis,
        )
    }
}

/** The image badge on a mark that opens a screenshot, ringed in the card's colour. */
@Composable
private fun ScreenshotBadge(modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Box(modifier.size(20.dp).background(scheme.surfaceContainerHigh, CircleShape), contentAlignment = Alignment.Center) {
        Box(Modifier.size(16.dp).background(scheme.primaryContainer, CircleShape), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Image, null, Modifier.size(11.dp), tint = scheme.onPrimaryContainer)
        }
    }
}

/** The three marks in full, one under the other, for the improvement's own page. */
@Composable
internal fun ProgressMarksList(marks: ProgressMarks, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        marks.all.forEachIndexed { index, mark ->
            Row(Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = mark.sentence }, verticalAlignment = Alignment.Top) {
                MarkNode(mark.state, index + 1, 32.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.padding(top = 4.dp)) {
                    Text(mark.label, style = MaterialTheme.typography.labelLargeEmphasized)
                    Text(mark.detail.trim().trimEnd('.') + ".", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

/**
 * The beads of an epic run, in the layout of [ProgressMarksList]. Left-out beads come last.
 * The whole row of a bead that waits for an answer is a button that opens the chat the epic run
 * was started in ([onOpenChat]; null when the run names no chat, and then the row is plain).
 */
@Composable
internal fun EpicBeadsList(beads: List<EpicBead>, onOpenChat: (() -> Unit)?, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        epicBeadRows(beads).forEach { row ->
            val opens = row.asked && onOpenChat != null
            Row(
                Modifier
                    .fillMaxWidth()
                    .then(
                        // Deviation (design.md, "Material Expressive conformance"): a row of this list that is a
                        // button, not an M3 list item, so that it keeps the layout of the marks around it.
                        // 48 dp is the accessibility floor for a touch target.
                        if (opens) Modifier
                            .heightIn(min = 48.dp)
                            .clip(MaterialTheme.shapes.medium)
                            .clickable(role = Role.Button, onClickLabel = "Open the chat to answer", onClick = { onOpenChat?.invoke() })
                        else Modifier,
                    ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(Modifier.weight(1f).clearAndSetSemantics { contentDescription = row.sentence }, verticalAlignment = Alignment.Top) {
                    MarkNode(row.mark, row.number, 32.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.padding(top = 4.dp)) {
                        Text(row.bead.title, style = MaterialTheme.typography.labelLargeEmphasized)
                        Text(row.detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                // The arrow says the row goes somewhere; the row itself is the button. The icon is M3's default
                // 24 dp, and its gap is the list's own 12 dp between a mark and its text.
                if (opens) Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, Modifier.padding(start = 12.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** A fix that is on main and on this phone (or live): one row, one green check. */
@Composable
internal fun DoneRow(run: Run, marks: ProgressMarks, actions: ImprovementActions) {
    val line = doneLine(run, marks)
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClickLabel = "See the details", role = Role.Button) { actions.review(run) }
            .heightIn(min = 64.dp)
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .semantics(mergeDescendants = true) { contentDescription = "Done. ${run.displayTitle}. $line." },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MarkNode(MarkState.Done, 0, 40.dp)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(run.displayTitle, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(line, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

/**
 * "N fixes are on main but not on this phone" with Update: the main channel's own
 * verify-and-install, for its current release. One Update finishes all N, because every release
 * holds the ones before it.
 */
@Composable
internal fun UpdateBar(count: Int, release: Build, firstInstall: Boolean, actions: ImprovementActions, modifier: Modifier = Modifier) {
    val states by LocalAppContainer.current.installer.states.collectAsStateWithLifecycle()
    val install = states[release.id] ?: InstallState.Idle
    val note = when (install) {
        is InstallState.Downloading -> install.fraction?.let { "Downloading ${release.version}, ${(it * 100).toInt()}%" } ?: "Downloading ${release.version}"
        InstallState.Verifying -> "Checking ${release.version}"
        InstallState.AwaitingConfirmation -> "Confirm the install in Android's dialog"
        InstallState.NeedsPermission -> "Android needs your OK before Hermes can install updates."
        is InstallState.Failed -> install.reason
        else -> null
    }
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(updateBarText(count), style = MaterialTheme.typography.bodyLarge)
                if (note != null) Text(note, style = MaterialTheme.typography.bodySmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.width(8.dp))
            when {
                install.busy -> LoadingIndicator(Modifier.padding(horizontal = 12.dp).size(28.dp), color = MaterialTheme.colorScheme.onPrimaryContainer)
                install == InstallState.NeedsPermission -> TextButton(onClick = actions::allowInstalls, modifier = Modifier.heightIn(min = 48.dp)) { Text("Allow") }
                else -> Button(
                    onClick = { actions.install(release) },
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = "${if (firstInstall) "Install" else "Update to"} ${release.version}" },
                ) { Text(if (firstInstall) "Install" else "Update", maxLines = 1) }
            }
        }
    }
}
