package com.ryderdavid.hermes.ui.chat

import org.junit.Assert.assertEquals
import org.junit.Test

class ChatHeaderMetaTest {
    @Test fun atRestShowsFolderModelAndContextLeft() {
        val m = chatHeaderMeta(null, running = false, elapsed = "", folder = "hermes-compose", model = "Opus 5.5", contextUsed = 68_000, contextMax = 200_000)
        assertEquals(listOf(MetaSegment.Folder("hermes-compose"), MetaSegment.Model("Opus 5.5"), MetaSegment.ContextLeft(66, warm = false)), m)
    }

    @Test fun workingReplacesTheFolder() {
        val m = chatHeaderMeta(null, running = true, elapsed = "12s", folder = "hermes-compose", model = "Opus 5.5", contextUsed = null, contextMax = null)
        assertEquals(listOf(MetaSegment.Working("12s"), MetaSegment.Model("Opus 5.5")), m)
    }

    @Test fun connectionWordReplacesModelAndContext() {
        val m = chatHeaderMeta(ConnectionWord.Reconnecting, running = true, elapsed = "3s", folder = "hermes-compose", model = "Opus 5.5", contextUsed = 1, contextMax = 2)
        assertEquals(listOf(MetaSegment.Connection(ConnectionWord.Reconnecting), MetaSegment.Folder("hermes-compose")), m)
    }

    @Test fun contextAboveEightyPercentIsWarm() {
        val m = chatHeaderMeta(null, false, "", null, null, contextUsed = 174_000, contextMax = 200_000)
        assertEquals(listOf(MetaSegment.ContextLeft(13, warm = true)), m)
    }

    @Test fun chatsOutsideAProjectSkipTheFolder() {
        val m = chatHeaderMeta(null, false, "", folder = null, model = "Opus 5.5", contextUsed = null, contextMax = 0)
        assertEquals(listOf(MetaSegment.Model("Opus 5.5")), m)
    }

    @Test fun folderLabelIsTheLastPathSegment() {
        assertEquals("hermes-compose", folderLabel("/Users/ryder/Code/hermes-compose/"))
        assertEquals("proj", folderLabel("C:\\work\\proj"))
        assertEquals(null, folderLabel(""))
    }
}
