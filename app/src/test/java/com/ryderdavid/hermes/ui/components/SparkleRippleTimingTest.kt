package com.ryderdavid.hermes.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Timing mirrors AOSP RippleAnimationSession (android14-release). */
class SparkleRippleTimingTest {
    @Test
    fun enterRunsFromZeroToHalfOver450ms() {
        assertEquals(0f, sparkleEnterProgress(0L), 1e-4f)
        assertEquals(0.5f, sparkleEnterProgress(450L), 1e-4f)
        assertEquals(0.5f, sparkleEnterProgress(10_000L), 1e-4f)
        // FAST_OUT_SLOW_IN is front-loaded: past the linear midpoint at half time.
        assertTrue(sparkleEnterProgress(225L) > 0.25f)
    }

    @Test
    fun exitRunsLinearlyFromHalfToOneOver375ms() {
        assertEquals(0.5f, sparkleExitProgress(0L), 1e-4f)
        assertEquals(0.75f, sparkleExitProgress(187L), 2e-3f)
        assertEquals(1f, sparkleExitProgress(375L), 1e-4f)
        assertEquals(1f, sparkleExitProgress(9_999L), 1e-4f)
    }

    @Test
    fun exitWaitsForTheEnterToFinish() {
        assertEquals(450L, sparkleExitDelay(pressedForMs = 0L))
        assertEquals(350L, sparkleExitDelay(pressedForMs = 100L))
        assertEquals(0L, sparkleExitDelay(pressedForMs = 800L))
    }

    @Test
    fun noisePhaseAdvancesMaxNoisePhaseOverSevenSeconds() {
        // AOSP MAX_NOISE_PHASE = NOISE_ANIMATION_DURATION / 214 is long division: 32.
        val start = 100_000f
        assertEquals(start, sparkleNoisePhase(start, 0L), 1e-2f)
        assertEquals(start + 16f, sparkleNoisePhase(start, 3500L), 1e-2f)
        assertEquals(start + 32f, sparkleNoisePhase(start, 7000L), 1e-2f)
        assertEquals(start + 32f, sparkleNoisePhase(start, 20_000L), 1e-2f)
    }

    @Test
    fun radiusIsHalfTheBoundsDiagonal() {
        assertEquals(5f, sparkleRippleRadius(6f, 8f), 1e-4f)
    }
}
