package com.ryderdavid.hermes.ui.projects

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseSectionLabelTest {
    // The gateway deploy always waits for Hermes to be idle, so its button must say so
    // instead of a bare "Deploy…" that hides the behaviour.
    @Test
    fun gatewayDeployLabelSaysItWaitsForIdle() {
        assertTrue(DEPLOY_WHEN_IDLE.contains("idle", ignoreCase = true))
        assertFalse(DEPLOY_WHEN_IDLE.endsWith("…"))
    }

    // The owner asked for the branches heading to read "Not merged", not "Not merged yet".
    @Test
    fun notMergedHeadingHasNoYet() {
        assertEquals("Not merged", NOT_MERGED_HEADING)
    }
}
