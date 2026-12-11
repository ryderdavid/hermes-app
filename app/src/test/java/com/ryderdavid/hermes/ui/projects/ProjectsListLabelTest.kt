package com.ryderdavid.hermes.ui.projects

import org.junit.Assert.assertEquals
import org.junit.Test

class ProjectsListLabelTest {
    // Folded, the Archived heading is all that shows, so it says how many it hides.
    @Test
    fun archivedHeadingCountsTheFoldedProjects() {
        assertEquals("Archived (3)", archivedHeading(3))
    }

    @Test
    fun favoriteActionNamesWhatItWillDo() {
        assertEquals("Add to favorites", favoriteActionLabel(false))
        assertEquals("Remove from favorites", favoriteActionLabel(true))
    }
}
