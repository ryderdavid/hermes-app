package com.ryderdavid.hermes.ui.chat

import com.ryderdavid.hermes.core.model.Role
import com.ryderdavid.hermes.core.model.TranscriptItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MessageMetadataTest {
    @Test fun listsStoredFieldsAndCutsLongValues() {
        val lines = metadataLines(
            TranscriptItem.Message(key = "m1", role = Role.Assistant, text = "hi", reasoning = "x".repeat(200), timestamp = 1_765_000_000),
        )
        assertEquals("role: assistant", lines[0])
        assertEquals("key: m1", lines[1])
        assertTrue(lines.any { it == "timestamp: 2025-12-06T05:46:40Z" })
        assertTrue(lines.first { it.startsWith("reasoning") }.endsWith("…"))
        assertEquals("length: 2", lines.last())
    }
}
