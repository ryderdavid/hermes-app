package com.ryderdavid.hermes.ui.devloop

import com.ryderdavid.hermes.data.devloop.PendingChange
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The pending build card's wording (approved mock round 1). */
class PendingBuildCardTextTest {
    @Test fun countsChanges() {
        assertEquals("3 changes ready to install", changesLine(3, "ready to install"))
        assertEquals("1 change ready to install", changesLine(1, "ready to install"))
        assertEquals("2 changes", changesLine(2))
    }

    @Test fun namesChangesMergedAfterTheTap() {
        assertNull(lateLine(emptyList()))
        assertEquals(
            "1 more change merged since you tapped (Kanban card composer stays above the keyboard). It goes in the next build.",
            lateLine(listOf(PendingChange("c", "Kanban card composer stays above the keyboard"))),
        )
        assertEquals(
            "2 more changes merged since you tapped. They go in the next build.",
            lateLine(listOf(PendingChange("a", "A"), PendingChange("b", "B"))),
        )
    }
}
