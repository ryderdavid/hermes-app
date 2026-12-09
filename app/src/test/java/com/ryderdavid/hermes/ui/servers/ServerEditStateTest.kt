package com.ryderdavid.hermes.ui.servers

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ServerEditStateTest {
    private val loaded = ServerForm(label = "Home", host = "127.0.0.1", apiKey = "old-key")

    @Test fun untouchedFormIsNotDirty() {
        assertFalse(ServerEditState(form = loaded, initial = loaded).dirty)
    }

    @Test fun openingTheAdvancedSectionIsNotAnEdit() {
        assertFalse(ServerEditState(form = loaded.copy(showAdvanced = true), initial = loaded).dirty)
    }

    @Test fun changedKeyIsDirty() {
        assertTrue(ServerEditState(form = loaded.copy(apiKey = "new-key"), initial = loaded).dirty)
    }

    @Test fun anythingTypedIntoANewServerIsDirty() {
        assertTrue(ServerEditState(form = ServerForm(host = "h")).dirty)
    }
}
