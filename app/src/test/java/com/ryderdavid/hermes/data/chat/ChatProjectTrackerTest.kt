package com.ryderdavid.hermes.data.chat

import com.ryderdavid.hermes.core.network.RpcException
import com.ryderdavid.hermes.data.workspace.ProjectLookup
import com.ryderdavid.hermes.ui.chat.MetaSegment
import com.ryderdavid.hermes.ui.chat.chatHeaderMeta
import com.ryderdavid.hermes.ui.chat.folderLabel
import com.ryderdavid.hermes.ui.chat.showsNoProject
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatProjectTrackerTest {
    private val sid = "local-2ca6bdf3"
    private val paths = mapOf("p_b92482bc" to "/Users/ryder/Code/hermes-app", "p_dd088e2a" to "/Users/ryder/Code/BubbleKeyboard")

    @Test fun pendingUntilTheLookupAnswersThenNoProject() = runTest(UnconfinedTestDispatcher()) {
        val gate = CompletableDeferred<Unit>()
        val t = ChatProjectTracker(backgroundScope, MutableStateFlow<String?>(sid), lookup = { gate.await(); ProjectLookup.None }, apply = {}, note = { _, _ -> })
        assertEquals(ProjectLookup.Pending, t.state.value)
        assertEquals(emptyList<MetaSegment>(), chatHeaderMeta(null, null, null, noProject = showsNoProject(sid, t.state.value)))
        gate.complete(Unit)
        assertEquals(ProjectLookup.None, t.state.value)
        assertEquals(listOf(MetaSegment.NoProject), chatHeaderMeta(null, null, null, noProject = showsNoProject(sid, t.state.value)))
    }

    @Test fun movingToHermesAndroidSendsTheMembershipAndShowsItsFolder() = runTest(UnconfinedTestDispatcher()) {
        val index = mutableMapOf<String, String>()
        val applied = mutableListOf<String?>()
        val t = ChatProjectTracker(
            backgroundScope, MutableStateFlow<String?>(sid),
            lookup = { s -> s?.let { index[it] }?.let { ProjectLookup.Found(it, paths[it]) } ?: ProjectLookup.None },
            apply = { applied += it },
            note = { s, p -> if (p == null) index.remove(s) else index[s] = p },
        )
        assertEquals(ProjectLookup.None, t.state.value)
        t.moveTo(sid, "p_b92482bc")
        assertEquals(listOf<String?>("p_b92482bc"), applied)
        val found = t.state.value as ProjectLookup.Found
        assertEquals("p_b92482bc", found.id)
        assertEquals(
            listOf(MetaSegment.Folder("hermes-app")),
            chatHeaderMeta(null, folderLabel(found.path), null, noProject = showsNoProject(sid, found)),
        )
        // And back out of every project: detached.
        t.moveTo(sid, null)
        assertEquals(listOf<String?>("p_b92482bc", null), applied)
        assertEquals(ProjectLookup.None, t.state.value)
    }

    @Test fun aRefusedMoveKeepsTheProjectAndThrows() = runTest(UnconfinedTestDispatcher()) {
        val t = ChatProjectTracker(
            backgroundScope, MutableStateFlow<String?>(sid),
            lookup = { ProjectLookup.None },
            apply = { throw RpcException(4001, "invalid_project", reason = "invalid_project") },
            note = { _, _ -> error("a refused move is not noted") },
        )
        val failed = runCatching { t.moveTo(sid, "p_gone") }.exceptionOrNull()
        assertTrue(failed is RpcException)
        assertEquals(ProjectLookup.None, t.state.value)
    }

    @Test fun aNewSessionLooksUpAgainFromPending() = runTest(UnconfinedTestDispatcher()) {
        val sessions = MutableStateFlow<String?>(null)
        val gate = CompletableDeferred<Unit>()
        val t = ChatProjectTracker(
            backgroundScope, sessions,
            lookup = { s -> if (s == null) ProjectLookup.Unknown else { gate.await(); ProjectLookup.None } },
            apply = {}, note = { _, _ -> },
        )
        assertEquals(ProjectLookup.Unknown, t.state.value)
        sessions.value = sid
        assertEquals(ProjectLookup.Pending, t.state.value)
        gate.complete(Unit)
        assertEquals(ProjectLookup.None, t.state.value)
    }
}
