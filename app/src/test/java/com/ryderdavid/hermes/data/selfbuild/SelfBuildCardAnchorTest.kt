package com.ryderdavid.hermes.data.selfbuild

import com.ryderdavid.hermes.core.model.Role
import com.ryderdavid.hermes.core.model.TranscriptItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Where a run's card stands in its chat (hermes-agent-lzf), which gateway rows it replaces
 * (hermes-agent-kgy: by key, never by wording), and one copy of each notice (hermes-agent-uqf).
 */
class SelfBuildCardAnchorTest {
    private fun user(key: String, text: String, at: Long? = null, sb: String? = null) =
        TranscriptItem.Message(key, Role.User, text, timestamp = at, selfBuildKey = sb)

    private fun assistant(key: String, text: String, at: Long? = null, sb: String? = null) =
        TranscriptItem.Message(key, Role.Assistant, text, timestamp = at, selfBuildKey = sb)

    private fun drawn(items: List<TranscriptItem>, runs: List<Run>): List<String> {
        val d = SelfBuildTranscript.decorate(items, runs, setOf("ws-1"), nowMs = 10_000_000)
        return SelfBuildTranscript.layout(items, d).map { if (it is SelfBuildCard) "card:${it.run.id}" else it.key }
    }

    private val promoted = run("sb_A", "promoted", created = 200.0, updated = 900.0, request = "@Hermes fix the canvas box")

    @Test fun aRunWithNoRequestRowStandsInPlaceOfItsFirstNotice() {
        // The chat's first message was the tag and its rows were lost: only the notices were stored.
        val items = listOf(
            assistant("m-1", "Dev build ready: Canvas box (hermes-agent-1ns). Review it in Improvements.", 500_000, "sb_A-ready-1"),
            user("m-2", "thanks", 600_000),
            assistant("m-3", "Promoted to main: Canvas box (hermes-agent-1ns).", 900_000, "sb_A-promoted-1"),
        )
        val d = SelfBuildTranscript.decorate(items, listOf(promoted), setOf("ws-1"), nowMs = 10_000_000)
        assertTrue(d.runs.isEmpty())
        assertEquals(mapOf("m-1" to "sb_A"), d.cards.mapValues { it.value.id })
        assertEquals(listOf("card:sb_A", "m-2"), drawn(items, listOf(promoted)))
    }

    @Test fun theStoredRequestRowCarriesItsRunAsBefore() {
        val items = listOf(
            user("m-1", "@Hermes fix the canvas box", 200_500, "sb_A-adm_1-0"),
            assistant("m-2", "Filed hermes-agent-1ns (app). I'll tell you when a dev build is ready.", 201_000, "sb_A-adm_1-1"),
            assistant("m-3", "Promoted to main: Canvas box (hermes-agent-1ns).", 900_000, "sb_A-promoted-1"),
        )
        val d = SelfBuildTranscript.decorate(items, listOf(promoted), setOf("ws-1"), nowMs = 10_000_000)
        assertEquals(mapOf("m-1" to "sb_A"), d.runs.mapValues { it.value.id })
        assertTrue(d.cards.isEmpty() && d.loose.isEmpty())
        assertEquals(listOf("m-1"), drawn(items, listOf(promoted)))
        // Even when the gateway rewrote the request: the key decides, not the words.
        val rewritten = promoted.copy(request = "@Hermes something else")
        assertEquals("sb_A", SelfBuildTranscript.decorate(items, listOf(rewritten), setOf("ws-1"), 10_000_000).runs["m-1"]?.id)
    }

    @Test fun aRunOfThisChatWithNoRowAtAllStandsWhereItWasFiled() {
        val items = listOf(user("m-1", "hello", 100_000), assistant("m-2", "Hi.", 101_000), user("m-3", "later", 300_000))
        assertEquals(listOf("m-1", "m-2", "card:sb_A", "m-3"), drawn(items, listOf(promoted)))
        // Filed after everything here: at the end. Another chat's run: nowhere.
        assertEquals(listOf("m-1", "m-2", "m-3", "card:sb_A"), drawn(items, listOf(promoted.copy(createdAt = 400.0))))
        assertEquals(listOf("m-1", "m-2", "m-3"), drawn(items, listOf(run("sb_B", "ready", session = "ws-9"))))
    }

    @Test fun rowsAreToldApartByKeyNotByWording() {
        val items = listOf(
            user("m-1", "@Hermes fix the canvas box", 200_500, "sb_A-adm_1-0"),
            // The person quoting a notice is still the person.
            user("m-2", "Promoted to main: Canvas box (hermes-agent-1ns).", 950_000),
            // Unkeyed text that looks like a notice stays; so does a keyed row of a run not listed.
            assistant("m-3", "Promoted hermes-agent-1ns", 960_000),
            assistant("m-4", "Dev build ready: Other (hermes-agent-x).", 970_000, "sb_Z-ready-1"),
            assistant("m-5", "Promoted to main: Canvas box (hermes-agent-1ns).", 980_000, "sb_A-promoted-1"),
        )
        val d = SelfBuildTranscript.decorate(items, listOf(promoted), setOf("ws-1"), 10_000_000)
        assertEquals(setOf("m-5"), d.hidden)
        assertEquals(listOf("m-1", "m-2", "m-3", "m-4"), drawn(items, listOf(promoted)))
    }

    @Test fun aLiveNoticeAndItsStoredRowShowOnce() {
        val stored = assistant("m-9", "Promoted to main: Canvas box.", 900_000, "sb_A-promoted-1")
        val live = TranscriptItem.Notice("notice-sb-sb_A-promoted-1", "Promoted to main: Canvas box.", selfBuildKey = "sb_A-promoted-1")
        // Live first, then the stored row arrives with a history load.
        assertEquals(listOf("m-9"), SelfBuildKeys.withLive(listOf(stored), listOf(live)).map { it.key })
        // Stored first, then the live notice: skipped.
        assertEquals(listOf("m-9"), SelfBuildKeys.appendLive(listOf(stored), live).map { it.key })
        // A second delivery of the same live notice: still one.
        assertEquals(1, SelfBuildKeys.appendLive(SelfBuildKeys.appendLive(emptyList(), live), live).size)
        // Notices without a key are never merged.
        val plain = TranscriptItem.Notice("notice-1", "Promoted to main: Canvas box.")
        assertEquals(2, SelfBuildKeys.appendLive(listOf(stored), plain).size)
    }
}
