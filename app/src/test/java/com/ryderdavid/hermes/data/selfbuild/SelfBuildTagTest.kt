package com.ryderdavid.hermes.data.selfbuild

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SelfBuildTagTest {
    @Test fun aLeadingMentionIsATag() {
        val tag = SelfBuildTag.parse("@Hermes the send button is misaligned")!!
        assertNull(tag.target)
        assertEquals("the send button is misaligned", tag.body)
        assertEquals(0, tag.mentionStart)
        assertEquals(7, tag.mentionEnd)
    }

    @Test fun caseAndSurroundingSpaceDoNotMatter() {
        assertNotNull(SelfBuildTag.parse("  @hermes fix this"))
        assertNotNull(SelfBuildTag.parse("@HERMES: fix this"))
        assertNotNull(SelfBuildTag.parse("@Hermes, fix this"))
        assertNotNull(SelfBuildTag.parse("@Hermes\nfix this"))
        assertNotNull(SelfBuildTag.parse("@Hermes"))
        assertEquals(2, SelfBuildTag.parse("  @hermes fix this")!!.mentionStart)
    }

    @Test fun onlyTheLeadingMentionCounts() {
        assertNull(SelfBuildTag.parse("please ask @Hermes to fix this"))
        assertNull(SelfBuildTag.parse("fix this @Hermes"))
        assertNull(SelfBuildTag.parse(""))
        assertNull(SelfBuildTag.parse("   "))
    }

    @Test fun aLongerNameIsNotTheMention() {
        assertNull(SelfBuildTag.parse("@HermesBot fix this"))
        assertNull(SelfBuildTag.parse("@Hermes2 fix this"))
        assertNull(SelfBuildTag.parse("@Hermes.fix this"))
        assertNull(SelfBuildTag.parse("@Herme fix this"))
    }

    @Test fun codeFencesNeverCount() {
        assertNull(SelfBuildTag.parse("```\n@Hermes fix this\n```"))
        assertNull(SelfBuildTag.parse("~~~\n@Hermes fix this\n~~~"))
        // A fence later in a tagged message is part of the request.
        assertEquals("fix\n```\ncode\n```", SelfBuildTag.parse("@Hermes fix\n```\ncode\n```")!!.body)
    }

    @Test fun hintWordsRoute() {
        for (word in listOf("app", "android", "compose", "App", "ANDROID")) {
            assertEquals(word, BuildTarget.App, SelfBuildTag.parse("@Hermes $word: the model picker flickers")!!.target)
        }
        for (word in listOf("gateway", "server", "agent", "dashboard")) {
            assertEquals(word, BuildTarget.Gateway, SelfBuildTag.parse("@Hermes $word the cron job stalls")!!.target)
        }
        val tag = SelfBuildTag.parse("@Hermes app: the model picker flickers")!!
        assertEquals("the model picker flickers", tag.body)
        assertEquals("app:", "@Hermes app: the model picker flickers".substring(tag.hintStart, tag.hintEnd))
    }

    @Test fun aWordThatOnlyStartsLikeAHintIsNotOne() {
        val tag = SelfBuildTag.parse("@Hermes application crashes on start")!!
        assertNull(tag.target)
        assertEquals("application crashes on start", tag.body)
        assertEquals(-1, tag.hintStart)
        assertNull(SelfBuildTag.parse("@Hermes the app crashes")!!.target)
    }

    @Test fun withTargetSetsSwapsAndRemovesTheHint() {
        assertEquals("@Hermes app: it flickers", SelfBuildTag.withTarget("@Hermes it flickers", BuildTarget.App))
        assertEquals("@Hermes gateway: it flickers", SelfBuildTag.withTarget("@Hermes app: it flickers", BuildTarget.Gateway))
        assertEquals("@Hermes it flickers", SelfBuildTag.withTarget("@Hermes gateway: it flickers", null))
        assertEquals("@Hermes app: ", SelfBuildTag.withTarget("@Hermes ", BuildTarget.App))
        assertEquals("not tagged", SelfBuildTag.withTarget("not tagged", BuildTarget.App))
        // What it writes reads back as the same target.
        assertEquals(BuildTarget.Gateway, SelfBuildTag.parse(SelfBuildTag.withTarget("@Hermes x", BuildTarget.Gateway))!!.target)
    }

    @Test fun theMentionIsSuggestedOnlyWhileItIsBeingTyped() {
        for (typed in listOf("@", "@h", "@H", "@her", "@Herme", "@hermes")) assertTrue(typed, SelfBuildTag.isPartialMention(typed))
        for (typed in listOf("", "h", "@x", "@hermess", "hi @", " @", "@her ")) assertFalse(typed, SelfBuildTag.isPartialMention(typed))
    }

    @Test fun spaceOrEnterCompletesAPartialMention() {
        assertEquals("@Hermes ", SelfBuildTag.completeOnSeparator("@her "))
        assertEquals("@Hermes ", SelfBuildTag.completeOnSeparator("@h\n"))
        assertEquals("@Hermes ", SelfBuildTag.completeOnSeparator("@hermes "))
        assertNull(SelfBuildTag.completeOnSeparator("@ "))
        assertNull(SelfBuildTag.completeOnSeparator("@her"))
        assertNull(SelfBuildTag.completeOnSeparator("@henry "))
        assertNull(SelfBuildTag.completeOnSeparator("hello "))
    }

    @Test fun acknowledgementRowsAreRecognizedOnlyForShownBeads() {
        val beads = setOf("hc-123")
        assertTrue(SelfBuildAck.isAckFor("Filed hc-123 (app). I'll tell you when a dev build is ready.", beads))
        assertTrue(SelfBuildAck.isAckFor("Dev build ready for hc-123: 3.0.0-compose.16-dev.7.", beads))
        assertTrue(SelfBuildAck.isAckFor("Improvement failed for hc-123: 2 unit tests failed.", beads))
        assertTrue(SelfBuildAck.isAckFor("Promoted hc-123 to main.", beads))
        assertFalse(SelfBuildAck.isAckFor("Filed hc-999 (app). I'll tell you when a dev build is ready.", beads))
        assertFalse(SelfBuildAck.isAckFor("Filed the report as you asked.", beads))
        assertFalse(SelfBuildAck.isAckFor("I filed hc-123 for you.", beads))
    }

    @Test fun reportingAMessageQuotesItsStart() {
        val draft = SelfBuildQuote.draft("The list\njumps  to the top")
        assertEquals("@Hermes \n> The list jumps to the top", draft)
        assertEquals("@Hermes ".length, SelfBuildQuote.CURSOR)
        assertNotNull(SelfBuildTag.parse(draft))
        val long = SelfBuildQuote.draft("x".repeat(500))
        assertEquals("@Hermes \n> ".length + 200 + 1, long.length)
        assertTrue(long.endsWith("…"))
    }
}
