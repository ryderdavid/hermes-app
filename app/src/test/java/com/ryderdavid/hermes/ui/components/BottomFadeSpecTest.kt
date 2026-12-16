package com.ryderdavid.hermes.ui.components

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

/** The one bottom-fade curve (unify-frame-and-dock). */
class BottomFadeSpecTest {

    @Test fun nothingFloatingFadesOver28dpAboveTheSolidPart() {
        val spec = bottomFadeSpec(solid = 80.dp)
        assertEquals(108f, spec.height.value, 0.01f)
        val solidFrom = 28f / 108f
        assertEquals(listOf(0f to 0f, solidFrom * 0.55f to 0.45f, solidFrom to 1f, 1f to 1f).toString(), spec.stops.toString())
    }

    @Test fun floatingElementIsSolidBehindItsLowerHalfAndDissolvesBehindItsUpperHalf() {
        val spec = bottomFadeSpec(solid = 80.dp, floating = 72.dp)
        // 80 solid + 36 (lower half of the box) solid, then 36 of fade.
        assertEquals(152f, spec.height.value, 0.01f)
        assertEquals(36f / 152f, spec.stops[2].first, 0.0001f)
        assertEquals(1f, spec.stops[2].second, 0.0001f)
        assertEquals(0f, spec.stops[0].second, 0.0001f)
        assertEquals(1f, spec.stops.last().second, 0.0001f)
    }

    @Test fun shortFloatingElementStillFadesAtLeast28dp() {
        val spec = bottomFadeSpec(solid = 0.dp, floating = 20.dp)
        assertEquals(10f + 28f, spec.height.value, 0.01f)
    }

    @Test fun negativeSizesAreTreatedAsZero() {
        val spec = bottomFadeSpec(solid = (-4).dp, floating = (-10).dp)
        assertEquals(28f, spec.height.value, 0.01f)
    }
}
