package com.ryderdavid.hermes.service

import org.junit.Assert.assertEquals
import org.junit.Test

class PlainTextTest {
    @Test fun stripsInlineMarkdown() {
        assertEquals("Approval was once. You asked: x", TurnNotifier.plainText("Approval was **once**. You asked: x"))
        assertEquals("Run ls now", TurnNotifier.plainText("Run `ls` now"))
        assertEquals("See the docs", TurnNotifier.plainText("See [the docs](https://example.com)"))
    }

    @Test fun stripsBlockMarkersAndJoinsLines() {
        assertEquals("Plan First Second", TurnNotifier.plainText("# Plan\n\n- First\n- Second"))
        assertEquals("set -e", TurnNotifier.plainText("```sh\nset -e\n```"))
    }
}
