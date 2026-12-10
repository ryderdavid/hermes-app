package com.ryderdavid.hermes.data.assist

import com.ryderdavid.hermes.core.json.HermesJson
import com.ryderdavid.hermes.data.chat.ChatEvent
import com.ryderdavid.hermes.data.chat.mapGatewayEvent
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private fun json(s: String) = HermesJson.parseToJsonElement(s)

class AssistTest {
    private fun newTopic(c: Double, short: Boolean = false) = DriftVerdict(DriftLabel.NewTopic, c, "Trip to Lisbon", short)
    private val settled = DriftMemory(userTurns = 6)

    @Test fun triageParsesBothVerdicts() {
        val t = Triage.parse(json("""{"route":{"route":"quick","tier":"simple","confidence":0.9,"reason":"lookup","source":"rules",
            "quick_model":{"provider":"p","id":"m","label":"M"}},
            "drift":{"label":"new_topic","confidence":1.4,"title":" Trip ","short":false,"source":"judge"},"elapsed_ms":41}"""))
        assertEquals(Route.Quick, t.route.route)
        assertEquals("M", t.route.quickModel?.label)
        assertEquals(DriftLabel.NewTopic, t.drift.label)
        assertEquals(1.0, t.drift.confidence, 0.0)
        assertEquals("Trip", t.drift.title)
    }

    @Test fun triageFallsBackToTheMainModelAndThisChat() {
        val t = Triage.parse(json("""{"route":{"route":"teleport"},"drift":{"label":"??"}}"""))
        assertEquals(Route.Main, t.route.route)
        assertEquals(DriftLabel.Continuation, t.drift.label)
        assertEquals(Triage.Fallback, Triage.parse(null))
    }

    @Test fun answeredByOnlyForRoutedTurns() {
        assertNull(parseAnsweredBy(json("""{"route":"main","label":"Big"}""").jsonObject))
        assertNull(parseAnsweredBy(null))
        val by = parseAnsweredBy(json("""{"route":"delegate","id":"small-1"}""").jsonObject)
        assertEquals("small-1", by?.label)
        assertEquals("delegate", by?.route)
        val events = mapGatewayEvent("message.complete", json("""{"text":"ok","answered_by":{"route":"quick","label":"Flash"}}""").jsonObject)
        assertEquals("Flash", (events.first() as ChatEvent.MessageComplete).answeredBy?.label)
    }

    @Test fun aYoungChatNeverBranches() {
        val (d, m) = DriftPolicy.decide(AutoBranchMode.Auto, newTopic(0.99), DriftMemory(userTurns = 2))
        assertEquals(DriftDecision.Stay, d)
        assertEquals(3, m.userTurns)
    }

    @Test fun suggestOffersAndAutoBranchesOnlyWhenSure() {
        assertTrue(DriftPolicy.decide(AutoBranchMode.Suggest, newTopic(0.99), settled).first is DriftDecision.Offer)
        assertTrue(DriftPolicy.decide(AutoBranchMode.Auto, newTopic(0.95), settled).first is DriftDecision.Branch)
        assertTrue(DriftPolicy.decide(AutoBranchMode.Auto, newTopic(0.88), settled).first is DriftDecision.Offer)
        assertEquals(DriftDecision.Stay, DriftPolicy.decide(AutoBranchMode.Auto, newTopic(0.7), settled).first)
        assertEquals(DriftDecision.Stay, DriftPolicy.decide(AutoBranchMode.Off, newTopic(0.99), settled).first)
    }

    @Test fun asidesAndTangentsDoNotBranchBythemselves() {
        assertEquals(DriftDecision.Stay, DriftPolicy.decide(AutoBranchMode.Auto, newTopic(0.99, short = true), settled).first)
        val tangent = DriftVerdict(DriftLabel.Tangent, 0.99, "Aside")
        val (first, m) = DriftPolicy.decide(AutoBranchMode.Auto, tangent, settled)
        assertEquals(DriftDecision.Stay, first)
        // The second off-topic message in a row earns an offer, never a silent branch.
        assertTrue(DriftPolicy.decide(AutoBranchMode.Auto, tangent, m).first is DriftDecision.Offer)
    }

