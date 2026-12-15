package com.ryderdavid.hermes.data.kanban

import com.ryderdavid.hermes.core.json.HermesJson
import com.ryderdavid.hermes.core.json.obj
import org.junit.Assert.assertEquals
import org.junit.Test

/** Which Kanban board an app project shows. */
class ProjectKanbanBoardTest {
    private val captured = KanbanBoards.parse(HermesJson.parseToJsonElement(KanbanFixtures.text("boards.json")).obj!!)

    private fun b(slug: String, project: String? = null, workdir: String? = null, total: Int = 0, current: Boolean = false, archived: Boolean = false) =
        KanbanBoardInfo(slug, slug.uppercase(), projectId = project, defaultWorkdir = workdir, total = total, isCurrent = current, archived = archived)

    @Test fun aBoardScopedToTheProjectWins() {
        val boards = KanbanBoards(listOf(b("default", current = true), b("by-folder", workdir = "/src/app"), b("scoped", project = "p1")), "default")
        assertEquals(ProjectBoardTarget("scoped", "SCOPED", folder = "/src/app", sharedBoard = "default"), ProjectKanbanBoard.target("p1", "/src/app", boards))
    }

    @Test fun theProjectsOwnBoardAlsoReadsTheDefaultBoardWhereDevLoopFilesCards() {
        val boards = KanbanBoards(listOf(b("default", current = true), b("hermes-android", workdir = "/src/app")), "default")
        val t = ProjectKanbanBoard.target("p1", "/src/app", boards)
        assertEquals("hermes-android", t?.slug)
        assertEquals("default", t?.sharedBoard)
        assertEquals("/src/app", t?.folder)
    }

    @Test fun noSharedBoardWhenTheDefaultBoardIsTheOneShownOrMissing() {
        val onlyDefault = KanbanBoards(listOf(b("default", workdir = "/src/app", current = true)), "default")
        assertEquals(null, ProjectKanbanBoard.target("p1", "/src/app", onlyDefault)?.sharedBoard)
        val noDefault = KanbanBoards(listOf(b("mine", project = "p1")), null)
        assertEquals(null, ProjectKanbanBoard.target("p1", "/src/app", noDefault)?.sharedBoard)
        // Without a folder nothing can be matched by workspace.
        val both = KanbanBoards(listOf(b("default"), b("mine", project = "p1")), null)
        assertEquals(null, ProjectKanbanBoard.target("p1", null, both)?.sharedBoard)
    }

    @Test fun elseTheBoardWhoseFolderIsTheProjects() {
        // The captured `ext-trial` board has the scratch repo as its default folder.
        assertEquals(ProjectBoardTarget("ext-trial", "Ext trial (scratch)", folder = "/work/ext-trial", sharedBoard = "default"), ProjectKanbanBoard.target("p9", "/work/ext-trial/", captured))
        // macOS reports /private/tmp for /tmp.
        val tmp = KanbanBoards(listOf(b("t", workdir = "/private/tmp/x")), null)
        assertEquals("t", ProjectKanbanBoard.target("p", "/tmp/x", tmp)?.slug)
    }

    @Test fun elseTheProjectsCardsOnTheActiveBoard() {
        assertEquals(ProjectBoardTarget("default", "Default", cardsOfProject = "p9", folder = "/elsewhere"), ProjectKanbanBoard.target("p9", "/elsewhere", captured))
    }

    @Test fun archivedBoardsAreSkippedAndTheBusiestMatchWins() {
        val boards = KanbanBoards(listOf(b("old", project = "p1", total = 50, archived = true), b("small", project = "p1", total = 1), b("big", project = "p1", total = 9)), null)
        assertEquals("big", ProjectKanbanBoard.target("p1", null, boards)?.slug)
    }

    @Test fun noBoardsAtAllIsNoBoard() {
        assertEquals(null, ProjectKanbanBoard.target("p1", null, KanbanBoards(emptyList(), null)))
    }
}
