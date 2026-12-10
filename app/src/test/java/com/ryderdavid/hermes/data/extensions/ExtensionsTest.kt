package com.ryderdavid.hermes.data.extensions

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ExtensionsTest {
    private fun rules(json: String, vars: Map<String, String> = emptyMap()): List<CompiledLinkRule> {
        val ext = Extension(ExtensionParser.parse(json), builtIn = false)
        return compileLinkRules(listOf(ext to vars))
    }

    private val beads = """{"id":"t.beads","name":"Beads","links":[{"id":"issue","pattern":"\\b(?:{{prefixes}})-[a-z0-9]{2,8}(?:\\.[0-9]{1,3})?\\b","prompt":"Show me issue {{0}}."}]}"""
    private val wiki = """{"id":"t.wiki","name":"Wiki","links":[{"id":"w","pattern":"\\[\\[([^\\]\\[|#\\n]{1,120})(?:\\|([^\\]\\[\\n]{1,120}))?\\]\\]","url":"obsidian://open?vault={{vault}}&file={{1}}","text":["{{2}}","{{1}}"]}]}"""

    @Test fun `every pack shipped with the app parses`() {
        val dir = listOf("src/main/assets/extensions", "app/src/main/assets/extensions").map(::File).first { it.isDirectory }
        val packs = dir.listFiles { f -> f.name.endsWith(".json") }!!.map { ExtensionParser.parse(it.readText()) }
        assertEquals(10, packs.size)
        assertEquals(packs.size, packs.map { it.id }.distinct().size)
        // Every link pattern compiles with the pack's default values.
        packs.forEach { m ->
            val vars = m.variables.associate { it.id to it.default }
            assertEquals(m.links.size, compileLinkRules(listOf(Extension(m, true) to vars)).size)
        }
    }

    @Test fun `a manifest is refused with a reason a person can act on`() {
        assertThrows(ExtensionException::class.java) { ExtensionParser.parse("not json") }
        assertThrows(ExtensionException::class.java) { ExtensionParser.parse("""{"id":"Bad Id","name":"x"}""") }
        assertThrows(ExtensionException::class.java) { ExtensionParser.parse("""{"id":"ok.id","name":""}""") }
        val scheme = assertThrows(ExtensionException::class.java) {
            ExtensionParser.parse("""{"id":"ok.id","name":"x","links":[{"id":"l","pattern":"a","url":"javascript:alert(1)"}]}""")
        }
        assertTrue(scheme.message!!.contains("javascript"))
        assertThrows(ExtensionException::class.java) { ExtensionParser.parse("""{"id":"ok.id","name":"x","links":[{"id":"l","pattern":"a","url":"intent://x"}]}""") }
        assertThrows(ExtensionException::class.java) { ExtensionParser.parse("""{"id":"ok.id","name":"x","links":[{"id":"l","pattern":"a"}]}""") }
        assertThrows(ExtensionException::class.java) { ExtensionParser.parse("""{"id":"ok.id","name":"x","starters":[{"id":"s","label":"S","prompt":""}]}""") }
        assertThrows(ExtensionException::class.java) { ExtensionParser.parse("x".repeat(ExtensionParser.MAX_BYTES + 1)) }
    }

    @Test fun `templates fill known slots and blank the rest`() {
        assertEquals("Goal: ship. ", renderTemplate("Goal: {{goal}}. {{missing}}", mapOf("goal" to "ship")))
        assertEquals("a%20b%26c", renderTemplate("{{v}}", mapOf("v" to "a b&c"), encode = true))
    }

    @Test fun `an empty query value is dropped from a link`() {
        assertEquals("obsidian://open?file=My%20note", renderUrl("obsidian://open?vault={{vault}}&file={{1}}", mapOf("vault" to "", "1" to "My note")))
        assertEquals("obsidian://open?vault=Main&file=N", renderUrl("obsidian://open?vault={{vault}}&file={{1}}", mapOf("vault" to "Main", "1" to "N")))
    }

    @Test fun `issue ids become prompt links`() {
        val out = linkify("See hc-ptd and bd-a1b.2, not pre-set.", rules(beads, mapOf("prefixes" to "hc|bd")))
        assertTrue(out.startsWith("See [hc-ptd]($PROMPT_LINK_SCHEME"))
        assertTrue(out.contains("[bd-a1b.2]("))
        assertTrue(out.endsWith(", not pre-set."))
        val target = Regex("\\[hc-ptd]\\(([^)]+)\\)").find(out)!!.groupValues[1]
        assertEquals("Show me issue hc-ptd.", promptFromLink(target))
        assertNull(promptFromLink("https://example.com"))
    }

    @Test fun `code and existing links are left alone`() {
        val r = rules(beads, mapOf("prefixes" to "hc"))
        assertEquals("Run `bd show hc-ptd` now", linkify("Run `bd show hc-ptd` now", r))
        val fenced = "```\nbd close hc-ptd\n```\n"
        assertEquals(fenced, linkify(fenced, r))
        assertEquals("[hc-ptd](https://x.test/hc-ptd)", linkify("[hc-ptd](https://x.test/hc-ptd)", r))
        assertEquals("https://x.test/issues/hc-ptd", linkify("https://x.test/issues/hc-ptd", r))
        // After the fence the text is linked again.
        assertTrue(linkify(fenced + "then hc-abc", r).contains("[hc-abc]("))
    }

    @Test fun `a wikilink reads as its alias or its note name`() {
        val r = rules(wiki, mapOf("vault" to ""))
        assertEquals("see [Hermes UI](obsidian://open?file=Hermes%20UI).", linkify("see [[Hermes UI]].", r))
        assertEquals("[how I work](obsidian://open?file=Agent%20flows)", linkify("[[Agent flows|how I work]]", r))
        assertEquals("[N](obsidian://open?vault=Main&file=N)", linkify("[[N]]", rules(wiki, mapOf("vault" to "Main"))))
    }

    @Test fun `a pattern that does not compile is dropped, not fatal`() {
        val bad = """{"id":"t.bad","name":"Bad","links":[{"id":"l","pattern":"(unclosed","prompt":"x"}]}"""
        assertTrue(rules(bad).isEmpty())
        assertEquals("text", linkify("text", rules(bad)))
    }

    @Test fun `a reply action can quote the reply's opening words`() {
        val v = replyValues("First line.\n\nSecond \"quoted\" line that goes on. " + "word ".repeat(60))
        assertTrue(v.getValue("excerpt").length <= 141)
        assertTrue(v.getValue("excerpt").endsWith("…"))
        assertTrue('"' !in v.getValue("excerpt"))
        assertTrue(v.getValue("reply").startsWith("First line."))
    }
}
