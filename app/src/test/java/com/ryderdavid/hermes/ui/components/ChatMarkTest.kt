package com.ryderdavid.hermes.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChatMarkTest {
    @Test fun styleIsStableForAnId() {
        assertEquals(chatMarkIndices("sess-41c9"), chatMarkIndices("sess-41c9"))
    }

    @Test fun neighbouringIdsSpreadAcrossShapes() {
        val picks = (1..12).map { chatMarkIndices("session-$it").first }.toSet()
        assert(picks.size >= 4) { "only ${picks.size} shapes for 12 ids" }
        assertNotEquals(chatMarkIndices("session-1"), chatMarkIndices("session-2"))
    }

    @Test fun hashMatchesTheFlutterChatMark() {
        // Same arithmetic as hermes-material lib/core/chat_icons/chat_mark.dart chatMarkStyle.
        var h = 0L
        for (c in "abc") h = (h * 31 + c.code) and 0x7fffffff
        h = h xor (h shr 16); h = (h * 0x45d9f3b) and 0x7fffffff; h = h xor (h shr 16)
        assertEquals(h, chatMarkHash("abc"))
    }

    @Test fun topicMatchesWholeWordsAnyCase() {
        assertEquals("bug", matchChatTopic("Somethium combo branch: Bug in thumb key")?.name)
        assertEquals("design", matchChatTopic("Floating header follow-ups")?.name)
        assertNull(matchChatTopic("Debugging"))
        assertNull(matchChatTopic(null))
    }
}
