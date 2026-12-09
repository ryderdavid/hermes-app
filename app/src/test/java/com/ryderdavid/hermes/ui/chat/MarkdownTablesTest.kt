package com.ryderdavid.hermes.ui.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownTablesTest {
    @Test fun shortColumnsStaySlimAndProseGetsTheRoom() {
        val w = tableColumnWeights(
            listOf(
                listOf("Child", "Task", "Priority"),
                listOf(".1", "Locate the Compose project, audit its theme and screens against the Flutter home", "P1"),
            ),
        )
        assertEquals(3, w.size)
        assertTrue(w[1] > 4 * w[0])
        assertTrue(w[1] > 4 * w[2])
    }

    @Test fun aLongColumnIsCappedAndNeverNarrowerThanItsLongestWord() {
        val w = tableColumnWeights(listOf(listOf("a", "x".repeat(300)), listOf("b", "y")))
        assertEquals(300f, w[1], 0f)
        val capped = tableColumnWeights(listOf(listOf("a", "word ".repeat(100))))
        assertEquals(48f, capped[1], 0f)
    }

    @Test fun `ragged and empty tables do not crash`() {
        assertEquals(emptyList<Float>(), tableColumnWeights(emptyList()))
        assertEquals(2, tableColumnWeights(listOf(listOf("a"), listOf("a", "b"))).size)
    }
}
