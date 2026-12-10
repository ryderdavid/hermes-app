package com.ryderdavid.hermes.data.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BranchGraphTest {
    private val conn = "c1"

    private fun link(parent: String, child: String, at: Long, merged: Long? = null, auto: Boolean = false, connection: String = conn) =
        BranchLink(connection, child, parent, parentTitle = "T-$parent", childTitle = "T-$child", createdAt = at, auto = auto, mergedBackAt = merged)

    private fun chats(vararg ids: String, running: Set<String> = emptySet()) =
        ids.map { BranchChat(it, "Chat $it", lastActive = 100.0, running = it in running, messageCount = 3) }

    private fun BranchGraph.ids() = rows.map { it.key }
    private fun BranchGraph.row(id: String) = rows.first { it.key == id }
    private fun BranchRow.has(kind: RailKind, lane: Int, toLane: Int = lane) = rails.any { it.kind == kind && it.lane == lane && it.toLane == toLane }

    @Test
    fun aChatWithNoLinksHasNoMap() {
        val g = buildBranchGraph(emptyList(), conn, "a", chats("a"))
        assertTrue(g.isEmpty)
        assertEquals(-1, g.currentIndex)
        assertTrue(buildBranchGraph(listOf(link("a", "b", 1)), conn, null, chats("a")).isEmpty)
        // Another connection's links are not this chat's family.
        assertTrue(buildBranchGraph(listOf(link("a", "b", 1, connection = "other")), conn, "a", chats("a")).isEmpty)
    }

    @Test
    fun singleChainWalksUpToTheRootAndStepsRight() {
        val links = listOf(link("b", "c", 2), link("a", "b", 1))
        val g = buildBranchGraph(links, conn, "c", chats("a", "b", "c"))
        assertEquals(listOf("a", "b", "c"), g.ids())
        assertEquals(listOf(0, 1, 2), g.rows.map { it.lane })
        assertEquals(listOf(null, 0, 1), g.rows.map { it.parentLane })
        assertEquals(3, g.laneCount)
        assertEquals(3, g.chatCount)
        assertEquals(2, g.currentIndex)
        assertTrue(g.row("c").isCurrent)
        // The root's rail runs down into b's fork and stops there; b's does the same for c.
        assertEquals(listOf(BranchRail(RailKind.Below, 0)), g.row("a").rails)
        assertTrue(g.row("b").has(RailKind.Fork, 0, 1))
        assertTrue(g.row("b").has(RailKind.Below, 1))
        assertFalse(g.row("b").has(RailKind.Through, 0))
        assertEquals(listOf(BranchRail(RailKind.Fork, 1, 2, current = true)), g.row("c").rails)
        assertEquals("Chat a", g.row("b").parentTitle)
    }

    @Test
    fun wideFanOutReusesOneLaneInTimeOrder() {
        val links = listOf(link("a", "d", 30), link("a", "b", 10), link("a", "c", 20), link("a", "e", 40))
        val g = buildBranchGraph(links, conn, "a", chats("a", "b", "c", "d", "e", running = setOf("c", "e")))
        assertEquals(listOf("a", "b", "c", "d", "e"), g.ids())
        assertEquals(listOf(0, 1, 1, 1, 1), g.rows.map { it.lane })
        assertEquals(2, g.laneCount)
        assertEquals(2, g.runningCount)
        // The trunk passes every branch but the last, where the curve uses it up.
        for (id in listOf("b", "c", "d")) assertTrue(id, g.row(id).has(RailKind.Through, 0))
        assertFalse(g.row("e").has(RailKind.Through, 0))
        assertTrue(g.rows.drop(1).all { it.has(RailKind.Fork, 0, 1) })
        // The open chat owns the trunk rail.
        assertTrue(g.row("c").rails.first { it.kind == RailKind.Through }.current)
        assertFalse(g.row("c").rails.first { it.kind == RailKind.Fork }.current)
    }

    @Test
    fun childrenFollowThePointTheyLeftAndLanesAreGivenBack() {
        // a → b (→ b1), then a → c (→ c1): b1 sits under b, and c reuses b's lane.
        val links = listOf(link("a", "b", 10), link("a", "c", 20), link("b", "b1", 30), link("c", "c1", 40))
        val g = buildBranchGraph(links, conn, "a", chats("a", "b", "c", "b1", "c1"))
        assertEquals(listOf("a", "b", "b1", "c", "c1"), g.ids())
        assertEquals(listOf(0, 1, 2, 1, 2), g.rows.map { it.lane })
        assertTrue(g.row("b1").has(RailKind.Through, 0))
        assertFalse(g.row("c1").has(RailKind.Through, 0))
    }

    @Test
    fun nestingPastTheCapCollapsesIntoAStub() {
        val links = listOf(link("a", "b", 1), link("b", "c", 2), link("c", "d", 3), link("d", "e", 4), link("c", "f", 5))
        val all = chats("a", "b", "c", "d", "e", "f")
        val g = buildBranchGraph(links, conn, "a", all)
        assertEquals(listOf("a", "b", "c", "stub:c"), g.ids())
        val stub = g.rows.last()
        assertEquals(BranchRowKind.Stub, stub.kind)
        assertEquals(3, stub.hiddenCount)
        assertEquals(2, stub.lane)
        assertTrue(stub.has(RailKind.Above, 2))
        assertTrue(g.row("c").has(RailKind.Below, 2))
        assertEquals(3, g.laneCount)
        assertEquals(6, g.chatCount)

        val open = buildBranchGraph(links, conn, "a", all, expanded = setOf("c"))
        assertEquals(listOf("a", "b", "c", "d", "e", "f"), open.ids())
        assertTrue(open.rows.all { it.lane <= 2 })
        assertEquals(listOf(0, 1, 2, 3, 4, 3), open.rows.map { it.depth })
        assertTrue(open.row("d").has(RailKind.Above, 2))
        assertTrue(open.rows.none { it.kind == BranchRowKind.Stub })

        // The open chat is never hidden behind a stub.
        val deep = buildBranchGraph(links, conn, "e", all)
        assertTrue(deep.ids().contains("e"))
        assertEquals(deep.ids().indexOf("e"), deep.currentIndex)
    }

    @Test
    fun aLowerCapStillLaysOut() {
        val links = listOf(link("a", "b", 1), link("b", "c", 2))
        val g = buildBranchGraph(links, conn, "a", chats("a", "b", "c"), maxLanes = 2)
        assertEquals(listOf("a", "b", "stub:b"), g.ids())
        assertEquals(1, g.rows.last().hiddenCount)
    }

    @Test
    fun mergeBackCurvesIntoTheParentLane() {
        // b came back; c left later. The trunk must still be there for b's return and c's fork.
        val links = listOf(link("a", "b", 10, merged = 15), link("a", "c", 20, merged = 25))
        val g = buildBranchGraph(links, conn, "b", chats("a", "b", "c"))
        val b = g.row("b")
        assertEquals(15L, b.mergedBackAt)
        assertTrue(b.rails.contains(BranchRail(RailKind.Merge, 1, 0, fromNode = true, current = true)))
        assertTrue(b.has(RailKind.Through, 0))
        // The last row: the trunk stays to receive the merge even though no branch follows.
        val c = g.row("c")
        assertTrue(c.has(RailKind.Merge, 1, 0))
        assertTrue(c.has(RailKind.Through, 0))
    }

    @Test
    fun aMergedBranchWithItsOwnBranchesReturnsAfterThem() {
        val links = listOf(link("a", "b", 10, merged = 50), link("b", "b1", 20), link("a", "c", 60))
        val g = buildBranchGraph(links, conn, "a", chats("a", "b", "b1", "c"))
        assertEquals(listOf("a", "b", "b1", "c"), g.ids())
        assertFalse(g.row("b").has(RailKind.Merge, 1, 0))
        assertTrue(g.row("b").has(RailKind.Below, 1))
        val b1 = g.row("b1")
        assertTrue(b1.rails.contains(BranchRail(RailKind.Merge, 1, 0, fromNode = false)))
        assertTrue(b1.has(RailKind.Fork, 1, 2))
        assertTrue(b1.has(RailKind.Through, 0))
    }

    @Test
    fun aDeletedParentStaysInTheTreeMarkedMissing() {
        val links = listOf(link("gone", "b", 10), link("gone", "c", 20, auto = true))
        val g = buildBranchGraph(links, conn, "b", chats("b", "c"))
        assertEquals(listOf("gone", "b", "c"), g.ids())
        val root = g.row("gone")
        assertTrue(root.missing)
        assertEquals("T-gone", root.title)
        assertNull(root.link)
        assertFalse(g.row("b").missing)
        assertTrue(g.row("c").auto)
        // While the chat list is still loading nothing is called missing.
        assertFalse(buildBranchGraph(links, conn, "b", emptyList(), chatsComplete = false).rows.any { it.missing })
        // A deleted branch keeps the title the link remembered.
        val h = buildBranchGraph(listOf(link("a", "x", 1)), conn, "a", chats("a"))
        assertTrue(h.row("x").missing)
        assertEquals("T-x", h.row("x").title)
    }

    @Test(timeout = 2000)
    fun cyclesAndSelfLinksDoNotHang() {
        val links = listOf(link("a", "b", 1), link("b", "c", 2), link("c", "a", 3), link("d", "d", 4))
        for (start in listOf("a", "b", "c")) {
            val g = buildBranchGraph(links, conn, start, chats("a", "b", "c"))
            assertEquals(start, 3, g.chatCount)
            assertEquals(start, setOf("a", "b", "c"), g.rows.map { it.sessionId }.toSet())
            assertEquals(start, 3, g.rows.size)
        }
        assertTrue(buildBranchGraph(links, conn, "d", chats("d")).isEmpty)
        // Two links claiming the same child: the newer one wins and the child is placed once.
        val twice = listOf(link("a", "b", 1), link("z", "b", 2))
        assertEquals(listOf("z", "b"), buildBranchGraph(twice, conn, "b", chats("a", "b", "z")).ids())
    }

    @Test(timeout = 5000)
    fun aVeryDeepChainDoesNotOverflow() {
        val links = (1..4000).map { link("n${it - 1}", "n$it", it.toLong()) }
        val g = buildBranchGraph(links, conn, "n0", emptyList(), chatsComplete = false)
        assertEquals(4001, g.chatCount)
        assertEquals(listOf("n0", "n1", "n2", "stub:n2"), g.ids())
        assertEquals(3998, g.rows.last().hiddenCount)
    }

    @Test
    fun aboutPrefersSummaryThenTriggerThenExcerpt() {
        val base = BranchLink(conn, "b", "a", excerpt = "the reply", createdAt = 1)
        fun about(l: BranchLink) = buildBranchGraph(listOf(l), conn, "a", chats("a", "b")).row("b").about
        assertEquals("the reply", about(base))
        assertEquals("what I asked", about(base.copy(trigger = "what I asked")))
        assertEquals("sum", about(base.copy(trigger = "what I asked", summary = " sum ")))
        assertEquals("what I asked", about(base.copy(trigger = "what I asked", summary = " ")))
    }
}
