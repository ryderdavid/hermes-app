package com.ryderdavid.hermes.ui.components

import android.graphics.RuntimeShader
import android.os.Build
import android.os.SystemClock
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.Indication
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.HoverInteraction
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.invalidateDraw
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.sqrt

/*
 * The Pixel touch ripple (AOSP RippleDrawable.STYLE_PATTERNED): a soft wave that grows from the
 * touch point with a ring of noise sparkles. Compose's ripple() draws through the platform
 * RippleDrawable, and OEM builds such as Samsung One UI switch that to the solid style, so this
 * draws the AOSP shader itself.
 *
 * Shader and timing: AOSP frameworks/base graphics/java/android/graphics/drawable/
 * RippleShader.java and RippleAnimationSession.java, android14-release.
 *
 * M3E deviation (design.md, composer-sparkle-ripple): fixed-duration platform timing rather than
 * HermesSprings, because matching the platform ripple is the point.
 */

/** AOSP RippleAnimationSession.ENTER_ANIM_DURATION. */
private const val EnterMs = 450L
/** AOSP RippleAnimationSession.EXIT_ANIM_DURATION. */
private const val ExitMs = 375L
/** AOSP RippleAnimationSession.NOISE_ANIMATION_DURATION. */
private const val NoiseMs = 7000L
/** AOSP MAX_NOISE_PHASE = NOISE_ANIMATION_DURATION / 214 (long division). */
private const val MaxNoisePhase = (NoiseMs / 214).toFloat()

/** M3 state-layer opacities (Compose Material 3 StateTokens). */
private const val PressedAlpha = 0.10f
private const val FocusedAlpha = 0.10f
private const val HoveredAlpha = 0.08f
/** AOSP RippleDrawable.DEFAULT_EFFECT_COLOR alpha (0x8d). */
private const val SparkleAlpha = 0x8D / 255f

/** Shader progress while pressed: 0 to 0.5 over 450 ms, FAST_OUT_SLOW_IN (0.4, 0, 0.2, 1). */
internal fun sparkleEnterProgress(elapsedMs: Long): Float =
    0.5f * FastOutSlowInEasing.transform((elapsedMs.toFloat() / EnterMs).coerceIn(0f, 1f))

/** Shader progress after release: 0.5 to 1 over 375 ms, linear. */
internal fun sparkleExitProgress(elapsedMs: Long): Float =
    0.5f + 0.5f * (elapsedMs.toFloat() / ExitMs).coerceIn(0f, 1f)

/** The exit starts once the enter has finished (RippleAnimationSession.computeDelay). */
internal fun sparkleExitDelay(pressedForMs: Long): Long = (EnterMs - pressedForMs).coerceAtLeast(0L)

/** Noise phase: linear from the press time to + MAX_NOISE_PHASE over 7 s. */
internal fun sparkleNoisePhase(start: Float, elapsedMs: Long): Float =
    start + MaxNoisePhase * (elapsedMs.toFloat() / NoiseMs).coerceIn(0f, 1f)

/** RippleDrawable.computeRadius: half the bounds diagonal (the shader scales it by 2.3). */
internal fun sparkleRippleRadius(width: Float, height: Float): Float =
    sqrt(width / 2f * (width / 2f) + height / 2f * (height / 2f))

/**
 * The sparkle ripple, or the Material 3 [ripple] below API 33 (no RuntimeShader) and when
 * animations are off. Draws under the content and fills the bounds; clip the parent to shape it.
 */
