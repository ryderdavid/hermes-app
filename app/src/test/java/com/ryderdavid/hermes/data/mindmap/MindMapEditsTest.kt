package com.ryderdavid.hermes.data.mindmap

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class MindMapEditsTest {
    private fun sample(): MindMap = MindMap(
        MindNode("r", "Root", children = listOf(
            MindNode("a", "A", children = listOf(MindNode("a1", "A1"), MindNode("a2", "A2"))),
            MindNode("b", "B"),
            MindNode("c", "C", side = MindSide.Left, children = listOf(MindNode("c1", "C1"))),
        )),
    )

    private fun outline(n: MindNode): String = n.text + (if (n.folded) "*" else "") + if (n.children.isEmpty()) "" else n.children.joinToString(",", "(", ")") { outline(it) }

    @Test fun addChildAppendsAndUnfolds() {
        val h = MindMapHistory(sample())
        h.apply(MindMapEdit.SetFolded("a", true))
        assertTrue(h.apply(MindMapEdit.AddChild("a", "new", "N")))
        assertEquals("Root(A(A1,A2,N),B,C(C1))", outline(h.map.root))
        assertFalse(h.map.find("a")!!.folded)
        h.apply(MindMapEdit.AddChild("a", "first", "F", index = 0))
        assertEquals("F", h.map.find("a")!!.children[0].text)
    }

    @Test fun addSiblingGoesRightAfterAndRootGetsAChild() {
        val h = MindMapHistory(sample())
        h.apply(MindMapEdit.AddSibling("a1", "s", "S"))
        assertEquals("Root(A(A1,S,A2),B,C(C1))", outline(h.map.root))
        h.apply(MindMapEdit.AddSibling("r", "rs", "RS"))
        assertEquals("RS", h.map.root.children.last().text)
        // A sibling of a pinned first-level branch stays on its side.
        h.apply(MindMapEdit.AddSibling("c", "c-sib", "C2"))
        assertEquals(MindSide.Left, h.map.find("c-sib")!!.side)
    }

    @Test fun editTextAndNoOpEditsAreNotRecorded() {
        val h = MindMapHistory(sample())
        assertTrue(h.apply(MindMapEdit.SetText("b", "Bee [[Link]]")))
        assertEquals("Bee [[Link]]", h.map.find("b")!!.text)
        assertFalse(h.apply(MindMapEdit.SetText("b", "Bee [[Link]]")))
        assertFalse(h.apply(MindMapEdit.SetText("missing", "x")))
        assertFalse(h.apply(MindMapEdit.Delete("r")))
        h.undo()
        assertFalse(h.canUndo)
    }

    @Test fun deleteRemovesTheSubtree() {
        val h = MindMapHistory(sample())
        h.apply(MindMapEdit.Delete("a"))
        assertEquals("Root(B,C(C1))", outline(h.map.root))
        assertNull(h.map.find("a1"))
    }

    @Test fun moveReparentsAndRefusesCycles() {
        val h = MindMapHistory(sample())
        assertTrue(h.apply(MindMapEdit.Move("a1", "b")))
        assertEquals("Root(A(A2),B(A1),C(C1))", outline(h.map.root))
        assertFalse("into its own subtree", h.apply(MindMapEdit.Move("a", "a2")))
        assertFalse("into itself", h.apply(MindMapEdit.Move("a", "a")))
        assertFalse("the root does not move", h.apply(MindMapEdit.Move("r", "a")))
        // Leaving the first level drops the side; arriving there takes the given one.
        h.apply(MindMapEdit.Move("c", "a"))
        assertNull(h.map.find("c")!!.side)
        h.apply(MindMapEdit.Move("c1", "r", 0, MindSide.Left))
        assertEquals("C1", h.map.root.children[0].text)
        assertEquals(MindSide.Left, h.map.find("c1")!!.side)
    }

    @Test fun reorderAmongSiblings() {
        val h = MindMapHistory(sample())
        h.apply(MindMapEdit.reorder(h.map, "a", 1)!!)
        assertEquals("Root(B,A(A1,A2),C(C1))", outline(h.map.root))
        h.apply(MindMapEdit.reorder(h.map, "c", -2)!!)
        assertEquals("Root(C(C1),B,A(A1,A2))", outline(h.map.root))
        assertEquals("reordering keeps a pinned side", MindSide.Left, h.map.find("c")!!.side)
        assertNull(MindMapEdit.reorder(h.map, "c", -1))
        assertNull(MindMapEdit.reorder(h.map, "a", 1))
        // Dropping between siblings: the index counts the list before the move.
        h.apply(MindMapEdit.Move("c", "r", 3, keepSide = true))
        assertEquals("Root(B,A(A1,A2),C(C1))", outline(h.map.root))
        assertFalse("dropping where it already is changes nothing", h.apply(MindMapEdit.Move("b", "r", 1, keepSide = true)))
        assertFalse(h.apply(MindMapEdit.Move("b", "r", 0, keepSide = true)))
    }

    @Test fun indentAndOutdent() {
        val h = MindMapHistory(sample())
        h.apply(MindMapEdit.indent(h.map, "b")!!)
        assertEquals("Root(A(A1,A2,B),C(C1))", outline(h.map.root))
        assertNull("the first child has nothing above it", MindMapEdit.indent(h.map, "a"))
        h.apply(MindMapEdit.outdent(h.map, "a2")!!)
        assertEquals("Root(A(A1,B),A2,C(C1))", outline(h.map.root))
        assertNull("first-level nodes cannot leave the root", MindMapEdit.outdent(h.map, "a"))
        // Outdenting to the first level lands beside the old parent, on its side.
        h.apply(MindMapEdit.outdent(h.map, "c1")!!)
        assertEquals("Root(A(A1,B),A2,C,C1)", outline(h.map.root))
        assertEquals(MindSide.Left, h.map.find("c1")!!.side)
    }

    @Test fun foldAndSide() {
        val h = MindMapHistory(sample())
        assertTrue(h.apply(MindMapEdit.SetFolded("a", true)))
        assertFalse("a leaf cannot fold", h.apply(MindMapEdit.SetFolded("b", true)))
        assertTrue(h.apply(MindMapEdit.SetSide("b", MindSide.Left)))
        assertFalse("only first-level branches have a side", h.apply(MindMapEdit.SetSide("a1", MindSide.Left)))
        assertTrue(h.apply(MindMapEdit.SetSide("c", null)))
        assertEquals("Root(A*(A1,A2),B,C(C1))", outline(h.map.root))
    }

    @Test fun undoAndRedoWalkTheWholeStack() {
        val start = sample()
        val h = MindMapHistory(start)
        val edits = listOf(
            MindMapEdit.AddChild("b", "b1", "B1"),
            MindMapEdit.SetText("b1", "B-one"),
            MindMapEdit.Move("b1", "a", 0),
            MindMapEdit.SetFolded("a", true),
            MindMapEdit.Delete("c"),
            MindMapEdit.SetSide("b", MindSide.Left),
        )
        val states = arrayListOf(start)
        for (e in edits) { assertTrue(h.apply(e)); states += h.map }
        for (i in edits.indices.reversed()) {
            assertTrue(h.undo())
            assertSame(states[i], h.map)
        }
        assertFalse(h.canUndo)
        assertFalse(h.undo())
        for (i in edits.indices) {
            assertTrue(h.redo())
            assertSame(states[i + 1], h.map)
        }
        assertFalse(h.canRedo)
        // A new edit after undo clears redo.
        h.undo(); h.undo()
        h.apply(MindMapEdit.SetText("a", "A!"))
        assertFalse(h.canRedo)
    }

    @Test fun mergedEditsUndoAsOneAndDiscardForgets() {
        val h = MindMapHistory(sample())
        h.apply(MindMapEdit.AddChild("b", "n", ""))
        h.apply(MindMapEdit.SetText("n", "typed"), merge = true)
        assertEquals("typed", h.map.find("n")!!.text)
        h.undo()
        assertNull("one step takes back the node and its text", h.map.find("n"))
        h.redo()
        assertEquals("typed", h.map.find("n")!!.text)

        h.apply(MindMapEdit.AddChild("b", "empty", ""))
        assertTrue(h.discardLast())
        assertNull(h.map.find("empty"))
        assertFalse("a discarded edit cannot be redone", h.canRedo)
    }

    @Test fun editsShareUntouchedSubtrees() {
        val before = sample()
        val after = MindMapEdit.SetText("a1", "changed").apply(before)
        assertSame(before.find("b"), after.find("b"))
        assertSame(before.find("c"), after.find("c"))
        assertSame(before.find("a2"), after.find("a2"))
    }

    @Test fun batchIsOneStep() {
        val h = MindMapHistory(sample())
        h.apply(MindMapEdit.Batch(listOf(MindMapEdit.AddChild("b", "x", "X"), MindMapEdit.AddChild("b", "y", "Y")), "Add all"))
        assertEquals("Root(A(A1,A2),B(X,Y),C(C1))", outline(h.map.root))
        h.undo()
        assertEquals("Root(A(A1,A2),B,C(C1))", outline(h.map.root))
    }

    @Test fun pathsAndDepths() {
        val m = sample()
        assertEquals(listOf("r", "a", "a2"), m.pathTo("a2").map { it.id })
        assertEquals(2, m.depthOf("a2"))
        assertEquals("a", m.parentOf("a2")!!.id)
        assertNull(m.parentOf("r"))
        assertEquals(7, m.nodeCount)
    }
}
