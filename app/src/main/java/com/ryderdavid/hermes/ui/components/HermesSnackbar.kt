package com.ryderdavid.hermes.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarData
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.AccessibilityManager
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ryderdavid.hermes.ui.theme.toastPalette
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Visual tone of a notification: blue (info, success), orange (warning) or red (error). */
enum class SnackbarTone { Info, Success, Warning, Error }

private val ErrorWords = listOf("could not", "couldn't", "failed", "error", "can't", "cannot", "unable", "invalid", "didn't")
private val WarningWords = listOf("slow", "retrying", "warning", "may ", "offline", "reconnecting", "not reachable", "unavailable")
private val SuccessWords = listOf("saved", "copied", "created", "stopped", "deleted", "sent", "done", "merged", "updated")

/** Classifies a notification's message into its tone. Error words win, then warning, then success. */
internal fun snackbarTone(message: String): SnackbarTone {
    val lower = message.lowercase()
    return when {
        ErrorWords.any { lower.contains(it) } -> SnackbarTone.Error
        WarningWords.any { lower.contains(it) } -> SnackbarTone.Warning
        SuccessWords.any { lower.contains(it) } -> SnackbarTone.Success
        else -> SnackbarTone.Info
    }
}

/**
 * How long a notification stays up, as M3's SnackbarHost has it: Short 4s, Long 10s, adjusted
 * by the accessibility timeout settings; [Long.MAX_VALUE] for Indefinite.
 */
internal fun toastDurationMillis(duration: SnackbarDuration, hasAction: Boolean, accessibility: AccessibilityManager?): Long {
    val original = when (duration) {
        SnackbarDuration.Short -> 4000L
        SnackbarDuration.Long -> 10000L
        SnackbarDuration.Indefinite -> return Long.MAX_VALUE
    }
    return accessibility?.calculateRecommendedTimeoutMillis(original, containsIcons = true, containsText = true, containsControls = hasAction)
        ?: original
}

/**
 * How opaque the notification's bar is at morph progress [morph] (0 = the header, 1 = the bar
 * spans the row): fully drawn after the first quarter, so it first appears as the title pill
 * and then stretches over the side buttons (header-morphs-into-toast).
 */
internal fun toastShapeAlpha(morph: Float): Float = (morph * 4f).coerceIn(0f, 1f)

/** Which edge of the header a side button sits on; it is pulled inward, into the bar. */
enum class HeaderEdge { Start, End }

/**
 * The screen's notification channel for code that is not handed a [SnackbarHostState]
 * (menus, buttons deep in a list). Provided by every frame that hosts a header toast; null
 * outside one.
 */
val LocalHeaderToastHost = compositionLocalOf<SnackbarHostState?> { null }

/** Test tag on the notification surface in the header. */
const val HeaderToastTag = "header-toast"

/** What every copy-to-clipboard action says in the header. */
const val CopiedNotice = "Copied to clipboard"

/**
 * Posts a fire-and-forget notice to the header ([host] from [LocalHeaderToastHost]) without
 * waiting for it to end. A notice already showing with the same text is not queued again, so
 * tapping Copy three times shows one "Copied to clipboard", not three in a row.
 */
fun CoroutineScope.postHeaderNotice(host: SnackbarHostState?, message: String) {
    if (host == null || host.currentSnackbarData?.visuals?.message == message) return
    launch { host.showSnackbar(message) }
}

/**
 * The header's notification state: which [SnackbarData] shows, how far the header has morphed
 * into its bar ([widen], 0 = header, 1 = the bar spans the row over the side buttons), how far
 * its content has faded in ([on]) and how much of its time is left ([remaining], for the pie).
 */
@Stable
class HeaderToast internal constructor(val hostState: SnackbarHostState) {
    var shown: SnackbarData? by mutableStateOf(null)
        internal set
    internal val on = Animatable(0f)
    internal val widen = Animatable(0f)
    internal var remaining by mutableFloatStateOf(1f)
    internal var timed by mutableStateOf(false)
}

/**
 * Drives a [HeaderToast] from [hostState]: shows its current snackbar one at a time, runs
 * its countdown and dismisses it when the time is up (the job M3's SnackbarHost did).
 *
 * The whole header morphs into each notice: the bar grows out of the title pill over the side
 * buttons ([HeaderToast.widen]), then its content fades in ([HeaderToast.on]). When it ends the
 * content fades out first, then the bar retracts and the header comes back. Reduced motion snaps.
 */
@Composable
fun rememberHeaderToast(hostState: SnackbarHostState): HeaderToast {
    val toast = remember(hostState) { HeaderToast(hostState) }
    val current = hostState.currentSnackbarData
    val reduced = reducedMotion()
    val shape: AnimationSpec<Float> = if (reduced) snap() else MaterialTheme.motionScheme.defaultSpatialSpec()
    val fade: AnimationSpec<Float> = if (reduced) snap() else MaterialTheme.motionScheme.defaultEffectsSpec()
    val accessibility = LocalAccessibilityManager.current
    LaunchedEffect(current) {
        if (current == null) {
            toast.on.animateTo(0f, fade)
            toast.widen.animateTo(0f, shape)
            toast.shown = null
            return@LaunchedEffect
        }
        toast.shown = current
        val ms = toastDurationMillis(current.visuals.duration, current.visuals.actionLabel != null, accessibility)
        toast.timed = ms != Long.MAX_VALUE
        toast.remaining = 1f
        launch {
            launch { toast.widen.animateTo(1f, shape) }
            // The content fades in once the bar has mostly formed, not during the spring's tail.
            snapshotFlow { toast.widen.value }.first { it >= 0.6f }
            toast.on.animateTo(1f, fade)
        }
        if (!toast.timed) return@LaunchedEffect
        // The countdown runs on the frame clock, so the pie and the dismissal agree.
        val start = withFrameMillis { it }
        while (toast.remaining > 0f) {
            val now = withFrameMillis { it }
            toast.remaining = (1f - (now - start).toFloat() / ms).coerceIn(0f, 1f)
        }
        current.dismiss()
    }
    return toast
}

