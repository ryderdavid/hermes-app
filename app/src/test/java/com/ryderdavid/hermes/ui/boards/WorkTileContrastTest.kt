package com.ryderdavid.hermes.ui.boards

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.ryderdavid.hermes.ui.theme.HermesExtendedColors
import com.ryderdavid.hermes.ui.theme.hermesColorScheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Work list tiles: status strips must stand out from the card (WCAG 1.4.11, 3:1) and keep readable ink. */
class WorkTileContrastTest {
    private val hermes = HermesExtendedColors(
        Color(0xFF15803D), Color(0xFF002106), Color(0xFFB7F1B9),
        Color(0xFF9A5B00), Color(0xFFFFDDB3), Color(0xFF2A1800),
    )

    private val schemes: Map<String, ColorScheme> = mapOf(
        "m3 light" to lightColorScheme(),
        "m3 dark" to darkColorScheme(),
        "hermes light" to hermesColorScheme(seed = null, dark = false, pureBlack = false, dynamic = null),
        "hermes dark" to hermesColorScheme(seed = null, dark = true, pureBlack = false, dynamic = null),
        // The owner's near-grey dynamic palette: a low-chroma seed.
        "grey light" to hermesColorScheme(seed = Color(0xFF8A8C90), dark = false, pureBlack = false, dynamic = null),
        "grey dark" to hermesColorScheme(seed = Color(0xFF8A8C90), dark = true, pureBlack = false, dynamic = null),
    )

    private fun contrast(a: Color, b: Color): Double {
        val la = a.luminance().toDouble()
        val lb = b.luminance().toDouble()
        return (maxOf(la, lb) + 0.05) / (minOf(la, lb) + 0.05)
    }

    @Test
    fun cardSitsOnSurfaceContainerLowAndBlockedStaysError() {
        schemes.forEach { (name, scheme) ->
            assertEquals(name, scheme.surfaceContainerLow to scheme.onSurface, workTileColors(scheme, blocked = false))
            assertEquals(name, scheme.errorContainer to scheme.onErrorContainer, workTileColors(scheme, blocked = true))
        }
    }

    @Test
    fun runningAndInChatStripsAreSolidRoles() {
        schemes.forEach { (name, scheme) ->
            assertEquals(name, scheme.primary to scheme.onPrimary, workerStripColors(WorkPhase.Running, scheme, hermes))
            assertEquals(name, scheme.tertiary to scheme.onTertiary, workerStripColors(WorkPhase.InChat, scheme, hermes))
        }
    }

    @Test
    fun runningAndInChatStripsHoldThreeToOneAgainstTheCard() {
        schemes.forEach { (name, scheme) ->
            val card = workTileColors(scheme, blocked = false).first
            for (phase in listOf(WorkPhase.Running, WorkPhase.InChat)) {
                val (strip, ink) = workerStripColors(phase, scheme, hermes)!!
                val shape = contrast(strip, card)
                assertTrue("$name $phase strip vs card = $shape", shape >= 3.0)
                val text = contrast(ink, strip)
                assertTrue("$name $phase ink vs strip = $text", text >= 4.5)
            }
        }
    }

    @Test
    fun queuedStripDiffersFromTheCard() {
        schemes.forEach { (name, scheme) ->
            val card = workTileColors(scheme, blocked = false).first
            val (strip, _) = workerStripColors(WorkPhase.Queued, scheme, hermes)!!
            assertTrue("$name queued strip must not equal the card", strip != card)
        }
    }

    @Test
    fun outlinedTileLabelIsPrimaryExceptOnErrorTiles() {
        schemes.forEach { (name, scheme) ->
            assertEquals(name, scheme.primary, outlinedTileLabelColor(scheme, onErrorTile = false, tileContent = scheme.onSurface))
            assertEquals(name, scheme.onErrorContainer, outlinedTileLabelColor(scheme, onErrorTile = true, tileContent = scheme.onErrorContainer))
            val card = workTileColors(scheme, blocked = false).first
            val label = contrast(scheme.primary, card)
            assertTrue("$name primary label vs card = $label", label >= 4.5)
        }
    }
}
