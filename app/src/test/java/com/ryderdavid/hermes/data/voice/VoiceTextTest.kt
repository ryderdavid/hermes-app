package com.ryderdavid.hermes.data.voice

import com.ryderdavid.hermes.data.prefs.NotificationKind
import com.ryderdavid.hermes.data.prefs.NotificationPrefs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceTextTest {
    @Test fun stripsInlineMarkdown() {
        assertEquals("Run ls now, it is fine.", SpeechText.fromMarkdown("Run `ls` now, it is **fine**."))
        assertEquals("See the docs for more.", SpeechText.fromMarkdown("See [the docs](https://example.com) for *more*."))
        assertEquals("A cat here.", SpeechText.fromMarkdown("A ![cat](x.png) here."))
        assertEquals("Open link now", SpeechText.fromMarkdown("Open https://example.com/path?q=1 now"))
        assertEquals("snake_case stays", SpeechText.fromMarkdown("snake_case stays"))
    }

    @Test fun headingsListsAndParagraphsBecomePauses() {
        assertEquals("Plan. First. Second", SpeechText.fromMarkdown("# Plan\n\n- First\n- Second"))
        assertEquals("Steps: Do this. Then that.", SpeechText.fromMarkdown("Steps:\n1. Do this.\n2. Then that.").replace("1. ", "").replace("2. ", ""))
    }

    @Test fun codeBlocksAreNotReadOut() {
        val spoken = SpeechText.fromMarkdown("Try this:\n\n```bash\nrm -rf build\n```\n\nThen rebuild.")
        assertEquals("Try this: Code block. Then rebuild.", spoken)
    }

    @Test fun tablesAreReadAsLists() {
        val spoken = SpeechText.fromMarkdown("| Name | Size |\n|---|---|\n| a | 1 |")
        assertEquals("Name, Size. a, 1", spoken)
    }

    @Test fun longTextIsChunkedOnSentences() {
        val text = (1..50).joinToString(" ") { "Sentence number $it is here." }
        val chunks = ReadAloud.chunk(text, 200)
        assertTrue(chunks.all { it.length <= 200 })
        assertEquals(text, chunks.joinToString(" "))
        assertTrue(chunks.first().endsWith("."))
    }

    @Test fun transcriptJoinsTypedText() {
        assertEquals("hello world", Dictation.appendTranscript("", " hello world "))
        assertEquals("Note: hello", Dictation.appendTranscript("Note:", "hello"))
        assertEquals("Note: hello", Dictation.appendTranscript("Note: ", "hello"))
        assertEquals("keep", Dictation.appendTranscript("keep", ""))
        assertEquals("en-GB", Dictation.dictationLocale("en_GB"))
        assertEquals(null, Dictation.dictationLocale(" "))
    }

    @Test fun notificationPrefsReadFlutterJson() {
        val p = NotificationPrefs.fromJson(
            """{"enabled":true,"kinds":{"approval":false,"turnDone":true},"hide_content":true}""",
        )
        assertFalse(p.kindEnabled(NotificationKind.Approval))
        assertTrue(p.kindEnabled(NotificationKind.TurnDone))
        assertTrue("missing kinds default on", p.kindEnabled(NotificationKind.Credits))
        assertTrue(p.hideContent)
        assertEquals(p, NotificationPrefs.fromJson(p.toJson()))
        assertTrue(p.toJson().contains("\"backgroundDone\":true"))
        assertFalse(NotificationPrefs.fromJson("""{"enabled":false}""").kindEnabled(NotificationKind.Input))
        assertEquals(NotificationPrefs(), NotificationPrefs.fromJson("garbage"))
    }
}
