package com.ryderdavid.hermes.data.mindmap

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

class MindMapExportTest {
    private val map = MindMap(
        MindNode("r", "Trip <2027> & \"plans\"", children = listOf(
            MindNode("a", "Flights", note = "book by\nMarch", children = listOf(MindNode("a1", "[[Airline notes]]"))),
            MindNode("b", "Hotel", folded = true, side = MindSide.Left, children = listOf(MindNode("b1", "Near the station"))),
        )),
    )

    @Test fun opmlIsWellFormedAndKeepsTheTree() {
        val text = MindMapExport.opml(map)
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(text.byteInputStream())
        assertEquals("opml", doc.documentElement.tagName)
        assertEquals("2.0", doc.documentElement.getAttribute("version"))
        assertEquals("Trip <2027> & \"plans\"", doc.getElementsByTagName("title").item(0).textContent)
        val body = doc.getElementsByTagName("body").item(0) as Element
        fun kids(e: Element) = (0 until e.childNodes.length).map { e.childNodes.item(it) }.filterIsInstance<Element>()
        val root = kids(body).single()
        assertEquals("Trip <2027> & \"plans\"", root.getAttribute("text"))
        assertEquals(listOf("Flights", "Hotel"), kids(root).map { it.getAttribute("text") })
        assertEquals("book by\nMarch", kids(root)[0].getAttribute("_note"))
        assertEquals("[[Airline notes]]", kids(kids(root)[0]).single().getAttribute("text"))
        assertEquals("folded branches are exported too", "Near the station", kids(kids(root)[1]).single().getAttribute("text"))
    }

    @Test fun canvasHasANodePerNodeAndAnEdgePerLink() {
        val layout = MindMapLayout.layout(MindMapExport.unfolded(map.root), { NodeSize(120f, 40f) }, twoSided = true)
        val json = Json.parseToJsonElement(MindMapExport.canvas(layout)).jsonObject
        val nodes = json["nodes"]!!.jsonArray.map { it.jsonObject }
        val edges = json["edges"]!!.jsonArray.map { it.jsonObject }
        assertEquals(5, nodes.size)
        assertEquals(4, edges.size)
        val byId = nodes.associateBy { it["id"]!!.jsonPrimitive.content }
        for (n in nodes) {
            assertEquals("text", n["type"]!!.jsonPrimitive.content)
            assertEquals(120, n["width"]!!.jsonPrimitive.int)
            assertEquals(40, n["height"]!!.jsonPrimitive.int)
            n["x"]!!.jsonPrimitive.int; n["y"]!!.jsonPrimitive.int
        }
        assertEquals("# Trip <2027> & \"plans\"", byId["r"]!!["text"]!!.jsonPrimitive.content)
        assertEquals("Flights\n\nbook by\nMarch", byId["a"]!!["text"]!!.jsonPrimitive.content)
        assertNull(byId["r"]!!["color"])
        assertEquals("1", byId["a1"]!!["color"]!!.jsonPrimitive.content)
        assertEquals("2", byId["b"]!!["color"]!!.jsonPrimitive.content)
        // Positions are the layout's.
        assertEquals(layout["a"]!!.x.toInt(), byId["a"]!!["x"]!!.jsonPrimitive.int)
        // Right branches leave the right side and enter on the left; left branches mirror that.
        val toA = edges.single { it["toNode"]!!.jsonPrimitive.content == "a" }
        assertEquals("r", toA["fromNode"]!!.jsonPrimitive.content)
        assertEquals("right", toA["fromSide"]!!.jsonPrimitive.content)
        assertEquals("left", toA["toSide"]!!.jsonPrimitive.content)
        val toB1 = edges.single { it["toNode"]!!.jsonPrimitive.content == "b1" }
        assertEquals("b", toB1["fromNode"]!!.jsonPrimitive.content)
        assertEquals("left", toB1["fromSide"]!!.jsonPrimitive.content)
        assertEquals("right", toB1["toSide"]!!.jsonPrimitive.content)
        assertEquals(edges.size, edges.map { it["id"]!!.jsonPrimitive.content }.toSet().size)
        assertTrue(byId["b1"]!!["x"]!!.jsonPrimitive.int < byId["b"]!!["x"]!!.jsonPrimitive.int)
    }

    @Test fun localStoreListsPutsGetsDeletesAndDetectsConflicts() = runTest {
        val dir = File(System.getProperty("java.io.tmpdir"), "mindmaps-test-${System.nanoTime()}")
        try {
            val store = LocalMindMapStore(dir)
            assertTrue(store.list().isEmpty())
            assertNull(store.get("Trip"))
            val v1 = MindMapMarkdown.serialize(map)
            val saved = store.put("Trip", v1) as MindMapPut.Saved
            assertEquals(mindMapHash(v1), saved.hash)
            assertEquals(v1, store.get("Trip")!!.content)
            val info = store.list().single()
            assertEquals("Trip", info.name)
            assertEquals("Trip <2027> & \"plans\"", info.title)
            assertEquals(5, info.nodeCount)
            assertEquals(saved.hash, info.hash)

            // A save from the version we hold goes through.
            val v2 = v1 + "- Food\n"
            val saved2 = store.put("Trip", v2, baseHash = saved.hash) as MindMapPut.Saved
            // A save from a stale version is refused and hands back what is stored.
            val conflict = store.put("Trip", v1 + "- Mine\n", baseHash = saved.hash) as MindMapPut.Conflict
            assertEquals(v2, conflict.current.content)
            assertEquals(saved2.hash, conflict.current.hash)
            assertEquals(v2, store.get("Trip")!!.content)
            // "Keep mine": saving on top of their hash wins.
            assertTrue(store.put("Trip", v1 + "- Mine\n", baseHash = conflict.current.hash) is MindMapPut.Saved)
            // A base hash for a note that does not exist yet just creates it.
            assertTrue(store.put("New", "# New\n", baseHash = "whatever") is MindMapPut.Saved)
            assertEquals(2, store.list().size)
            // A plain Markdown list dropped into the folder is listed too.
            File(dir, "Plain.md").writeText("- a\n- b\n")
            assertEquals(3, store.list().single { it.name == "Plain" }.nodeCount)

            store.delete("Trip")
            assertNull(store.get("Trip"))
            store.delete("Trip")
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun fileNamesAreSafeAndUnique() {
        assertEquals("a b c", mindMapFileName("a/b\\c"))
        assertEquals("Mind map", mindMapFileName("  //  "))
        assertEquals("Q3 plan", mindMapFileName("Q3: plan?"))
        assertEquals("Trip", uniqueMindMapName("Trip", listOf("Other")))
        assertEquals("Trip 3", uniqueMindMapName("Trip", listOf("trip", "Trip 2")))
    }

    @Test fun noAssistIsUnavailableAndSilent() = runTest {
        assertTrue(!NoMindMapAssist.available)
        assertTrue(NoMindMapAssist.expand("r", listOf("r"), emptyList(), emptyList()).isEmpty())
        assertNull(NoMindMapAssist.fromChat("s"))
    }
}
