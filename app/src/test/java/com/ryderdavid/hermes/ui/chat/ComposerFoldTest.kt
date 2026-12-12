package com.ryderdavid.hermes.ui.chat

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ComposerFoldTest {
    @Test
    fun theChatComposerFoldsWhenTheChatFoldsIt() {
        assertTrue(composerFolds(chatFolded = true, inWorkspace = false))
        assertFalse(composerFolds(chatFolded = false, inWorkspace = false))
    }

    @Test
    fun aWorkspaceComposerIsAlwaysOpenToType() {
        // Scrolling the chat behind a canvas must not fold the composer under it.
        assertFalse(composerFolds(chatFolded = true, inWorkspace = true))
        assertFalse(composerFolds(chatFolded = false, inWorkspace = true))
    }
}
