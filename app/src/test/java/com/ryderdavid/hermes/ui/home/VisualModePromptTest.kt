package com.ryderdavid.hermes.ui.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VisualModePromptTest {
    @Test
    fun `disabled leaves prompt unchanged`() {
        assertEquals("Compare TrackPoint sensors", VisualModePrompt.apply("Compare TrackPoint sensors", enabled = false))
    }

    @Test
    fun `enabled prepends visual mode instruction`() {
        val out = VisualModePrompt.apply("  Compare TrackPoint sensors  ", enabled = true)
        assertTrue(out.startsWith(VisualModePrompt.PREFIX))
        assertTrue(out.endsWith("Compare TrackPoint sensors"))
    }

    @Test
    fun `blank prompt is not wrapped`() {
        assertEquals("   ", VisualModePrompt.apply("   ", enabled = true))
    }

    @Test
    fun `already prefixed prompt is not double wrapped`() {
        val once = VisualModePrompt.apply("Explain DNS", enabled = true)
        assertEquals(once, VisualModePrompt.apply(once, enabled = true))
    }

    @Test
    fun `default knowledge starters cover four core workflows`() {
        assertEquals(4, DefaultKnowledgeStarters.size)
        assertTrue(DefaultKnowledgeStarters.all { it.prefill.isNotBlank() })
    }
}
