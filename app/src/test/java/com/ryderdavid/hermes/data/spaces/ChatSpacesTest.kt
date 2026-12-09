package com.ryderdavid.hermes.data.spaces

import com.ryderdavid.hermes.core.model.Project
import com.ryderdavid.hermes.core.model.Session
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

private fun session(id: String, source: String? = "mobile", started: Double = 100.0) =
    Session(id, "Chat $id", null, source, 0, null, started, null, null, pinned = false, archived = false, isActiveFlag = null)

class ChatSpacesTest {
    @Test fun readsTheFlutterFormatAndDropsAssignmentsToUnknownSpaces() {
        val raw = """{"spaces":[{"id":"a","name":" Work ","created_at":1}],"assignments":{"s1":"a","s2":"gone","s3":7}}"""
        val s = ChatSpaceCodec.decode(raw)
        assertEquals(listOf(ChatSpace("a", "Work", 1)), s.spaces)
        assertEquals(mapOf("s1" to "a"), s.assignments)
        assertEquals(s, ChatSpaceCodec.decode(ChatSpaceCodec.encode(s)))
    }

    @Test fun corruptStoreReadsAsEmpty() {
        assertTrue(ChatSpaceCodec.decode("""{"spaces":[{"id":"","name":"x","created_at":1}],"assignments":{}}""").spaces.isEmpty())
        assertTrue(ChatSpaceCodec.decode("""{"spaces":[{"id":"a","name":"x","created_at":"1"}],"assignments":{}}""").spaces.isEmpty())
        assertTrue(ChatSpaceCodec.decode("not json").spaces.isEmpty())
        assertTrue(ChatSpaceCodec.decode(null).spaces.isEmpty())
    }

    @Test fun createRenameAssign() {
        var (state, work) = ChatSpaceCodec.create(ChatSpaceState(), "Work", id = "w", now = 5)
        try {
            ChatSpaceCodec.create(state, "work")
            fail("names are unique ignoring case")
        } catch (e: IllegalArgumentException) {
            assertEquals("A space with this name already exists", e.message)
        }
        try {
            ChatSpaceCodec.create(state, "a\nb")
            fail()
        } catch (_: IllegalArgumentException) {
        }
        state = ChatSpaceCodec.rename(state, work.id, "Job")
        assertEquals("Job", state.spaces.single().name)
        state = ChatSpaceCodec.assign(state, "s1", "w")
        assertEquals("w", state.spaceIdForSession("s1"))
        state = ChatSpaceCodec.assign(state, "s1", null)
        assertTrue(state.assignments.isEmpty())
        try {
            ChatSpaceCodec.assign(state, "s1", "nope")
            fail()
        } catch (_: IllegalArgumentException) {
        }
    }

    @Test fun scopesFilterSessions() {
        val state = ChatSpaceState(listOf(ChatSpace("w", "Work", 1)), mapOf("s1" to "w"))
        val sessions = listOf(session("s1", started = 300.0), session("s2"))
        assertEquals(listOf("s1", "s2"), state.sessionsFor(sessions, ChatSpaceScope.All).map { it.id })
        assertEquals(listOf("s2"), state.sessionsFor(sessions, ChatSpaceScope.Unassigned).map { it.id })
        assertEquals(listOf("s1"), state.sessionsFor(sessions, ChatSpaceScope.Space("w")).map { it.id })
        assertEquals(300.0, state.latestActivityFor(sessions, "w")!!, 0.0)
        assertEquals("Work", state.label(ChatSpaceScope.Space("w")))
        assertEquals("Unassigned", state.label(ChatSpaceScope.Unassigned))
    }

    @Test fun sourceFilterHidesOnlyExcludedSources() {
        val sessions = listOf(session("a", "cron"), session("b", "cli"), session("c", null), session("d", "brand-new"))
        assertEquals(listOf("b", "c", "d"), sessions.withoutExcludedSources(setOf("cron")).map { it.id })
        assertEquals(4, sessions.withoutExcludedSources(emptySet()).size)
    }
}

class SpaceMigrationTest {
    private val state = ChatSpaceState(
        spaces = listOf(ChatSpace("w", "Work  Stuff", 1), ChatSpace("h", "Home", 2), ChatSpace("x", "Empty", 3)),
        assignments = mapOf("s1" to "w", "s2" to "w", "s3" to "h"),
    )
    private val projects = listOf(
        Project("p1", "work stuff", null, "/srv/work", archived = false, color = null),
        Project("p2", "Home", null, "/srv/old-home", archived = true, color = null),
    )

    @Test fun planMatchesActiveProjectsByNormalizedName() {
        val plan = SpaceMigration.plan(state, projects)
        assertEquals("p1", plan[0].matchedProject?.id)
        assertEquals(2, plan[0].sessionCount)
        assertTrue("an archived project is not a match", plan[1].needsCreation)
        assertEquals(0, plan[2].sessionCount)
    }

    @Test fun migrationCreatesMissingProjectsMovesChatsAndReportsFailures() = runTest {
        val moved = mutableListOf<Pair<String, String>>()
        val created = mutableListOf<String>()
        val result = SpaceMigration.migrate(state, projects, object : SpaceMigrationTarget {
            override suspend fun createProject(name: String): Project {
                created += name
                return if (name == "Home") Project("p3", name, null, "/srv/home", false, null)
                else Project("p4", name, null, null, false, null)
            }
            override suspend fun moveSession(sessionId: String, cwd: String) {
                if (sessionId == "s2") error("session not found")
                moved += sessionId to cwd
            }
        })
        assertEquals(listOf("Home", "Empty"), created)
        assertEquals(listOf("s1" to "/srv/work", "s3" to "/srv/home"), moved)
        assertEquals(2, result.createdProjects)
        assertEquals(1, result.alreadyLinked)
        assertEquals(2, result.linkedSessions)
        assertEquals(1, result.unlinkedSessions)
        assertEquals(setOf("Work  Stuff/s2"), result.failures.keys)
        assertFalse(result.isComplete)
    }
}
