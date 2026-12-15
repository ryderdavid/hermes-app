package com.ryderdavid.hermes.data.mindmap

import kotlin.math.abs
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class MindMapLayoutTest {
    private val spacing = LayoutSpacing(sibling = 8f, cousin = 16f, level = 48f)

    /** Sizes vary with the text, like wrapped labels: 40..240 wide, 1..4 lines tall. */
    private fun size(n: MindNode): NodeSize {
        val h = n.text.hashCode()
        return NodeSize(40f + (abs(h) % 200), 24f + 18f * (abs(h / 7) % 4))
    }

    private fun randomTree(rnd: Random, count: Int, maxKids: Int = 6): MindNode {
        class M(val text: String) { val kids = ArrayList<M>(); var folded = false }
        val root = M("root")
        val all = arrayListOf(root)
        repeat(count - 1) { i ->
            var parent = all[rnd.nextInt(all.size)]
            var guard = 0
            while (parent.kids.size >= maxKids && guard++ < 50) parent = all[rnd.nextInt(all.size)]
            val n = M("node $i ${rnd.nextInt(100000)}")
            parent.kids += n
            all += n
        }
        fun build(m: M): MindNode = MindNode(MindIds.next(), m.text, children = m.kids.map(::build))
        return build(root)
    }

    private fun assertNoOverlap(r: MindMapLayoutResult) {
        // Sweep by x; compare each box only with boxes that can overlap it in x.
        val sorted = r.nodes.sortedBy { it.x }
        for (i in sorted.indices) {
            val a = sorted[i]
            var j = i + 1
            while (j < sorted.size && sorted[j].x < a.right - 0.01f) {
                val b = sorted[j]
                val overlapY = a.y < b.bottom - 0.01f && b.y < a.bottom - 0.01f
                assertTrue("${a.node.text} overlaps ${b.node.text}", !overlapY)
                j++
            }
        }
    }

    @Test fun noTwoBoxesOverlapInRandomTrees() {
        val rnd = Random(42)
        repeat(60) { round ->
            val tree = randomTree(rnd, 2 + rnd.nextInt(180), maxKids = 1 + rnd.nextInt(8))
            for (two in listOf(true, false)) {
                val r = MindMapLayout.layout(tree, ::size, two, spacing)
                assertEquals("round $round", tree.size, r.nodes.size)
                assertNoOverlap(r)
            }
        }
    }

    @Test fun parentIsCentredOnItsChildrenAndGapsHold() {
        val rnd = Random(7)
        repeat(30) {
            val tree = randomTree(rnd, 120)
            val r = MindMapLayout.layout(tree, ::size, twoSided = false, spacing)
            for (p in r.nodes) {
                val kids = p.node.children.mapNotNull { r[it.id] }
                if (kids.isEmpty()) continue
                val mid = (kids.first().y + kids.last().bottom) / 2f
                assertEquals("parent ${p.node.text} centred", mid, p.centerY, 0.05f)
                for (k in kids) assertEquals("child starts one level gap from its parent", p.right + spacing.level, k.x, 0.01f)
                for (i in 1 until kids.size) {
                    assertTrue("siblings in order with at least the sibling gap", kids[i].y - kids[i - 1].bottom >= spacing.sibling - 0.05f)
                }
            }
        }
    }

    @Test fun childrenAreNotSnappedToColumns() {
        val a = MindNode("a", "short", children = listOf(MindNode("a1", "x")))
        val b = MindNode("b", "a much, much longer label than its sibling has", children = listOf(MindNode("b1", "y")))
        val r = MindMapLayout.layout(MindNode("r", "root", children = listOf(a, b)), { NodeSize(it.text.length * 8f, 30f) }, false, spacing)
        assertTrue(r["b1"]!!.x > r["a1"]!!.x + 100f)
    }

    @Test fun rootIsCentredOnTheOrigin() {
        val r = MindMapLayout.layout(randomTree(Random(3), 80), ::size, true, spacing)
        val root = r.nodes.first()
        assertEquals(0f, root.centerX, 0.01f)
        assertEquals(0f, root.centerY, 0.01f)
        assertNull(root.parentId)
    }

    @Test fun twoSidedSplitsRoughlyInHalfAndMirrors() {
        val kids = (0 until 10).map { i -> MindNode("k$i", "k$i", children = (0 until 3).map { MindNode("k$i-$it", "leaf") }) }
        val root = MindNode("r", "root", children = kids)
        val r = MindMapLayout.layout(root, { NodeSize(80f, 30f) }, true, spacing)
        val right = kids.filter { r[it.id]!!.side == MindSide.Right }
        val left = kids.filter { r[it.id]!!.side == MindSide.Left }
        assertEquals(5, right.size)
        assertEquals(5, left.size)
        // The right is filled first, in order.
        assertEquals(listOf("k0", "k1", "k2", "k3", "k4"), right.map { it.id })
        val rootBox = r["r"]!!
        for (k in right) assertEquals(rootBox.right + spacing.level, r[k.id]!!.x, 0.01f)
        for (k in left) assertEquals(rootBox.x - spacing.level, r[k.id]!!.right, 0.01f)
        // Equal sides are mirror images.
        assertEquals(-r.left, r.right, 0.01f)
        for (n in r.nodes) if (n.depth > 0) assertEquals(n.side == MindSide.Left, n.centerX < 0)
        // Grandchildren hang off the outer edge.
        val lk = r[left.first().id]!!
        assertEquals(lk.x - spacing.level, r[left.first().children[0].id]!!.right, 0.01f)
        assertNoOverlap(r)
    }

    @Test fun explicitSideWins() {
        val kids = (0 until 6).map { MindNode("k$it", "k$it", side = if (it == 0) MindSide.Left else if (it == 5) MindSide.Right else null) }
        val r = MindMapLayout.layout(MindNode("r", "root", children = kids), { NodeSize(80f, 30f) }, true, spacing)
        assertEquals(MindSide.Left, r["k0"]!!.side)
        assertEquals(MindSide.Right, r["k5"]!!.side)
        // One-sided mode ignores sides: everything goes right.
        val one = MindMapLayout.layout(MindNode("r", "root", children = kids), { NodeSize(80f, 30f) }, false, spacing)
        assertTrue(one.nodes.all { it.side == MindSide.Right })
    }

    @Test fun foldedNodesAreLeaves() {
        val folded = MindNode("f", "folded", folded = true, children = listOf(MindNode("h1", "hidden"), MindNode("h2", "hidden")))
        val open = MindNode("o", "open", children = listOf(MindNode("v", "visible")))
        val r = MindMapLayout.layout(MindNode("r", "root", children = listOf(folded, open)), { NodeSize(80f, 30f) }, false, spacing)
        assertEquals(setOf("r", "f", "o", "v"), r.nodes.map { it.id }.toSet())
        assertNull(r["h1"])
        // With nothing shown under it, the folded node takes one row: the next sibling sits one gap below.
        assertEquals(r["f"]!!.bottom + spacing.sibling, r["o"]!!.y, 0.01f)
    }

    @Test fun branchIndexFollowsTheFirstLevelNode() {
        val tree = randomTree(Random(11), 60)
        val r = MindMapLayout.layout(tree, ::size, true, spacing)
        fun check(n: MindNode, branch: Int) {
            assertEquals(branch, r[n.id]!!.branch)
            n.children.forEach { check(it, branch) }
        }
        assertEquals(-1, r[tree.id]!!.branch)
        tree.children.forEachIndexed { i, c -> check(c, i) }
    }

    @Test fun aThousandNodesLayOutWellInsideAFrame() {
        val tree = randomTree(Random(1), 1000)
        assertEquals(1000, tree.size)
        // Sizes come from a table, as on screen where text is measured once and cached.
        val table = HashMap<String, NodeSize>()
        tree.walk { table[it.id] = size(it) }
        val sizes = { n: MindNode -> table.getValue(n.id) }
        repeat(300) { MindMapLayout.layout(tree, sizes, true, spacing) }
        val times = LongArray(200) {
            val t = System.nanoTime()
            MindMapLayout.layout(tree, sizes, true, spacing)
            System.nanoTime() - t
        }.sorted()
        val medianMs = times[times.size / 2] / 1e6
        val p90Ms = times[times.size * 9 / 10] / 1e6
        println("layout of 1000 nodes: median %.3f ms, p90 %.3f ms".format(medianMs, p90Ms))
        assertTrue("median $medianMs ms", medianMs < 8.0)
        assertNoOverlap(MindMapLayout.layout(tree, sizes, true, spacing))
    }

    @Test fun timeGrowsLinearly() {
        // The fastest of many runs, not the median: background load (parallel Gradle builds on the
        // Mac) only ever adds time, so the minimum is the closest to the layout's real cost.
        fun fastest(count: Int): Double {
            val tree = randomTree(Random(5), count)
            val table = HashMap<String, NodeSize>()
            tree.walk { table[it.id] = size(it) }
            val sizes = { n: MindNode -> table.getValue(n.id) }
            repeat(60) { MindMapLayout.layout(tree, sizes, true, spacing) }
            return LongArray(60) {
                val t = System.nanoTime()
                MindMapLayout.layout(tree, sizes, true, spacing)
                System.nanoTime() - t
            }.min() / 1e6
        }
        // Four times the nodes: linear is ~4x, quadratic ~16x. Sizes stay large enough that a
        // single run is milliseconds, not microseconds of timer noise. A loaded machine gets
        // three tries; a quadratic layout fails all three.
        var last = ""
        repeat(3) {
            val small = fastest(4000)
            val big = fastest(16000)
            last = "4000: $small ms, 16000: $big ms"
            println("layout: $last")
            if (big < small * 10) return
        }
        fail(last)
    }

    @Test fun deepChainsAndWideFansWork() {
        var chain = MindNode("c300", "leaf")
        for (i in 299 downTo 0) chain = MindNode("c$i", "n$i", children = listOf(chain))
        assertEquals(301, MindMapLayout.layout(chain, ::size, true, spacing).nodes.size)
        val fan = MindNode("r", "root", children = (0 until 500).map { MindNode("f$it", "f$it") })
        assertNoOverlap(MindMapLayout.layout(fan, ::size, true, spacing))
    }

    @Test fun keptSidesWinOverBalanceButNotOverExplicitSides() {
        val kids = (0 until 6).map { MindNode("k$it", "k$it", side = if (it == 5) MindSide.Right else null) }
        val root = MindNode("r", "root", children = kids)
        val keep = mapOf("k0" to MindSide.Left, "k1" to MindSide.Left, "k5" to MindSide.Left)
        val r = MindMapLayout.layout(root, ::size, true, spacing, keep)
        assertEquals(MindSide.Left, r["k0"]!!.side)
        assertEquals(MindSide.Left, r["k1"]!!.side)
        assertEquals(MindSide.Right, r["k5"]!!.side)
        // The rest still fill what is left of the balance.
        assertTrue(r.nodes.count { it.depth == 1 && it.side == MindSide.Right } >= 2)
        assertNoOverlap(r)
        // One-sided layouts ignore kept sides.
        assertTrue(MindMapLayout.layout(root, ::size, false, spacing, keep).nodes.all { it.side == MindSide.Right })
    }
}