@Composable
fun sparkleRipple(): Indication {
    val reduced = reducedMotion()
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || reduced) return ripple()
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    return remember(dark) { SparkleRippleFactory(dark) }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private data class SparkleRippleFactory(val dark: Boolean) : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode =
        SparkleRippleNode(interactionSource, dark)
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private class SparkleRippleNode(
    private val source: InteractionSource,
    private val dark: Boolean,
) : Modifier.Node(), DrawModifierNode, CompositionLocalConsumerModifierNode {

    private class Wave(val touch: Offset, val shader: RuntimeShader, val start: Long) {
        val noiseStart = start.toFloat()
        var exitAt = -1L
        var progress = 0f
        var noise = noiseStart
    }

    private val waves = mutableListOf<Wave>()
    private val byPress = mutableMapOf<PressInteraction.Press, Wave>()
    private var hovered = false
    private var focused = false
    private var ticker: Job? = null
    private val paint = android.graphics.Paint()

    override val shouldAutoInvalidate = false

    override fun onAttach() {
        coroutineScope.launch {
            source.interactions.collect { i ->
                when (i) {
                    is PressInteraction.Press -> press(i)
                    is PressInteraction.Release -> release(i.press)
                    is PressInteraction.Cancel -> release(i.press)
                    is HoverInteraction.Enter -> hovered = true
                    is HoverInteraction.Exit -> hovered = false
                    is FocusInteraction.Focus -> focused = true
                    is FocusInteraction.Unfocus -> focused = false
                }
                invalidateDraw()
            }
        }
    }

    override fun onDetach() {
        waves.clear()
        byPress.clear()
    }

    private fun press(p: PressInteraction.Press) {
        // A JVM test (Robolectric) has no Skia: skip the wave rather than crash.
        val shader = try { RuntimeShader(RippleAgsl) } catch (_: Throwable) { return }
        val wave = Wave(p.pressPosition, shader, SystemClock.uptimeMillis())
        waves += wave
        byPress[p] = wave
        tick()
    }

    private fun release(p: PressInteraction.Press) {
        val wave = byPress.remove(p) ?: return
        val now = SystemClock.uptimeMillis()
        wave.exitAt = now + sparkleExitDelay(now - wave.start)
    }

    private fun tick() {
        if (ticker?.isActive == true) return
        ticker = coroutineScope.launch {
            while (waves.isNotEmpty()) {
                withFrameMillis { }
                val now = SystemClock.uptimeMillis()
                val it = waves.iterator()
                while (it.hasNext()) {
                    val w = it.next()
                    val exiting = w.exitAt in 0..now
                    w.progress = if (exiting) sparkleExitProgress(now - w.exitAt) else sparkleEnterProgress(now - w.start)
                    w.noise = sparkleNoisePhase(w.noiseStart, now - w.start)
                    if (exiting && now - w.exitAt >= ExitMs) it.remove()
                }
                invalidateDraw()
            }
        }
    }

    override fun ContentDrawScope.draw() {
        // Drawn under the content: on the container's background, beneath text, icons and
        // nested controls (owner review, composer-sparkle-ripple round 1). Unlike ripple(),
        // which draws over its content.
        drawRipples()
        drawContent()
    }

    private fun ContentDrawScope.drawRipples() {
        val content = currentValueOf(LocalContentColor)
        val layer = when {
            focused -> FocusedAlpha
            hovered -> HoveredAlpha
            else -> 0f
        }
        if (layer > 0f) drawRect(content.copy(alpha = layer))
        if (waves.isEmpty() || size.width <= 0f || size.height <= 0f) return
        val waveColor = content.copy(alpha = PressedAlpha).toArgb()
        // AOSP sparkles are white 0x8d; on light floating chrome that vanishes, so light theme
        // uses the content colour at the same alpha (deviation 3 in design.md).
        val sparkleColor = (if (dark) androidx.compose.ui.graphics.Color.White else content)
            .copy(alpha = SparkleAlpha).toArgb()
        val canvas = drawContext.canvas.nativeCanvas
        for (w in waves) {
            w.shader.configure(w, size.width, size.height, waveColor, sparkleColor)
            paint.shader = w.shader
            canvas.drawRect(0f, 0f, size.width, size.height, paint)
        }
    }

    private fun RuntimeShader.configure(w: Wave, width: Float, height: Float, color: Int, sparkle: Int) {
        setColorUniform("in_color", color)
        setColorUniform("in_sparkleColor", sparkle)
        setFloatUniform("in_origin", width / 2f, height / 2f)
        setFloatUniform("in_touch", w.touch.x, w.touch.y)
        setFloatUniform("in_maxRadius", sparkleRippleRadius(width, height) * 2.3f)
        // RippleShader.setResolution: densityScale 2.1.
        setFloatUniform("in_resolutionScale", 1f / width, 1f / height)
        setFloatUniform("in_noiseScale", 2.1f / width, 2.1f / height)
        setFloatUniform("in_hasMask", 0f)
        setFloatUniform("in_progress", w.progress)
        setNoisePhase(w.noise)
    }

    /** RippleShader.setNoisePhase, verbatim (keep in sync with hwui AnimatedDrawables.h). */
    private fun RuntimeShader.setNoisePhase(phase: Float) {
        setFloatUniform("in_noisePhase", phase * 0.001f)
        val t = phase.toDouble()
        setFloatUniform("in_turbulencePhase", phase)
        val scale = 1.5
        setFloatUniform(
            "in_tCircle1",
            (scale * 0.5 + t * 0.01 * Math.cos(scale * 0.55)).toFloat(),
            (scale * 0.5 + t * 0.01 * Math.sin(scale * 0.55)).toFloat(),
        )
        setFloatUniform(
            "in_tCircle2",
            (scale * 0.2 + t * -0.0066 * Math.cos(scale * 0.45)).toFloat(),
            (scale * 0.2 + t * -0.0066 * Math.sin(scale * 0.45)).toFloat(),
        )
        setFloatUniform(
            "in_tCircle3",
            (scale + t * -0.0066 * Math.cos(scale * 0.35)).toFloat(),
            (scale + t * -0.0066 * Math.sin(scale * 0.35)).toFloat(),
        )
        val r1 = t * RotateRight + 1.7 * Math.PI
        setFloatUniform("in_tRotation1", Math.cos(r1).toFloat(), Math.sin(r1).toFloat())
        val r2 = t * RotateLeft + 2 * Math.PI
        setFloatUniform("in_tRotation2", Math.cos(r2).toFloat(), Math.sin(r2).toFloat())
        val r3 = t * RotateRight + 2.75 * Math.PI
        setFloatUniform("in_tRotation3", Math.cos(r3).toFloat(), Math.sin(r3).toFloat())
    }

    private companion object {
        const val RotateRight = Math.PI * 0.0078125
        const val RotateLeft = Math.PI * -0.0078125
    }
}

