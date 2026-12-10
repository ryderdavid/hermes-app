package com.ryderdavid.hermes.ui.webhost

import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HostMessagesTest {
    private val channel = HostProtocol.newChannelId()

    private fun msg(type: String, body: String = "") = """{"v":1,"channel":"$channel","type":"$type"${if (body.isEmpty()) "" else ",$body"}}"""

    @Test fun channelIdsAre256Bits() {
        assertEquals(43, channel.length)
        assertTrue(channel.matches(Regex("^[A-Za-z0-9_-]+$")))
    }

    @Test fun acceptsWellFormedPageMessages() {
        val v = HostMessageValidator(channel, CanvasPageProtocol)
        assertNotNull(v.validate(msg("ready", "\"engine\":\"canvas\",\"engine_version\":\"1\"")))
        val ops = v.validate(msg("ops", "\"ops\":[{\"op\":\"create\"}],\"local_seq\":1,\"base_revision\":3,\"extra\":true"))!!
        assertEquals(setOf("ops", "local_seq", "base_revision"), ops.fields.keys)
        assertNotNull(v.validate(msg("action", "\"name\":\"ask_about\",\"element_id\":\"a\"")))
    }

    @Test fun dropsAnythingElse() {
        val v = HostMessageValidator(channel, VegaLitePageProtocol)
        assertNull(v.validate("not json"))
        assertNull(v.validate(msg("ready").replace("\"v\":1", "\"v\":2")))
        assertNull(v.validate(msg("ready").replace(channel, "other")))
        assertNull(v.validate(msg("ops")))
        assertNull(v.validate(msg("ready", "\"engine\":\"canvas\",\"engine_version\":\"1\"")))
        assertNull(v.validate(msg("rendered", "\"surface_id\":\"s\",\"revision\":0,\"width\":1,\"height\":1")))
        assertNull(v.validate("x".repeat(HostProtocol.MAX_MESSAGE_BYTES + 1)))
        assertEquals(1, v.dropped[HostDropReason.Version])
        assertEquals(1, v.dropped[HostDropReason.Channel])
        assertEquals(1, v.dropped[HostDropReason.UnknownType])
        assertEquals(1, v.dropped[HostDropReason.Oversize])
    }

    @Test fun encodeAddsVersionAndChannel() {
        val text = HostProtocol.encode(channel, buildJsonObject { put("type", "init") })!!
        assertTrue(text.contains("\"v\":1") && text.contains(channel))
        assertNull(HostProtocol.encode(channel, buildJsonObject { put("type", JsonPrimitive(3)) }))
    }

    @Test fun artifactHtmlGetsTheClosedPolicyFirst() {
        val html = "<!doctype html><!-- hi --><html><head><meta http-equiv=\"Content-Security-Policy\" content=\"default-src *\"></head><body>x</body></html>"
        val out = ArtifactHtml.inject(html)
        assertTrue(out.startsWith("<!doctype html><!-- hi --><meta http-equiv=\"Content-Security-Policy\""))
        assertFalse(out.contains("default-src *"))
        assertTrue(out.contains("connect-src 'none'"))
        assertEquals(out, ArtifactHtml.inject(out))
        // A byte-order mark stays first, ahead of the policy.
        assertTrue(ArtifactHtml.inject("﻿<p>x</p>").startsWith("﻿<meta"))
    }

    @Test fun artifactHtmlAdaptiveColorSchemeSyncsAppTheme() {
        val adaptive = "<!doctype html><html><head><meta name=\"hermes-color-scheme\" content=\"adaptive\"></head><body>x</body></html>"
        val plain = "<!doctype html><html><head><title>Plain</title></head><body>x</body></html>"
        assertTrue(ArtifactHtml.isAdaptiveColorScheme(adaptive))
        assertFalse(ArtifactHtml.isAdaptiveColorScheme(plain))

        val darkOut = ArtifactHtml.inject(adaptive, darkTheme = true)
        assertTrue(darkOut.contains("setAttribute('data-hermes-color-scheme','dark')"))
        assertEquals(darkOut, ArtifactHtml.inject(darkOut, darkTheme = true))

        val lightOut = ArtifactHtml.inject(darkOut, darkTheme = false)
        assertTrue(lightOut.contains("setAttribute('data-hermes-color-scheme','light')"))
        assertFalse(lightOut.contains("'dark'"))

        // Non-adaptive pages do not receive the scheme script.
        val plainOut = ArtifactHtml.inject(plain, darkTheme = true)
        assertFalse(plainOut.contains("data-hermes-color-scheme"))
    }

    @Test fun rendererTiers() {
        assertEquals(TrustTier.T0, TrustTier.rendererTier("a2ui"))
        assertEquals(TrustTier.T1, TrustTier.rendererTier("vega_lite"))
        assertEquals(TrustTier.T3, TrustTier.rendererTier("mcp_app"))
        assertFalse(TrustTier.T2.hasBridge)
    }
}
