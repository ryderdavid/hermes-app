package com.ryderdavid.hermes.ui.improvements

import com.ryderdavid.hermes.data.selfbuild.BuiltOn
import com.ryderdavid.hermes.data.selfbuild.Run
import com.ryderdavid.hermes.data.selfbuild.appBuild
import com.ryderdavid.hermes.data.selfbuild.run
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** "Release together" with a fix that was built on another (protocol §13): they go as one. */
class ReleaseTogetherStackTest {
    private fun ready(id: String, created: Double, on: List<String> = emptyList()): Run =
        run(id, "ready", created = created, title = "Fix $id", build = appBuild(), actions = if (on.isEmpty()) listOf("abandon", "promote") else listOf("abandon"))
            .copy(builtOn = on.map { BuiltOn(it, "hc-$it", "Fix $it") }, waitsFor = on.map { BuiltOn(it, "hc-$it", "Fix $it") })

    private val base = ready("a", 1.0)
    private val top = ready("b", 2.0, on = listOf("a"))
    private val topmost = ready("c", 3.0, on = listOf("a", "b"))
    private val alone = ready("d", 4.0)

    @Test fun aFixThatWaitsIsListedWithTheOneUnderIt() {
        assertEquals(listOf("a", "b", "c", "d"), readyTogether(listOf(alone, topmost, top, base)).map { it.id })
        // One promotable fix and one built on it: two fixes, so the bar is offered.
        assertTrue(offersReleaseTogether(readyTogether(listOf(base, top)).size, listOf("promote_all")))
    }

    @Test fun aFixWhoseBaseIsNotOfferedIsLeftOutAndSoIsWhatStandsOnIt() {
        val building = run("a", "building")
        assertEquals(listOf("d"), readyTogether(listOf(building, top, topmost, alone)).map { it.id })
        assertEquals(emptyList<String>(), readyTogether(listOf(top)).map { it.id })
    }

    @Test fun untickingAFixUnticksWhatWasBuiltOnIt() {
        val ready = listOf(base, top, topmost, alone)
        assertEquals(setOf("a", "b", "c"), untick(ready, emptySet(), "a"))
        assertEquals(setOf("b", "c"), untick(ready, emptySet(), "b"))
        assertEquals(setOf("c"), untick(ready, emptySet(), "c"))
        assertEquals(setOf("d"), untick(ready, emptySet(), "d"))
    }

    @Test fun tickingAFixTicksWhatItWaitsFor() {
        val ready = listOf(base, top, topmost, alone)
        val allOff = setOf("a", "b", "c", "d")
        assertEquals(setOf("d"), tick(ready, allOff, "c"))
        assertEquals(setOf("c", "d"), tick(ready, allOff, "b"))
        assertEquals(setOf("b", "c", "d"), tick(ready, allOff, "a"))
        // What is ticked can always be released: every ticked fix has what it waits for ticked.
        for (id in allOff) {
            val on = ready.filter { it.id !in tick(ready, allOff, id) }
            assertTrue(on.all { run -> run.waitsFor.all { w -> on.any { it.id == w.runId } } })
        }
    }

    @Test fun theRowOfAFixThatWaitsSaysWhatItGoesWith() {
        val rows = tickRows(listOf(base, top, topmost))
        assertNull(rows[0].with)
        assertEquals("Goes with Fix a", rows[1].with)
        assertEquals("Goes with Fix a and Fix b", rows[2].with)
        assertEquals("One app release, 3.0.0-compose.43, with 3 fixes.", releaseLine(listOf(base, top, topmost), "3.0.0-compose.43"))
    }
}
