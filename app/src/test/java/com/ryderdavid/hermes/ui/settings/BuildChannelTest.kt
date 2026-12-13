package com.ryderdavid.hermes.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class BuildChannelTest {
    @Test
    fun channelLabelNamesTheBuild() {
        assertEquals("Main", channelLabel("main", 0, ""))
        assertEquals("Dev", channelLabel("dev", 0, ""))
        assertEquals("Dev build 7", channelLabel("dev", 7, ""))
        assertEquals("Dev build 7 · hc-a1b", channelLabel("dev", 7, "hc-a1b"))
    }

    @Test
    fun devMarkerShowsBuildAndShortCommit() {
        assertEquals("Dev 7 · 2b8b0fa", devMarkerLabel(7, "2b8b0fa830"))
        assertEquals("Dev", devMarkerLabel(0, ""))
    }
}
