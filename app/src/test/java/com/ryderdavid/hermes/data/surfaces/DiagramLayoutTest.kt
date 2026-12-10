package com.ryderdavid.hermes.data.surfaces

import com.ryderdavid.hermes.data.surfaces.a2ui.DiagramLayout
import com.ryderdavid.hermes.data.surfaces.a2ui.DiagramOutline
import com.ryderdavid.hermes.data.surfaces.a2ui.DiagramPlacement
import com.ryderdavid.hermes.data.surfaces.a2ui.DiagramSlot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class DiagramLayoutTest {
    private val ids = listOf("commit", "build", "lint", "canary", "prod")
    private val edges = listOf("commit" to "build", "commit" to "lint", "build" to "canary", "lint" to "canary", "canary" to "prod")

    /** No two nodes of a layer closer than one whole cell. */
    private fun assertNoOverlap(p: DiagramPlacement) {
        p.slots.values.groupBy { it.layer }.values.forEach { layer ->
            val across = layer.map { it.across }.sorted()
            assertTrue("overlap in $layer", across.zipWithNext().all { (a, b) -> abs(b - a) >= 2 })
        }
        assertTrue(p.slots.values.all { it.across >= 0 && it.layer >= 0 })
    }

    @Test fun aFreshLayoutLayersByRankAndCentresShortLayers() {
        val p = DiagramLayout.place(ids, edges)
        assertEquals(DiagramSlot(0, 1), p.slots["commit"])
        assertEquals(DiagramSlot(1, 0), p.slots["build"])
        assertEquals(DiagramSlot(1, 2), p.slots["lint"])
        assertEquals(DiagramSlot(2, 1), p.slots["canary"])
        assertEquals(DiagramSlot(3, 1), p.slots["prod"])
        assertEquals(4, p.layers)
        assertEquals(4, p.span)
        assertNoOverlap(p)
    }

    @Test fun aCycleStillEnds() {
        val p = DiagramLayout.place(listOf("a", "b", "c"), listOf("a" to "b", "b" to "c", "c" to "a", "a" to "a"))
        assertEquals(setOf("a", "b", "c"), p.slots.keys)
        assertNoOverlap(p)
    }

    @Test fun addingANodeOrAnEdgeDoesNotMoveTheOthers() {
        val before = DiagramLayout.place(ids, edges)
        // A new node between two placed ones, a new leaf, a new root and a node linked to nothing.
        val grown = DiagramLayout.place(
            ids + listOf("scan", "notify", "trigger", "notes"),
            edges + listOf("build" to "scan", "scan" to "canary", "prod" to "notify", "trigger" to "commit", "commit" to "prod"),
            before,
        )
        ids.forEach { assertEquals(it, before.slots[it], grown.slots[it]) }
        assertEquals(9, grown.slots.size)
        assertNoOverlap(grown)
        // Each new node hangs off what it is linked to.
        assertEquals(before.slots.getValue("build").layer + 1, grown.slots.getValue("scan").layer)
        assertEquals(before.slots.getValue("prod").layer + 1, grown.slots.getValue("notify").layer)
        assertEquals(0, grown.slots.getValue("trigger").layer)
        assertEquals(0, grown.slots.getValue("notes").layer)
        // A fresh layout of the same graph would have moved things: that is what Tidy up is for.
        assertNotEquals(DiagramLayout.place(grown.slots.keys.toList(), edges + listOf("build" to "scan", "scan" to "canary", "prod" to "notify", "trigger" to "commit", "commit" to "prod")), grown)
    }

    @Test fun aChainOfNewNodesHangsFromTheNodeItStartsAt() {
        val before = DiagramLayout.place(listOf("a", "b"), listOf("a" to "b"))
        // Given leaf first: the order of the list must not matter.
        val grown = DiagramLayout.place(listOf("a", "b", "z", "y", "x"), listOf("a" to "b", "b" to "x", "x" to "y", "y" to "z"), before)
        assertEquals(listOf(2, 3, 4), listOf("x", "y", "z").map { grown.slots.getValue(it).layer })
        assertEquals(before.slots["a"], grown.slots["a"])
        assertEquals(before.slots["b"], grown.slots["b"])
    }

    @Test fun removingANodeDoesNotReshuffleTheRest() {
        val before = DiagramLayout.place(ids, edges)
        val after = DiagramLayout.place(ids - "build", edges.filter { it.first != "build" && it.second != "build" }, before)
        assertEquals(before.slots - "build", after.slots)
        // Removing the only root leaves its layer empty instead of pulling everything up.
        val headless = DiagramLayout.place(ids - "commit", edges.filter { it.first != "commit" }, before)
        assertEquals(before.slots - "commit", headless.slots)
        assertEquals(before.layers, headless.layers)
    }

    @Test fun placingAgainChangesNothingAndTidyStartsOver() {
        val before = DiagramLayout.place(ids, edges)
        val grown = DiagramLayout.place(ids + "scan", edges + ("build" to "scan"), before)
        assertEquals(grown, DiagramLayout.place(ids + "scan", edges + ("build" to "scan"), grown))
        // No previous placement is a full layout, whatever came before.
        assertEquals(DiagramLayout.place(ids, edges), DiagramLayout.place(ids, edges, null))
        // A diagram that shares no node with the last one is laid out fresh.
        assertEquals(DiagramLayout.place(listOf("x", "y"), listOf("x" to "y")), DiagramLayout.place(listOf("x", "y"), listOf("x" to "y"), before))
    }

    @Test fun aCardKeepsItsDiagramPlacementWhileTheDiagramIsThere() {
        val key = SurfaceLocalState.viewKey("diagram", "")
        val state = SurfaceLocalState().placed(key, DiagramLayout.place(ids, edges))
        assertEquals(state, state.rebased(obj("{}"), setOf("root", "diagram")))
        assertTrue(state.rebased(obj("{}"), setOf("root")).isEmpty)
    }

    @Test fun aLargeDiagramIsListedWithItsLinksByLabel() {
        val rows = DiagramOutline.rows(
            listOf("a" to "Commit", "b" to "Build", "c" to "Canary", "d" to "Docs"),
            listOf(DiagramOutline.Edge("a", "b"), DiagramOutline.Edge("b", "c"), DiagramOutline.Edge("a", "c", directed = false), DiagramOutline.Edge("a", "b"), DiagramOutline.Edge("b", "gone")),
        )
        assertEquals(listOf("Commit", "Build", "Canary", "Docs"), rows.map { it.label })
        assertEquals(listOf("Build", "Canary"), rows[0].to)
        assertEquals(emptyList<String>(), rows[0].from)
        assertEquals(listOf("Canary"), rows[1].to)
        assertEquals(listOf("Commit"), rows[1].from)
        // The undirected edge is listed from both ends, and is nobody's "from".
        assertEquals(listOf("Commit"), rows[2].to)
        assertEquals(listOf("Build"), rows[2].from)
        assertEquals("Build. Links to Canary. Linked from Commit.", rows[1].spoken)
        assertEquals("Docs.", rows[3].spoken)
        assertEquals("55 nodes, 1 link", DiagramOutline.counts(55, 1))
    }
}
