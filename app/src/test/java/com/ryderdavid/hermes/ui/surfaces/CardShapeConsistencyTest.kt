package com.ryderdavid.hermes.ui.surfaces

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A Material card draws its outline with its own `shape` (medium by default). Clipping the card to a
 * different shape cuts the outline off at the corners, so every card that clips must pass the same
 * shape to the card itself.
 */
class CardShapeConsistencyTest {
    private val cardCall = Regex("""\b(OutlinedCard|ElevatedCard|Card)\(""")
    private val clip = Regex("""\.clip\(([^()]+)\)""")

    /** The argument text of the call whose opening paren is at [open], or null if unbalanced. */
    private fun argsOf(src: String, open: Int): String? {
        var depth = 0
        for (i in open until src.length) {
            when (src[i]) {
                '(' -> depth++
                ')' -> if (--depth == 0) return src.substring(open + 1, i)
            }
        }
        return null
    }

    internal fun mismatches(src: String): List<String> = cardCall.findAll(src).mapNotNull { m ->
        // The parenthesised arguments only: a trailing content lambda is outside them.
        val head = argsOf(src, m.range.last) ?: return@mapNotNull null
        val clipped = clip.find(head)?.groupValues?.get(1)?.trim() ?: return@mapNotNull null
        val shape = Regex("""\bshape\s*=\s*([^,\n]+)""").find(head)?.groupValues?.get(1)?.trim()
        if (shape == clipped) null else "${m.value} clipped to $clipped but outlined with ${shape ?: "its default shape"}"
    }.toList()

    @Test fun detectsAClipThatDiffersFromTheOutline() {
        val bad = """OutlinedCard(modifier.clip(MaterialTheme.shapes.large), colors = c) { Text("x") }"""
        assertTrue(mismatches(bad).isNotEmpty())
        val good = """OutlinedCard(modifier.clip(s).clickable(onClick = {}), shape = s, colors = c) { Text("x") }"""
        assertTrue(mismatches(good).isEmpty())
    }

    @Test fun cardsInTheAppClipToTheirOwnOutline() {
        val root = File("src/main/java")
        assertTrue("source root not found from ${File(".").absolutePath}", root.isDirectory)
        val found = root.walkTopDown().filter { it.extension == "kt" }.flatMap { f ->
            mismatches(f.readText()).map { "${f.path}: $it" }
        }.toList()
        assertTrue(found.joinToString("\n"), found.isEmpty())
    }
}
