package com.ryderdavid.hermes.data.gemini

import com.ryderdavid.hermes.core.json.HermesJson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GeminiRoutesTest {
    private val sample = """{
      "antigravity": {"labels": ["subscription", "experimental"], "found": true, "version": "1.4.2", "signed_in": true,
                      "models": ["gemini-3-pro", "gemini-3-flash"], "default_model": "gemini-3-pro", "idle_timeout_seconds": 3600},
      "gemini_api": {"labels": ["metered"], "enabled": true, "available": false, "unavailable_reason": "Cannot reach 1Password Connect",
                     "key_ref_set": true, "key_ref": "op://Hermes/Gemini/credential", "key_state": "unreachable",
                     "models": ["gemini-3-flash", " ", "gemini-3-pro"], "listed_models": [], "default_model": "gemini-3-flash",
                     "allow": {"chat": false, "delegation": true},
                     "budget": {"spent_usd": 26.5, "monthly_usd": 32, "calls": 120, "input_tokens": 1000, "output_tokens": 500,
                                "thinking_tokens": 50, "cached_tokens": 25, "at_limit": "fallback",
                                "fallback_provider": "anthropic", "fallback_model": "claude-sonnet-5-5"}}
    }"""

    @Test fun parsesBothRoutes() {
        val r = GeminiRoutesParser.routes(HermesJson.parseToJsonElement(sample))
        assertTrue(r.antigravity.found)
        assertEquals(true, r.antigravity.signedIn)
        assertEquals("1.4.2", r.antigravity.version)
        assertEquals(3600, r.antigravity.idleTimeoutSeconds)
        assertEquals(listOf(RouteLabel.Subscription, RouteLabel.Experimental), r.antigravity.labels)

        val api = r.geminiApi
        assertTrue(api.enabled)
        assertFalse(api.available)
        assertEquals("Cannot reach 1Password Connect", api.unavailableReason)
        assertEquals(GeminiKeyState.Unreachable, api.keyState)
        assertEquals(listOf("gemini-3-flash", "gemini-3-pro"), api.models)
        assertEquals(emptyList<String>(), api.listedModels)
        assertEquals(GeminiAllow(chat = false, delegation = true, background = false), api.allow)

        val b = api.budget!!
        assertEquals(GeminiAtLimit.Fallback, b.atLimit)
        assertEquals(1575L, b.totalTokens)
        // 26.5 / 32 = 83 %: the gateway sent no verdicts, so they come from the numbers.
        assertTrue(b.warning)
        assertFalse(b.stopped)
        assertEquals(BudgetLevel.Warning, b.level)
        assertEquals(0.828125, b.fraction, 1e-9)
    }

    @Test fun defaultsWhenTheGatewaySendsLittle() {
        val r = GeminiRoutesParser.routes(HermesJson.parseToJsonElement("""{"antigravity": {}, "gemini_api": {"budget": {"spent_usd": 5}}}"""))
        assertFalse(r.antigravity.found)
        assertNull(r.antigravity.signedIn)
        assertEquals(1800, r.antigravity.idleTimeoutSeconds)
        assertEquals(listOf(RouteLabel.Metered), r.geminiApi.labels)
        assertNull(r.geminiApi.listedModels)
        assertTrue(r.geminiApi.allow.chat)
        assertNull("a budget needs both numbers", r.geminiApi.budget)
    }

    @Test fun gatewayVerdictsWinOverTheNumbers() {
        val b = GeminiRoutesParser.budget(HermesJson.parseToJsonElement("""{"spent_usd": 40, "monthly_usd": 32, "stopped": false, "warning": false}""") as kotlinx.serialization.json.JsonObject)!!
        assertFalse(b.stopped)
        assertEquals(BudgetLevel.Normal, b.level)
        assertEquals(1.0, b.fraction, 0.0)
        val zero = GeminiRoutesParser.budget(HermesJson.parseToJsonElement("""{"spent_usd": 0, "monthly_usd": 0}""") as kotlinx.serialization.json.JsonObject)!!
        assertTrue(zero.stopped)
    }

    @Test fun keyTestResult() {
        val t = GeminiRoutesParser.keyTest(HermesJson.parseToJsonElement("""{"ok": false, "state": "refused", "message": "403"}"""))
        assertFalse(t.ok)
        assertEquals(GeminiKeyState.Refused, t.state)
    }

    @Test fun onlyOnePasswordReferencesAreAccepted() {
        assertTrue(isOnePasswordReference("op://vault/item/field"))
        assertTrue(isOnePasswordReference(" op://vault/item/section/field "))
        assertFalse(isOnePasswordReference("op://vault/item"))
        assertFalse(isOnePasswordReference("op://vault//field"))
        assertFalse(isOnePasswordReference("AIzaSyExampleNotAKey"))
    }

    @Test fun budgetInput() {
        assertEquals(32.5, parseBudget(" 32,50 ")!!, 0.0)
        assertNull(parseBudget("-1"))
        assertNull(parseBudget("lots"))
    }
}
