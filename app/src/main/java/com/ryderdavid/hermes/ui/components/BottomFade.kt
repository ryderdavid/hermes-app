package com.ryderdavid.hermes.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Test tag on every [BottomFade]; a screen shows exactly one (unify-frame-and-dock). */
const val BottomFadeTag = "bottom-fade"

/** How far the fade reaches above its solid part when nothing floats over it. */
val BottomFadeLength = 28.dp

/**
 * True when the shell draws the bottom fade for the current route, so a frame below it must
 * not draw a second one.
 */
val LocalShellDrawsBottomFade = compositionLocalOf { false }

/** Height of a [BottomFade] and its alpha stops, top (0) to bottom (1). */
data class BottomFadeSpec(val height: Dp, val stops: List<Pair<Float, Float>>)

/**
 * The one bottom-fade curve. It is solid behind [solid] (the tab bar or the system navigation
 * area) and through the lower half of a [floating] element (a chat box or an action button with
 * its margins), and dissolves behind the element's upper half; with nothing floating it fades
 * over [BottomFadeLength] above the solid part.
 */
fun bottomFadeSpec(solid: Dp, floating: Dp = 0.dp): BottomFadeSpec {
    val s = solid.coerceAtLeast(0.dp)
    val f = floating.coerceAtLeast(0.dp)
    val solidPart = s + f / 2
    val fade = maxOf(f / 2, BottomFadeLength)
    val height = solidPart + fade
    val solidFrom = fade / height
    return BottomFadeSpec(
        height = height,
        stops = listOf(
            0f to 0f,
            solidFrom * 0.55f to 0.45f,
            solidFrom to 1f,
            1f to 1f,
        ),
    )
}

/**
 * The bottom fade every screen uses, so content dissolves into the surface before the bottom
 * chrome or the system navigation area. Place it at the bottom edge, over the content.
 */
@Composable
fun BottomFade(solid: Dp, modifier: Modifier = Modifier, floating: Dp = 0.dp) {
    val spec = bottomFadeSpec(solid, floating)
    val surface = MaterialTheme.colorScheme.surface
    val stops = spec.stops.map { (pos, alpha) -> pos to surface.copy(alpha = alpha) }.toTypedArray()
    Box(
        modifier
            .testTag(BottomFadeTag)
            .fillMaxWidth()
            .height(spec.height)
            .background(Brush.verticalGradient(*stops)),
    )
}
