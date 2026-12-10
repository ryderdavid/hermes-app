package com.ryderdavid.hermes.ui.mindmap

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.DecayAnimationSpec
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateDecay
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.Velocity
import kotlin.math.min

/** The view onto the map: screen = world × [scale] + [offset]. */
@Stable
internal class MindMapCamera {
    var offset by mutableStateOf(Offset.Zero)
    var scale by mutableFloatStateOf(1f)
    var viewport by mutableStateOf(IntSize.Zero)
    /** False until the first framing, so nothing is drawn at a made-up position. */
    var placed by mutableStateOf(false)

    fun toWorld(screen: Offset): Offset = (screen - offset) / scale
    fun toScreen(world: Offset): Offset = world * scale + offset

    fun panBy(delta: Offset) {
        offset += delta
    }

    /** Zooms by [factor] keeping the world point under [centroid] where it is. */
    fun zoomBy(factor: Float, centroid: Offset) {
        val next = (scale * factor).coerceIn(MinScale, MaxScale)
        val f = next / scale
        offset = centroid - (centroid - offset) * f
        scale = next
    }

    /** The offset and scale that show [bounds] whole inside [area] (screen), never enlarged past [maxScale]. */
    fun framing(bounds: Rect, area: Rect, maxScale: Float = 1f, minScale: Float = MinScale): Pair<Offset, Float> {
        if (bounds.width <= 0f || bounds.height <= 0f || area.width <= 0f || area.height <= 0f) return offset to scale
        val s = min(area.width / bounds.width, area.height / bounds.height).coerceIn(minScale, maxScale)
        return (area.center - bounds.center * s) to s
    }

    suspend fun animateTo(target: Offset, targetScale: Float, spec: AnimationSpec<Float>?) {
        if (spec == null) {
            offset = target
            scale = targetScale
            return
        }
        val o0 = offset
        val s0 = scale
        animate(0f, 1f, animationSpec = spec) { v, _ ->
            offset = o0 + (target - o0) * v
            scale = s0 + (targetScale - s0) * v
        }
    }

    suspend fun fling(velocity: Velocity, decay: DecayAnimationSpec<Offset>) {
        AnimationState(Offset.VectorConverter, offset, Offset(velocity.x, velocity.y)).animateDecay(decay) { offset = value }
    }

    companion object {
        const val MinScale = 0.12f
        const val MaxScale = 3f
    }
}
