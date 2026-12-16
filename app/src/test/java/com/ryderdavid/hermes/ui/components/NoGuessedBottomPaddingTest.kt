package com.ryderdavid.hermes.ui.components

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * No screen passes a guessed dock or action-button height as its list's bottom padding: the
 * frame supplies it ([bottomChromePadding]). Same check as
 * `rg "PaddingValues\([^)]*(96|104|120|136)\.dp" app/src/main` (unify-frame-and-dock).
 */
class NoGuessedBottomPaddingTest {
    @Test fun noGuessedDockPaddingsInMainSources() {
        val root = listOf(File("src/main"), File("app/src/main")).first { it.isDirectory }
        val pattern = Regex("""PaddingValues\([^)]*(96|104|120|136)\.dp""")
        val hits = root.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .flatMap { f -> f.readLines().mapIndexedNotNull { i, line -> if (pattern.containsMatchIn(line)) "${f.path}:${i + 1}: ${line.trim()}" else null } }
            .toList()
        assertTrue("guessed bottom paddings:\n" + hits.joinToString("\n"), hits.isEmpty())
    }
}
