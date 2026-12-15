package com.ryderdavid.hermes.ui.chat

import com.ryderdavid.hermes.data.chat.FileMutationFailure
import com.ryderdavid.hermes.data.chat.FileMutationNotice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FileMutationNoticeCopyTest {
    private val notice = FileMutationNotice(
        count = 2,
        failures = listOf(FileMutationFailure("a.kt", "patch", "Could not find old_string"), FileMutationFailure("b.md", "write_file", "denied")),
        more = 0,
    )

    @Test fun unresolvedExplainsWhatHappened() {
        val c = fileMutationNoticeCopy(notice, emptySet())
        assertEquals("2 file edits didn't apply", c.title)
        assertTrue(c.body.contains("may describe changes that aren't on disk"))
        assertFalse(c.allRecovered)
    }

    @Test fun partialShowsHowManyFixed() {
        val c = fileMutationNoticeCopy(notice, setOf("a.kt"))
        assertEquals("2 file edits didn't apply · 1 of 2 fixed later", c.title)
        assertFalse(c.allRecovered)
    }

    @Test fun allFixedIsRecovered() {
        val c = fileMutationNoticeCopy(notice, setOf("a.kt", "b.md"))
        assertEquals("Failed edits recovered", c.title)
        assertTrue(c.allRecovered)
    }

    @Test fun overflowNeverCountsAsAllRecovered() {
        val c = fileMutationNoticeCopy(notice.copy(count = 3, more = 1), setOf("a.kt", "b.md"))
        assertFalse(c.allRecovered)
    }

    @Test fun singular() {
        val one = FileMutationNotice(1, listOf(FileMutationFailure("a.kt", "patch", "x")), 0)
        assertEquals("1 file edit didn't apply", fileMutationNoticeCopy(one, emptySet()).title)
        assertEquals("Failed edit recovered", fileMutationNoticeCopy(one, setOf("a.kt")).title)
    }

    @Test fun streamingReplyIsNotSplit() {
        val text = "x\n\n⚠️ verifier: 1 file edit(s) FAILED\n  • `a.kt` — [patch] failed"
        assertEquals(null, splitFinishedReply(text, streaming = true).notice)
        assertEquals("a.kt", splitFinishedReply(text, streaming = false).notice!!.failures.single().path)
    }
}
