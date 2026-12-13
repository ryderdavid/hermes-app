package com.ryderdavid.hermes.core.network

import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The capability gate: which methods are gated, how a server's families are learned, and that nothing absent is sent. */
class GatewayFeaturesTest {
    private val fake = FakeStockGateway()
    private var socket: GatewaySocket? = null

    @After
    fun tearDown() {
        socket?.close()
        fake.stop()
    }

    @Test fun familiesCoverTheForkMethods() {
        assertEquals(GatewayFeature.Assist, GatewayFeature.of("assist.triage"))
        assertEquals(GatewayFeature.Surfaces, GatewayFeature.of("ui.surface.get"))
        assertEquals(GatewayFeature.Surfaces, GatewayFeature.of("ui.canvas.apply"))
        assertEquals(GatewayFeature.Surfaces, GatewayFeature.of("ui.mcp.message"))
        assertEquals(GatewayFeature.Keys, GatewayFeature.of("keys.test"))
        assertEquals(GatewayFeature.Scope, GatewayFeature.of("scope.decision.respond"))
        assertEquals(GatewayFeature.ThreadExtras, GatewayFeature.of("subagent.reply"))
        assertEquals(GatewayFeature.ThreadExtras, GatewayFeature.of("session.mode.set"))
        assertEquals(GatewayFeature.KanbanThreads, GatewayFeature.of("kanban.thread.transcript"))
        assertEquals(GatewayFeature.Beads, GatewayFeature.of("projects.beads.issue"))
        assertEquals(GatewayFeature.EpicRuns, GatewayFeature.of("epic_runs.card"))
    }

    @Test fun stockMethodsAreNeverGated() {
        listOf(
            "session.create", "session.resume", "session.interrupt", "session.mutate", "prompt.submit",
            "approval.respond", "clarify.respond", "client.capabilities", "subagent.list", "subagent.tail",
            "subagent.steer", "subagent.interrupt", "delegation.status", "projects.list", "projects.project_sessions",
        ).forEach { assertNull(it, GatewayFeature.of(it)) }
    }

    @Test fun stockServerHasNoFamilyAndGatedCallsAreNeverSent() = runBlocking {
        val s = fake.start().also { socket = it }
        s.start()
        withTimeout(5_000) { s.state.first { it == SocketState.Ready } }
        withTimeout(5_000) { s.features.known.first { it.size == GatewayFeature.entries.count { f -> f.probe != null } } }
        GatewayFeature.entries.filter { it.probe != null }.forEach { assertTrue(it.name, s.features.isAbsent(it)) }
        val before = fake.frames.size
        val error = runCatching { s.call("assist.settings.get") }.exceptionOrNull()
        assertTrue("got $error", error is FeatureAbsentException)
        assertEquals(UNKNOWN_METHOD, (error as RpcException).code)
        delay(200)
        assertEquals("nothing sent for an absent family", before, fake.frames.size)
        // Every family was probed exactly once, with empty params.
        GatewayFeature.entries.mapNotNull { it.probe }.forEach { probe ->
            assertEquals(probe, listOf(emptyMap<String, Any>()), fake.calls(probe).map { it.toMap() })
        }
    }

    @Test fun aServerThatAnswersTheProbeHasTheFamily() = runBlocking {
        fake.answer = { method, _ -> if (method == "keys.list") """"result":{"slots":[]}""" else fake.default(method) }
        val s = fake.start().also { socket = it }
        s.start()
        withTimeout(5_000) { s.features.known.first { GatewayFeature.Keys in it } }
        assertTrue(s.features.has(GatewayFeature.Keys))
        assertFalse(s.features.has(GatewayFeature.Assist))
        s.call("keys.list")
        assertEquals(2, fake.calls("keys.list").size)
    }

    @Test fun aRefusalOfTheEmptyProbeStillMeansPresent() = runBlocking {
        fake.answer = { method, _ ->
            if (method == "projects.beads") """"error":{"code":4001,"message":"id required","data":{"reason":"invalid_params"}}""" else fake.default(method)
        }
        val s = fake.start().also { socket = it }
        s.start()
        withTimeout(5_000) { s.features.known.first { GatewayFeature.Beads in it } }
        assertTrue(s.features.has(GatewayFeature.Beads))
    }

    @Test fun unknownMethodAtAnyTimeTurnsTheFamilyOff() = runBlocking {
        var served = true
        fake.answer = { method, _ ->
            when {
                method.startsWith("keys.") && served -> """"result":{}"""
                else -> fake.default(method)
            }
        }
        val s = fake.start().also { socket = it }
        s.start()
        withTimeout(5_000) { s.features.known.first { it[GatewayFeature.Keys] == true } }
        served = false
        val error = runCatching { s.call("keys.test") }.exceptionOrNull() as? RpcException
        assertEquals(UNKNOWN_METHOD, error?.code)
        assertTrue(s.features.isAbsent(GatewayFeature.Keys))
        val sent = fake.calls("keys.test").size
        runCatching { s.call("keys.test") }
        assertEquals("not sent again", sent, fake.calls("keys.test").size)
    }

    @Test fun aGatedCallWaitsForTheProbe() = runBlocking<Unit> {
        val features = GatewayFeatures()
        val waiting = async { runCatching { features.require("keys.list", GatewayFeature.Keys) } }
        delay(100)
        assertFalse(waiting.isCompleted)
        features.set(GatewayFeature.Keys, true)
        assertTrue(waiting.await().isSuccess)
    }
}
