package com.ryderdavid.hermes.ui.devloop

import com.ryderdavid.hermes.data.devloop.OfferProgress
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PostInstallLifecycleTest {

    @Test fun postInstallLifecycleShowsOnlyAfterInstallerHandoff() {
        assertFalse(shouldShowPostInstallLifecycle(OfferProgress.Idle))
        assertFalse(shouldShowPostInstallLifecycle(OfferProgress.Approving))
        assertFalse(shouldShowPostInstallLifecycle(OfferProgress.Downloading()))
        assertFalse(shouldShowPostInstallLifecycle(OfferProgress.Verifying))
        assertTrue(shouldShowPostInstallLifecycle(OfferProgress.HandedToInstaller))
    }

    @Test fun wrapUpPromptNamesVersionAndRequestsBeadsCloseAndSpecArchive() {
        val prompt = postInstallWrapUpPrompt(version = "3.0.0-compose.63", commit = "fc2381e")
        assertTrue(prompt.contains("3.0.0-compose.63"))
        assertTrue(prompt.contains("Beads", ignoreCase = true))
        assertTrue(prompt.contains("OpenSpec", ignoreCase = true))
        assertTrue(prompt.contains("archive", ignoreCase = true))
    }
}
