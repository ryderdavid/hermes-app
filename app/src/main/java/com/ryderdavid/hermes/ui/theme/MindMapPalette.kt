package com.ryderdavid.hermes.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.materialkolor.hct.Hct

/** The colours of one first-level branch of a mind map and everything under it. */
data class BranchColors(
    /** Links, underlines and fold badges. */
    val line: Color,
    /** Text or icons drawn on [line]. */
    val onLine: Color,
    /** The first-level node's tonal pill. */
    val container: Color,
    val onContainer: Color,
)

/**
 * Six branch colours derived from the theme: the primary's hue turned in 60° steps
 * (the second lands on the scheme's tertiary), each given the tones the scheme itself
 * uses for primary, on-primary and the primary container. So the branches change with
 * the seed colour and with light and dark, and none is brighter than the theme's own accent.
 */
fun mindMapBranchPalette(scheme: ColorScheme): List<BranchColors> {
    val primary = Hct.fromInt(scheme.primary.toArgb())
    val onPrimary = Hct.fromInt(scheme.onPrimary.toArgb())
    val container = Hct.fromInt(scheme.primaryContainer.toArgb())
    val onContainer = Hct.fromInt(scheme.onPrimaryContainer.toArgb())
    // A grey theme still gets told-apart branches; a vivid one is not pushed further.
    val lineChroma = primary.chroma.coerceIn(36.0, 56.0)
    val containerChroma = container.chroma.coerceIn(16.0, 36.0)
    return List(6) { i ->
        val hue = (primary.hue + i * 60.0) % 360.0
        BranchColors(
            line = Color(Hct.from(hue, lineChroma, primary.tone).toInt()),
            onLine = Color(Hct.from(hue, onPrimary.chroma.coerceAtMost(12.0), onPrimary.tone).toInt()),
            container = Color(Hct.from(hue, containerChroma, container.tone).toInt()),
            onContainer = Color(Hct.from(hue, onContainer.chroma.coerceIn(8.0, 40.0), onContainer.tone).toInt()),
        )
    }
}
