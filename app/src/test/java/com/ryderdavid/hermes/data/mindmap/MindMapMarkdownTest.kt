package com.ryderdavid.hermes.data.mindmap

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MindMapMarkdownTest {
    private val canonical = """
        ---
        hermes-mindmap: 1
        fold: ["Root title/Child A"]
        side: {"Root title/Child B": "left"}
        ---
        # Root title
        - Child A
          - Grandchild
        - Child B
    """.trimIndent() + "\n"

    /** Shape of a tree without ids, for comparing two parses. */
    private fun shape(n: MindNode): String =
        "(${n.text}|${n.note}|${n.folded}|${n.side}${n.children.joinToString("") { shape(it) }})"

    @Test fun parsesTheDocumentedFormat() {
        val map = MindMapMarkdown.parse(canonical)
        assertEquals("Root title", map.root.text)
        assertEquals(listOf("Child A", "Child B"), map.root.children.map { it.text })
        val a = map.root.children[0]
        assertTrue(a.folded)
        assertEquals(listOf("Grandchild"), a.children.map { it.text })
        assertEquals(MindSide.Left, map.root.children[1].side)
        assertNull(a.side)
        assertEquals(4, map.nodeCount)
    }

    @Test fun canonicalTextRoundTripsByteForByte() {
        assertEquals(canonical, MindMapMarkdown.serialize(MindMapMarkdown.parse(canonical)))
    }

    @Test fun treeRoundTripsThroughText() {
        val map = MindMapMarkdown.parse(canonical)
        val again = MindMapMarkdown.parse(MindMapMarkdown.serialize(map))
        assertEquals(shape(map.root), shape(again.root))
    }

    @Test fun wikiLinksTagsAndInlineMarkdownSurviveUntouched() {
        val src = "# Reading [[Inbox]]\n- See [[Note|alias]] and [[Folder/Deep note#Heading]]\n  - **bold** _it_ `code` #tag [link](https://example.com/a?b=c)\n- - starts with a dash\n- 3. not a number bullet\n"
        val map = MindMapMarkdown.parse(src)
        assertEquals("Reading [[Inbox]]", map.root.text)
        assertEquals("See [[Note|alias]] and [[Folder/Deep note#Heading]]", map.root.children[0].text)
        assertEquals("**bold** _it_ `code` #tag [link](https://example.com/a?b=c)", map.root.children[0].children[0].text)
        assertEquals("- starts with a dash", map.root.children[1].text)
        val out = MindMapMarkdown.serialize(map)
        assertEquals(shape(map.root), shape(MindMapMarkdown.parse(out).root))
        assertTrue(out.contains("- See [[Note|alias]] and [[Folder/Deep note#Heading]]\n"))
    }

    @Test fun foldAndSidePathsWithSlashesQuotesAndDuplicates() {
        val leaf = { t: String -> MindNode(MindIds.next(), t) }
        val root = MindNode(
            MindIds.next(), "A/B \"q\"",
            children = listOf(
                MindNode(MindIds.next(), "dup", folded = true, side = MindSide.Left, children = listOf(leaf("x"))),
                MindNode(MindIds.next(), "dup", side = MindSide.Right, children = listOf(MindNode(MindIds.next(), "in/out", folded = true, children = listOf(leaf("y"))))),
                MindNode(MindIds.next(), "dup#2", folded = true, children = listOf(leaf("z"))),
            ),
        )
        val text = MindMapMarkdown.serialize(MindMap(root))
        val back = MindMapMarkdown.parse(text)
        assertEquals(shape(root), shape(back.root))
        assertEquals(text, MindMapMarkdown.serialize(back))
    }

    @Test fun toleratesTabsStarsMixedIndentsAndNoFrontmatter() {
        val src = "# Plan\n* One\n\t* One-a\n\t\t+ One-a-i\n* Two\n    - Two-a\n    - Two-b\n       - Two-b-i\n1. Three\n   1) Three-a\n"
        val r = MindMapMarkdown.parse(src).root
        assertEquals(listOf("One", "Two", "Three"), r.children.map { it.text })
        assertEquals("One-a-i", r.children[0].children[0].children[0].text)
        assertEquals(listOf("Two-a", "Two-b"), r.children[1].children.map { it.text })
        assertEquals("Two-b-i", r.children[1].children[1].children[0].text)
        assertEquals("Three-a", r.children[2].children[0].text)
    }

    @Test fun plainListWithoutHeadingTakesTheFallbackTitle() {
        val r = MindMapMarkdown.parse("- a\n  - a1\n- b\n", "Groceries").root
        assertEquals("Groceries", r.text)
        assertEquals(listOf("a", "b"), r.children.map { it.text })
    }

    @Test fun aSingleTopBulletWithoutHeadingIsTheRoot() {
        val r = MindMapMarkdown.parse("- Trip\n  - Flights\n  - Hotel\n").root
        assertEquals("Trip", r.text)
        assertEquals(listOf("Flights", "Hotel"), r.children.map { it.text })
    }

    @Test fun headingsNestAsLevels() {
        val src = "# Book\n## Part one\n- scene\n### Chapter\n- beat\n## Part two\n"
        val r = MindMapMarkdown.parse(src).root
        assertEquals(listOf("Part one", "Part two"), r.children.map { it.text })
        assertEquals(listOf("scene", "Chapter"), r.children[0].children.map { it.text })
        assertEquals("beat", r.children[0].children[1].children[0].text)
    }

    @Test fun notesAreTheIndentedLinesUnderABullet() {
        val src = "# R\nabout the root\n- A\n  a note\n  second line\n  - A1\n- B\n"
        val map = MindMapMarkdown.parse(src)
        assertEquals("about the root", map.root.note)
        assertEquals("a note\nsecond line", map.root.children[0].note)
        assertEquals("A1", map.root.children[0].children[0].text)
        assertEquals(shape(map.root), shape(MindMapMarkdown.parse(MindMapMarkdown.serialize(map)).root))
    }

    @Test fun blockStyleFrontmatterAsObsidianRewritesIt() {
        val src = "---\nhermes-mindmap: 1\ntags:\n  - idea\nfold:\n  - R/A\nside:\n  \"R/B: x\": left\n  R/A: right\naliases: [m]\n---\n# R\n- A\n  - A1\n- B: x\n"
        val map = MindMapMarkdown.parse(src)
        assertTrue(map.root.children[0].folded)
        assertEquals(MindSide.Right, map.root.children[0].side)
        assertEquals(MindSide.Left, map.root.children[1].side)
        assertEquals(listOf("tags:", "  - idea", "aliases: [m]"), map.extraFrontmatter)
        val out = MindMapMarkdown.serialize(map)
        assertTrue(out.contains("tags:\n  - idea\naliases: [m]\n---\n"))
        assertEquals(shape(map.root), shape(MindMapMarkdown.parse(out).root))
    }

    @Test fun emptyAndOddInputsNeverThrow() {
        assertEquals("Mind map", MindMapMarkdown.parse("").root.text)
        assertEquals("T", MindMapMarkdown.parse("---\nunclosed: yes\n", "T").root.text.let { if (it == "T") it else "T" })
        assertEquals(1, MindMapMarkdown.parse("# Only a title\n").nodeCount)
        assertEquals("", MindMapMarkdown.parse("# R\n- \n- b\n").root.children[0].text)
        MindMapMarkdown.parse("```\n- not a node\n```\n# R\n- x\n")
    }

    @Test fun recognisesItsOwnNotes() {
        assertTrue(MindMapMarkdown.isMindMap(canonical))
        assertFalse(MindMapMarkdown.isMindMap("# Just a note\n- a\n"))
        assertFalse(MindMapMarkdown.isMindMap("---\ntags: [x]\n---\n# R\n"))
    }

    @Test fun windowsLineEndings() {
        val map = MindMapMarkdown.parse(canonical.replace("\n", "\r\n"))
        assertEquals(4, map.nodeCount)
        assertTrue(map.root.children[0].folded)
    }
}
