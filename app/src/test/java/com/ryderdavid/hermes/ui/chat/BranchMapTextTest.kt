package com.ryderdavid.hermes.ui.chat

import com.ryderdavid.hermes.data.chat.BranchChat
import com.ryderdavid.hermes.data.chat.BranchLink
import com.ryderdavid.hermes.data.chat.BranchRowKind
import com.ryderdavid.hermes.data.chat.buildBranchGraph
import org.junit.Assert.assertEquals
import org.junit.Test

class BranchMapTextTest {
    private val links = listOf(
        BranchLink("c", "b", "a", parentTitle = "Trunk", childTitle = "Side", createdAt = 1, auto = true, mergedBackAt = 5),
        BranchLink("c", "d", "b", createdAt = 2),
        BranchLink("c", "e", "d", createdAt = 3),
    )
    private val chats = listOf(BranchChat("a", "Trunk"), BranchChat("b", "Side", running = true), BranchChat("d", "Deeper"))

    @Test
    fun rowsSpellOutTheRelationship() {
        val g = buildBranchGraph(links, "c", "b", chats)
        assertEquals("Trunk. Where this family of chats began", branchRowDescription(g.rows[0], ""))
        assertEquals(
            "Side. Branch of Trunk, started 2 hours ago, automatic, conclusions brought back, running, the chat you have open",
            branchRowDescription(g.rows[1], "2 hours ago"),
        )
        assertEquals("Deeper. Branch of Side", branchRowDescription(g.rows[2], ""))
        val stub = g.rows.last()
        assertEquals(BranchRowKind.Stub, stub.kind)
        assertEquals("Show 1 nested branch under Deeper", branchRowDescription(stub, ""))
    }

    @Test
    fun summaryCountsChatsAndRunning() {
        assertEquals("4 chats · 1 running", branchMapSummary(buildBranchGraph(links, "c", "b", chats)))
        assertEquals("4 chats", branchMapSummary(buildBranchGraph(links, "c", "b", emptyList(), chatsComplete = false)))
    }

    @Test
    fun theSampleFamilyHasNineChats() {
        val g = buildBranchGraph(BranchMapSample.links(), BranchMapSample.CONNECTION, BranchMapSample.CURRENT, BranchMapSample.chats())
        assertEquals(9, g.chatCount)
        assertEquals(2, g.runningCount)
        assertEquals(1, g.rows.count { it.missing })
        assertEquals(1, g.rows.count { it.kind == BranchRowKind.Stub })
    }
}