/** AOSP RippleShader SHADER_UNIFORMS + SHADER_LIB + SHADER_MAIN, unchanged. */
private const val RippleAgsl = """
uniform vec2 in_origin;
uniform vec2 in_touch;
uniform float in_progress;
uniform float in_maxRadius;
uniform vec2 in_resolutionScale;
uniform vec2 in_noiseScale;
uniform float in_hasMask;
uniform float in_noisePhase;
uniform float in_turbulencePhase;
uniform vec2 in_tCircle1;
uniform vec2 in_tCircle2;
uniform vec2 in_tCircle3;
uniform vec2 in_tRotation1;
uniform vec2 in_tRotation2;
uniform vec2 in_tRotation3;
layout(color) uniform vec4 in_color;
layout(color) uniform vec4 in_sparkleColor;
uniform shader in_shader;
float triangleNoise(vec2 n) {
  n  = fract(n * vec2(5.3987, 5.4421));
  n += dot(n.yx, n.xy + vec2(21.5351, 14.3137));
  float xy = n.x * n.y;
  return fract(xy * 95.4307) + fract(xy * 75.04961) - 1.0;
}
const float PI = 3.1415926535897932384626;

float threshold(float v, float l, float h) {
    return step(l, v) * (1.0 - step(h, v));
}
float sparkles(vec2 uv, float t) {
  float n = triangleNoise(uv);
  float s = 0.0;
  for (float i = 0; i < 4; i += 1) {
    float l = i * 0.1;
    float h = l + 0.05;
    float o = sin(PI * (t + 0.35 * i));
    s += threshold(n + o, l, h);
  }
  return saturate(s) * in_sparkleColor.a;
}
float softCircle(vec2 uv, vec2 xy, float radius, float blur) {
  float blurHalf = blur * 0.5;
  float d = distance(uv, xy);
  return 1. - smoothstep(1. - blurHalf, 1. + blurHalf, d / radius);
}
float softRing(vec2 uv, vec2 xy, float radius, float progress, float blur) {
  float thickness = 0.05 * radius;
  float currentRadius = radius * progress;
  float circle_outer = softCircle(uv, xy, currentRadius + thickness, blur);
  float circle_inner = softCircle(uv, xy, max(currentRadius - thickness, 0.), blur);
  return saturate(circle_outer - circle_inner);
}
float subProgress(float start, float end, float progress) {
    float sub = clamp(progress, start, end);
    return (sub - start) / (end - start);
}
mat2 rotate2d(vec2 rad){
  return mat2(rad.x, -rad.y, rad.y, rad.x);
}
float circle_grid(vec2 resolution, vec2 coord, float time, vec2 center,
    vec2 rotation, float cell_diameter) {
  coord = rotate2d(rotation) * (center - coord) + center;
  coord = mod(coord, cell_diameter) / resolution;
  float normal_radius = cell_diameter / resolution.y * 0.5;
  float radius = 0.65 * normal_radius;
  return softCircle(coord, vec2(normal_radius), radius, radius * 50.0);
}
float turbulence(vec2 uv, float t) {
  const vec2 scale = vec2(0.8);
  uv = uv * scale;
  float g1 = circle_grid(scale, uv, t, in_tCircle1, in_tRotation1, 0.17);
  float g2 = circle_grid(scale, uv, t, in_tCircle2, in_tRotation2, 0.2);
  float g3 = circle_grid(scale, uv, t, in_tCircle3, in_tRotation3, 0.275);
  float v = (g1 * g1 + g2 - g3) * 0.5;
  return saturate(0.45 + 0.8 * v);
}
vec4 main(vec2 p) {
    float fadeIn = subProgress(0., 0.13, in_progress);
    float scaleIn = subProgress(0., 1.0, in_progress);
    float fadeOutNoise = subProgress(0.4, 0.5, in_progress);
    float fadeOutRipple = subProgress(0.4, 1., in_progress);
    vec2 center = mix(in_touch, in_origin, saturate(in_progress * 2.0));
    float ring = softRing(p, center, in_maxRadius, scaleIn, 1.);
    float alpha = min(fadeIn, 1. - fadeOutNoise);
    vec2 uv = p * in_resolutionScale;
    vec2 densityUv = uv - mod(uv, in_noiseScale);
    float turbulence = turbulence(uv, in_turbulencePhase);
    float sparkleAlpha = sparkles(densityUv, in_noisePhase) * ring * alpha * turbulence;
    float fade = min(fadeIn, 1. - fadeOutRipple);
    float waveAlpha = softCircle(p, center, in_maxRadius * scaleIn, 1.) * fade * in_color.a;
    vec4 waveColor = vec4(in_color.rgb * waveAlpha, waveAlpha);
    vec4 sparkleColor = vec4(in_sparkleColor.rgb * in_sparkleColor.a, in_sparkleColor.a);
    float mask = in_hasMask == 1. ? in_shader.eval(p).a > 0. ? 1. : 0. : 1.;
    return mix(waveColor, sparkleColor, sparkleAlpha) * mask;
}
"""