    @Test fun aDeclineQuietsOffersAndTwoMuteTheChat() {
        val once = DriftPolicy.dismissed(settled)
        assertEquals(DriftDecision.Stay, DriftPolicy.decide(AutoBranchMode.Suggest, newTopic(0.99), once).first)
        val later = once.copy(userTurns = once.userTurns + DriftPolicy.QUIET_AFTER_DISMISS)
        assertTrue(DriftPolicy.decide(AutoBranchMode.Suggest, newTopic(0.99), later).first is DriftDecision.Offer)
        val twice = DriftPolicy.dismissed(later)
        assertTrue(twice.muted)
        assertEquals(DriftDecision.Stay, DriftPolicy.decide(AutoBranchMode.Auto, newTopic(0.99), twice.copy(userTurns = 40)).first)
    }

    @Test fun settingsParseAndPickAQuickModel() {
        val s = AssistSettings.parse(json("""{"route":{"quick_model":null,"candidates":[
            {"provider":"a","id":"slow","label":"Slow","subscription":true,"speed":"balanced"},
            {"provider":"a","id":"fast","label":"Fast","subscription":true,"speed":"fast"},
            {"provider":"b","id":"paid","label":"Paid","subscription":false,"speed":"fast"}]},
            "enrich":{"eagerness":9},"capture":{"mode":"suggest","available":true,"wiki_path":"Resources/Wiki"},
            "drift":{"available":true},"mindmap":{"available":false}}"""))
        assertEquals("Fast", s.effectiveQuick?.label)
        assertEquals(4, s.eagerness)
        assertEquals(CaptureMode.Suggest, s.captureMode)
        assertTrue(s.driftAvailable)
        assertFalse(s.mindmapAvailable)
    }
}

class UltraRouteTest {
    @Test fun parsesTheUltraRouteAndTimes() {
        val r = com.ryderdavid.hermes.data.gemini.GeminiRoutesParser.routes(json("""{"antigravity":{},"gemini_api":{},"google_ai_ultra":{
            "installed":true,"signed_in":true,"email":"a@b.c","expires_at":"2026-12-17T10:00:00Z","default_model":"gemini-4-hydrogen",
            "models":[{"id":"gemini-4-hydrogen","label":"Gemini 4 Hydrogen","thinking_levels":["low","high"],"default_level":"high"},{"label":"no id"}],
            "paused_until":null,"pilot_ends":"2027-01-09","unavailable_reason":null}}""")).ultra!!
        assertTrue(r.signedIn)
        assertEquals(1, r.models.size)
        assertEquals(listOf("low", "high"), r.models[0].thinkingLevels)
        assertNull(r.pausedUntil)
        assertFalse(r.off)
        assertNull(com.ryderdavid.hermes.data.gemini.GeminiRoutesParser.routes(json("""{"antigravity":{},"gemini_api":{}}""")).ultra)
        val t = com.ryderdavid.hermes.data.gemini.friendlyGatewayTime("2027-01-09", java.time.ZoneOffset.UTC, java.util.Locale.UK)
        assertEquals("9 Jan 2027", t)
        assertEquals("soon", com.ryderdavid.hermes.data.gemini.friendlyGatewayTime("soon"))
    }

    @Test fun loopbackTakesOnlyACallback() {
        val cb = com.ryderdavid.hermes.data.gemini.callbackFromRequestLine("GET /oauth2callback?code=abc&state=s HTTP/1.1", 8085)
        assertEquals("http://127.0.0.1:8085/oauth2callback?code=abc&state=s", cb)
        assertNull(com.ryderdavid.hermes.data.gemini.callbackFromRequestLine("GET /favicon.ico HTTP/1.1", 8085))
        assertNull(com.ryderdavid.hermes.data.gemini.callbackFromRequestLine("POST /x?code=1 HTTP/1.1", 8085))
    }
}
