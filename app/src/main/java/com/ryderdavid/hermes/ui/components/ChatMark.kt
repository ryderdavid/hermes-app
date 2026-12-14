package com.ryderdavid.hermes.ui.components

import android.provider.Settings
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.RoundedPolygon
import androidx.graphics.shapes.toPath
import com.ryderdavid.hermes.ui.theme.LocalHermesColors
import kotlin.math.floor

/** The Expressive shapes a chat mark may take, picked by a hash of the chat id. */
private val MarkShapes: List<RoundedPolygon> = listOf(
    MaterialShapes.Cookie9Sided,
    MaterialShapes.Cookie6Sided,
    MaterialShapes.Cookie4Sided,
    MaterialShapes.Clover4Leaf,
    MaterialShapes.Clover8Leaf,
    MaterialShapes.Sunny,
    MaterialShapes.SoftBurst,
    MaterialShapes.Flower,
)

/** Shapes a busy mark morphs through, in order. */
private val BusySequence = listOf(MaterialShapes.Cookie9Sided, MaterialShapes.Clover4Leaf, MaterialShapes.Sunny, MaterialShapes.Flower, MaterialShapes.SoftBurst)

/** Stable hash of a chat id, the same arithmetic as the Flutter app's `chatMarkStyle`. */
fun chatMarkHash(id: String): Long {
    var h = 0L
    for (c in id) h = (h * 31 + c.code) and 0x7fffffff
    // Mix the bits so ids that differ only at the end still land on different shapes.
    h = h xor (h shr 16)
    h = (h * 0x45d9f3b) and 0x7fffffff
    return h xor (h shr 16)
}

/** (shape index, tone index) for a chat id: the same for that chat everywhere, never changing. */
fun chatMarkIndices(id: String): Pair<Int, Int> {
    val h = chatMarkHash(id)
    return (h % MarkShapes.size).toInt() to ((h shr 8) % 3).toInt()
}

/** The connection, as the chat mark shows it. */
enum class MarkConnection { Ok, Reconnecting, Disconnected }

/** True when the person turned animations off (animator duration scale 0). */
@Composable
fun reducedMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
}

/**
 * A chat's mark: its own Material Expressive shape and container tone, picked from [id],
 * holding the chat's topic icon (or a chat bubble). While [busy] the shape morphs and turns;
 * reconnecting fills it with the warning colour and pulses it; disconnected makes it an
 * error-coloured circle held still. Reduced motion holds every state still. Decorative: the
 * caller supplies the semantics (the connection is also spelled out in the header text).
 */
@Composable
fun ChatMark(
    id: String,
    title: String?,
    modifier: Modifier = Modifier,
    busy: Boolean = false,
    needsAttention: Boolean = false,
    connection: MarkConnection = MarkConnection.Ok,
    size: Dp = 44.dp,
) {
    val (shapeIx, toneIx) = remember(id) { chatMarkIndices(id) }
    val scheme = MaterialTheme.colorScheme
    val warn = LocalHermesColors.current.warning
    val (fill, ink) = when {
        connection == MarkConnection.Reconnecting -> warn to scheme.surface
        connection == MarkConnection.Disconnected -> scheme.error to scheme.onError
        needsAttention -> warn to if (scheme.surface.luminance() >= 0.5f) Color.White else Color(0xFF2A1800)
        busy -> scheme.primary to scheme.onPrimary
        else -> when (toneIx) {
            0 -> scheme.primaryContainer to scheme.onPrimaryContainer
            1 -> scheme.secondaryContainer to scheme.onSecondaryContainer
            else -> scheme.tertiaryContainer to scheme.onTertiaryContainer
        }
    }
    val still = reducedMotion()
    val animate = !still && ((busy && !needsAttention) || connection == MarkConnection.Reconnecting) && connection != MarkConnection.Disconnected
    val icon = remember(title) { matchChatTopic(title)?.icon ?: ChatMarkFallbackIcon }
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        if (animate) {
            val t = rememberInfiniteTransition(label = "mark")
            val phase by t.animateFloat(
                initialValue = 0f,
                targetValue = BusySequence.size.toFloat(),
                animationSpec = infiniteRepeatable(tween(BusySequence.size * 900, easing = LinearEasing)),
                label = "phase",
            )
            val pulse by t.animateFloat(1f, 0.88f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "pulse")
            val morphs = remember { BusySequence.indices.map { Morph(BusySequence[it], BusySequence[(it + 1) % BusySequence.size]) } }
            Canvas(Modifier.fillMaxSize()) {
                if (connection == MarkConnection.Reconnecting) {
                    scale(pulse) { drawPolygonPath(MarkShapes[shapeIx].toPath().asComposePath(), fill) }
                } else {
                    val i = floor(phase).toInt() % morphs.size
                    val f = phase - floor(phase)
                    val eased = if (f < 0.5f) 2 * f * f else 1 - (-2 * f + 2).let { it * it } / 2
                    rotate(phase * 40f) { drawPolygonPath(morphs[i].toPath(eased).asComposePath(), fill) }
                }
            }
        } else {
            Canvas(Modifier.fillMaxSize()) {
                if (connection == MarkConnection.Disconnected) {
                    drawCircle(fill)
                } else {
                    drawPolygonPath(MarkShapes[shapeIx].toPath().asComposePath(), fill)
                }
            }
        }
        Icon(icon, contentDescription = null, tint = ink, modifier = Modifier.size(size * 0.5f))
    }
}

/** Draws a unit-square (normalized) shape path scaled to this canvas. */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawPolygonPath(path: androidx.compose.ui.graphics.Path, color: Color) {
    path.transform(Matrix().apply { scale(size.width, size.height) })
    drawPath(path, color)
}
