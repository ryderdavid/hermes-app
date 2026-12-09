package com.ryderdavid.hermes.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EmptyStateSizingTest {
    @Test fun fullHeightUsesStandardBadge() {
        val sizing = EmptyStateSizing.forHeight(480f)
        assertEquals(96, sizing.badgeDp)
        assertEquals(40, sizing.iconDp)
        assertEquals(32, sizing.verticalPaddingDp)
        assertTrue(sizing.showBody)
    }

    @Test fun mediumImeHeightScalesDownCleanly() {
        val sizing = EmptyStateSizing.forHeight(210f)
        assertEquals(72, sizing.badgeDp)
        assertEquals(32, sizing.iconDp)
        assertTrue(sizing.showBody)
    }

    @Test fun tightImeHeightKeepsCompactBadgeAndHidesBody() {
        val sizing = EmptyStateSizing.forHeight(115f)
        assertEquals(56, sizing.badgeDp)
        assertEquals(26, sizing.iconDp)
        assertFalse(sizing.showBody)
    }
}
