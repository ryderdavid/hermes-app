package com.ryderdavid.hermes.data.workspace

import com.ryderdavid.hermes.core.model.Connection
import com.ryderdavid.hermes.core.model.ConnectionSecrets
import com.ryderdavid.hermes.core.model.ResolvedConnection
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Opening a server builds a [Workspace]. Its property initializers run in declaration order, so
 * one that reads a property declared further down sees null and crashes the app at launch
 * (needsYou → attention → autopilot, compose.88 main).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class WorkspaceConstructionTest {
    @Test
    fun aWorkspaceCanBeBuiltAndItsNeedsYouRead() {
        val connection = Connection("c1", "Box", "127.0.0.1", port = 9, dashboardPort = 9)
        val workspace = Workspace(ResolvedConnection(connection, ConnectionSecrets()))
        assertNotNull(workspace.needsYou.value)
        assertNotNull(workspace.attention.value)
        assertNotNull(workspace.needsYouSummary.value)
        assertNotNull(workspace.workerQuestions.value)
    }
}
