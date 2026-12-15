package com.ryderdavid.hermes.data.projects

import com.ryderdavid.hermes.core.model.Session
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProjectChatCleanupTest {
    private val day = 86_400.0
    private val now = 1_800_000_000.0

    private fun chat(
        id: String,
        idleDays: Double? = 30.0,
        source: String? = "local",
        pinned: Boolean = false,
        archived: Boolean = false,
        endedDaysAgo: Double? = idleDays,
        cwd: String? = null,
        projectId: String? = null,
    ) = Session(
        id = id, title = id, model = null, source = source, messageCount = 3, preview = null,
        startedAt = idleDays?.let { now - (it + 1) * day },
        endedAt = endedDaysAgo?.let { now - it * day },
        lastActive = idleDays?.let { now - it * day },
        pinned = pinned, archived = archived, isActiveFlag = null,
        cwd = cwd, projectId = projectId,
    )

    // Cleanup selection

    @Test
    fun selectsChatsIdleMoreThanFourteenDays() {
        val picked = cleanupCandidates(listOf(chat("old", 30.0), chat("edge", 14.5), chat("fresh", 3.0)), now)
        assertEquals(listOf("old", "edge"), picked.map { it.id })
    }

    @Test
    fun exactlyFourteenDaysIsNotIdleEnough() {
        assertTrue(cleanupCandidates(listOf(chat("d14", 14.0)), now).isEmpty())
    }

    @Test
    fun skipsPinnedChats() {
        assertEquals(listOf("b"), cleanupCandidates(listOf(chat("a", 40.0, pinned = true), chat("b", 40.0)), now).map { it.id })
    }

    @Test
    fun skipsRunningChats() {
        val running = setOf("live")
        val picked = cleanupCandidates(listOf(chat("live", 40.0), chat("idle", 40.0)), now, isRunning = { it.id in running })
        assertEquals(listOf("idle"), picked.map { it.id })
    }

    @Test
    fun skipsChatsTheServerMarksActive() {
        val active = chat("a", 40.0).copy(isActiveFlag = true)
        assertTrue(cleanupCandidates(listOf(active), now).isEmpty())
    }

    @Test
    fun skipsArchivedAndUnknownTimeChats() {
        assertTrue(cleanupCandidates(listOf(chat("arch", 40.0, archived = true), chat("unknown", idleDays = null)), now).isEmpty())
    }

    @Test
    fun cleanupPromptCountsChats() {
        assertEquals("Archive 3 chats idle more than 14 days?", cleanupPrompt(3))
        assertEquals("Archive 1 chat idle more than 14 days?", cleanupPrompt(1))
    }

    // Automated-source filter

    @Test
    fun workerOneShotAndCronChatsAreAutomated() {
        assertTrue(isAutomated(chat("k", source = "kanban")))
        assertTrue(isAutomated(chat("o", source = "oneshot")))
        assertTrue(isAutomated(chat("c", source = "cron")))
        assertTrue(isAutomated(chat("K", source = "Kanban")))
        assertFalse(isAutomated(chat("l", source = "local")))
        assertFalse(isAutomated(chat("n", source = null)))
    }

    @Test
    fun projectListHidesAutomatedByDefault() {
        val all = listOf(chat("me", source = "cli"), chat("worker", source = "kanban"), chat("once", source = "oneshot"), chat("none", source = null))
        assertEquals(listOf("me", "none"), visibleProjectChats(all, showAutomated = false).map { it.id })
        assertEquals(listOf("me", "worker", "once", "none"), visibleProjectChats(all, showAutomated = true).map { it.id })
    }

    @Test
    fun projectListNeverShowsArchived() {
        val all = listOf(chat("a"), chat("gone", archived = true), chat("gone-worker", source = "kanban", archived = true))
        assertEquals(listOf("a"), visibleProjectChats(all, showAutomated = true).map { it.id })
    }

    // Project membership

    @Test
    fun belongsByProjectIdOrCwdUnderThePath() {
        assertTrue(belongsToProject(chat("a", projectId = "p1"), "p1", "/x"))
        assertFalse(belongsToProject(chat("b", projectId = "p2", cwd = "/x/y"), "p1", "/x"))
        assertTrue(belongsToProject(chat("c", cwd = "/x/y"), "p1", "/x"))
        assertTrue(belongsToProject(chat("d", cwd = "/x/"), "p1", "/x"))
        assertFalse(belongsToProject(chat("e", cwd = "/xy"), "p1", "/x"))
        assertFalse(belongsToProject(chat("f", cwd = "/x/y"), "p1", null))
    }

    @Test
    fun assignedChatBelongsEvenWithACwdOutsideThePath() {
        // Chats started from the app often run in the home folder but carry the project's id.
        assertTrue(belongsToProject(chat("home", projectId = "p1", cwd = "/Users/me"), "p1", "/Users/me/Code/app"))
    }

    @Test
    fun sessionParsesCwdAndProjectId() {
        val o = Json.parseToJsonElement("""{"id":"s","cwd":"/a","project_id":"p"}""").jsonObject
        val s = Session.parse(o)!!
        assertEquals("/a", s.cwd)
        assertEquals("p", s.projectId)
    }
}