/** The title pill's own content: slides up out of the pill and fades as the bar forms over it. */
fun Modifier.headerToastTitle(toast: HeaderToast?): Modifier =
    if (toast == null) this else graphicsLayer {
        val o = toast.widen.value.coerceIn(0f, 1f)
        translationY = -o * 24.dp.toPx()
        alpha = 1f - o
    }

/**
 * A header side button on [edge]: shrinks toward the bar (about its inner edge, drawn a little
 * inward) and fades while the header morphs into a notification, and grows back after.
 */
fun Modifier.headerToastSide(toast: HeaderToast?, edge: HeaderEdge): Modifier =
    if (toast == null) this else graphicsLayer {
        val w = toast.widen.value.coerceIn(0f, 1f)
        alpha = 1f - w
        val s = 1f - 0.4f * w
        scaleX = s
        scaleY = s
        val inward = if (edge == HeaderEdge.Start) 1f else -1f
        transformOrigin = TransformOrigin(if (edge == HeaderEdge.Start) 1f else 0f, 0.5f)
        translationX = inward * w * 12.dp.toPx()
    }

/**
 * The notification, drawn over the header row (give it `Modifier.matchParentSize()` in the
 * row's box). Its bar starts in the title pill's slot, [plainStart] and [plainEnd] in from the
 * row's edges, and springs out to the whole row as the header morphs into it.
 */
@Composable
fun HeaderToastOverlay(
    toast: HeaderToast,
    plainStart: Dp,
    plainEnd: Dp,
    modifier: Modifier = Modifier,
) {
    val data = toast.shown ?: return
    val visuals = data.visuals
    val tone = remember(visuals.message) { snackbarTone(visuals.message) }
    val scheme = MaterialTheme.colorScheme
    val palette = toastPalette(dark = scheme.surface.luminance() < 0.5f)
    val color = when (tone) {
        SnackbarTone.Error -> palette.error
        SnackbarTone.Warning -> palette.warning
        SnackbarTone.Success, SnackbarTone.Info -> palette.good
    }
    val icon: ImageVector = when (tone) {
        SnackbarTone.Error -> Icons.Rounded.ErrorOutline
        SnackbarTone.Warning -> Icons.Rounded.WarningAmber
        SnackbarTone.Success -> Icons.Rounded.Check
        SnackbarTone.Info -> Icons.Outlined.Info
    }
    val dismissPx = with(LocalDensity.current) { 24.dp.toPx() }
    Layout(
        content = {
            Surface(
                shape = CircleShape,
                color = floatingChromeColor(),
                shadowElevation = floatingChromeShadow(),
                border = floatingChromeBorder(),
                modifier = Modifier
                    .testTag(HeaderToastTag)
                    .graphicsLayer { alpha = toastShapeAlpha(toast.widen.value) }
                    .pointerInput(data) {
                        var dragged = 0f
                        detectVerticalDragGestures(
                            onDragStart = { dragged = 0f },
                            onDragEnd = { if (dragged <= -dismissPx) data.dismiss() },
                        ) { change, amount ->
                            change.consume()
                            dragged += amount
                        }
                    }
                    .semantics { liveRegion = LiveRegionMode.Polite },
            ) {
                Row(
                    Modifier
                        .fillMaxSize()
                        .background(color.copy(alpha = 0.07f))
                        .graphicsLayer {
                            val on = toast.on.value.coerceIn(0f, 1f)
                            alpha = on
                            translationY = (1f - on) * 12.dp.toPx()
                        }
                        .padding(start = 8.dp, end = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(color.copy(alpha = 0.12f))
                            .drawBehind {
                                // The countdown: a pie that sweeps away behind the icon.
                                if (toast.timed) {
                                    drawArc(color.copy(alpha = 0.38f), startAngle = -90f, sweepAngle = -360f * toast.remaining, useCenter = true)
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(18.dp))
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = visuals.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    val actionLabel = visuals.actionLabel
                    if (actionLabel != null) {
                        Spacer(Modifier.width(8.dp))
                        Surface(
                            onClick = { data.performAction() },
                            shape = CircleShape,
                            color = color,
                            contentColor = scheme.surface,
                            modifier = Modifier.height(32.dp),
                        ) {
                            Box(Modifier.padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
                                Text(actionLabel, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                            }
                        }
                    }
                    IconButton(onClick = { data.dismiss() }, modifier = Modifier.size(40.dp)) {
                        Icon(Icons.Rounded.Close, contentDescription = "Dismiss", tint = scheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                    }
                }
            }
        },
        modifier = modifier,
    ) { measurables, constraints ->
        val w = toast.widen.value.coerceIn(0f, 1f)
        val start = (plainStart.roundToPx() * (1f - w)).roundToInt()
        val end = (plainEnd.roundToPx() * (1f - w)).roundToInt()
        val width = (constraints.maxWidth - start - end).coerceAtLeast(0)
        val height = constraints.maxHeight
        val placeable = measurables.first().measure(Constraints.fixed(width, height))
        layout(constraints.maxWidth, height) { placeable.place(start, 0) }
    }
}
