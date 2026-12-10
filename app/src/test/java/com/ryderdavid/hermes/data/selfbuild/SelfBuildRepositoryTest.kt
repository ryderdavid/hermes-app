package com.ryderdavid.hermes.data.selfbuild

import com.ryderdavid.hermes.core.network.GatewayEvent
import com.ryderdavid.hermes.core.json.HermesJson
import com.ryderdavid.hermes.core.network.HttpException
import com.ryderdavid.hermes.core.network.RpcException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SelfBuildRepositoryTest {
    private fun runJson(run: Run): JsonObject = HermesJson.encodeToJsonElement(Run.serializer(), run).jsonObject
    private fun listJson(vararg runs: Run, channels: Channels = Channels(), enabled: Boolean? = null): JsonElement = buildJsonObject {
        put("runs", buildJsonArray { runs.forEach { add(runJson(it)) } })
        enabled?.let { put("enabled", it) }
        put("channels", HermesJson.encodeToJsonElement(Channels.serializer(), channels))
    }

    private class FakeBackend(
        override val hasSocket: Boolean = true,
        override var socketReady: Boolean = true,
        var rpc: suspend (String, JsonObject) -> JsonElement = { _, _ -> JsonObject(emptyMap()) },
        var rest: suspend (Int) -> JsonElement = { JsonObject(emptyMap()) },
    ) : SelfBuildBackend {
        val calls = mutableListOf<String>()
        override suspend fun rpc(method: String, params: JsonObject): JsonElement { calls += method; return rpc.invoke(method, params) }
        override suspend fun restList(limit: Int): JsonElement { calls += "REST"; return rest.invoke(limit) }
    }

    private class Harness(scope: TestScope, val backend: FakeBackend, val store: SelfBuildStore = MemorySelfBuildStore()) {
        val events = MutableSharedFlow<GatewayEvent>(extraBufferCapacity = 16)
        val ready = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
        val repo = SelfBuildRepository(scope.backgroundScope, backend, events, ready, store, "c1")
        val notices = mutableListOf<SelfBuildNotice>()
        init { scope.backgroundScope.launch { repo.notices.collect { notices += it } } }
        suspend fun event(run: Run, session: String? = null, channels: Channels? = null) = events.emit(
            GatewayEvent(
                SelfBuildWire.EVENT, session,
                buildJsonObject {
                    put("run", HermesJson.encodeToJsonElement(Run.serializer(), run))
                    if (channels != null) put("channels", HermesJson.encodeToJsonElement(Channels.serializer(), channels))
                },
                null,
            ),
        )
    }

    private fun test(block: suspend TestScope.() -> Unit) = runTest(UnconfinedTestDispatcher()) { block() }

    @Test fun mergeKeepsTheNewerRunAndSortsNewestFirst() {
        val old = run("a", "working", created = 10.0, updated = 20.0)
        val merged = SelfBuildRepository.mergeRuns(listOf(old), listOf(run("a", "ready", created = 10.0, updated = 30.0), run("b", "filing", created = 50.0)))
        assertEquals(listOf("b", "a"), merged.map { it.id })
        assertEquals(RunState.Ready, merged[1].state)
        // An older copy (a late list answer) does not undo a newer event.
        val kept = SelfBuildRepository.mergeRuns(merged, listOf(run("a", "working", created = 10.0, updated = 25.0)))
        assertEquals(RunState.Ready, kept.first { it.id == "a" }.state)
    }

    @Test fun aFreshListDropsRunsItNoLongerCarriesButKeepsOneThatBeatIt() {
        val held = listOf(run("gone", "ready", created = 5.0), run("kept", "working", created = 10.0), run("new", "filing", created = 99.0))
        val next = SelfBuildRepository.replaceRuns(held, listOf(run("kept", "checking", created = 10.0, updated = 11.0)))
        assertEquals(listOf("new", "kept"), next.map { it.id })
        assertEquals(RunState.Checking, next[1].state)
    }

    @Test fun unknownStatesAndFieldsDoNotBreakTheList() {
        val body = HermesJson.parseToJsonElement(
            """{"runs":[{"id":"x","state":"teleporting","created_at":1,"updated_at":1,"request":"@Hermes x","new_field":{"a":1}},{"state":"ready"},{"id":"y","state":"ready","build":{"id":"b","version":"v","apk":{"sha256":"s","size":1,"package":"p","extra":true}}}],"channels":{"app":{"dev":{"current":null}}}}""",
        )
        val list = SelfBuildWire.list(body)
        assertEquals(listOf("x", "y"), list.runs.map { it.id })
        assertEquals(RunState.Unknown, list.runs[0].state)
        assertTrue(list.runs[1].build!!.installable)
    }

    @Test fun refreshListsOverTheSocketAndMarksTheFeatureSupported() = test {
        val h = Harness(this, FakeBackend(rpc = { _, _ -> listJson(run("a", "working"), channels = Channels(app = ChannelPair(dev = Channel(current = appBuild())))) }))
        assertFalse(h.repo.supported.value)
        h.repo.refresh()
        assertTrue(h.repo.supported.value)
        assertEquals(listOf("a"), h.repo.runs.value.map { it.id })
        assertEquals("app-dev-0007", h.repo.channels.value.app.dev.current?.id)
        // One call: the list says everything, the feature switch included.
        assertEquals(listOf("selfbuild.list"), h.backend.calls)
        assertTrue(h.store.supported("c1"))
    }

    @Test fun everySocketReadyListsAgain() = test {
        var state = "working"
        val h = Harness(this, FakeBackend(rpc = { _, _ -> listJson(run("a", state, updated = if (state == "ready") 200.0 else 100.0)) }))
        h.ready.emit(Unit)
        assertEquals(RunState.Working, h.repo.runs.value.single().state)
        state = "ready"
        h.ready.emit(Unit)
        assertEquals(RunState.Ready, h.repo.runs.value.single().state)
        assertEquals(2, h.backend.calls.count { it == "selfbuild.list" })
    }

    private fun refusal(message: String) = RpcException(5081, message)

    @Test fun theFeatureSwitchTravelsWithTheList() = test {
        var enabled: Boolean? = false
        val h = Harness(this, FakeBackend(rpc = { _, _ -> listJson(run("a", "ready"), enabled = enabled) }))
        assertTrue(h.repo.enabled.value)
        h.repo.refresh()
        // Off: the page still lists, and nothing takes a tag as a request.
        assertTrue(h.repo.supported.value)
        assertFalse(h.repo.enabled.value)
        assertFalse(h.repo.canTag)
        assertEquals(listOf("a"), h.repo.runs.value.map { it.id })
        enabled = true
        h.repo.refresh()
        assertTrue(h.repo.canTag)
        // A gateway that does not send the field is on.
        enabled = false; h.repo.refresh(); enabled = null; h.repo.refresh()
        assertTrue(h.repo.enabled.value)
        // Listing asks nothing else of the gateway.
        assertTrue(h.backend.calls.all { it == "selfbuild.list" })
    }

    @Test fun aRefusalCarriesTheGatewaysOwnSentence() = test {
        val h = Harness(this, FakeBackend(rpc = { method, params ->
            when {
                method == "selfbuild.list" -> listJson(run("a", "failed", actions = listOf("retry")))
                method == "selfbuild.retry" -> throw refusal("Self-build is turned off (selfbuild.enabled in config.yaml).")
                else -> throw refusal("Only a run with a ready dev build can be promoted.")
            }
        }))
        h.repo.refresh()
        assertTrue(h.repo.enabled.value)
        val promote = runCatching { h.repo.promote("a") }.exceptionOrNull()
        assertTrue(promote is SelfBuildRefused)
        assertEquals("Only a run with a ready dev build can be promoted.", promote?.message)
        // The refused promote did not leave the run looking as if it were promoting.
        assertEquals(RunState.Failed, h.repo.run("a")!!.state)
        // "Turned off" on any call flips the switch.
        assertTrue(runCatching { h.repo.retry("a") }.exceptionOrNull() is SelfBuildRefused)
        assertFalse(h.repo.enabled.value)
    }

    @Test fun aPromoteThatLosesTheSocketStaysPromotingUntilTheListSaysHowItEnded() = test {
        var after = "ready"
        val h = Harness(this, FakeBackend(rpc = { method, _ ->
            when (method) {
                "selfbuild.list" -> listJson(run("a", after, updated = if (after == "ready") 100.0 else 300.0, actions = listOf("promote")))
                "selfbuild.promote" -> throw RpcException(-1, "Connection closed", "transport_closed")
                else -> throw refusal("target must be app or gateway")
            }
        }))
        h.repo.refresh()
        // The gateway restarts to promote itself: the lost answer is not an error.
        assertNull(h.repo.promote("a"))
        assertEquals(RunState.Promoting, h.repo.run("a")!!.state)
        after = "promoted"
        h.ready.emit(Unit)
        assertEquals(RunState.Promoted, h.repo.run("a")!!.state)
    }

    @Test fun aMainRollbackIsPendingUntilTheChannelChanges() = test {
        val v17 = appBuild("app-main-17", "3.0.0-compose.17", channel = "stable")
        val v18 = appBuild("app-main-18", "3.0.0-compose.18", channel = "stable")
        val before = Channels(app = ChannelPair(stable = Channel(current = v17)))
        val h = Harness(this, FakeBackend(rpc = { method, _ ->
            when (method) {
                "selfbuild.list" -> listJson(run("a", "promoted", build = v17, actions = listOf("rollback")), channels = before)
                // Returns at once, with the channels as they were and the run still promoted (§8).
                "selfbuild.rollback" -> buildJsonObject {
                    put("channels", HermesJson.encodeToJsonElement(Channels.serializer(), before))
                    put("run", runJson(run("a", "promoted", build = v17, updated = 200.0, phase = "Rolling back")))
                }
                else -> throw refusal("target must be app or gateway")
            }
        }))
        h.repo.refresh()
        h.repo.rollback(BuildTarget.App, SelfBuildWire.CHANNEL_STABLE)
        assertEquals(mapOf("app:stable" to "app-main-17"), h.repo.pendingRollbacks.value)
        assertEquals(RunState.Promoted, h.repo.run("a")!!.state)
        // The new release arrives with the run's event: the wait is over.
        h.event(run("a", "rolled_back", build = v17, updated = 300.0), channels = Channels(app = ChannelPair(stable = Channel(current = v18, previous = v17))))
        assertTrue(h.repo.pendingRollbacks.value.isEmpty())
        assertEquals(RunState.RolledBack, h.repo.run("a")!!.state)
    }

    @Test fun aDevRollbackThatSwapsAtOnceIsNotPending() = test {
        val six = appBuild("app-dev-0006", "3.0.0-compose.16-dev.6")
        val seven = appBuild()
        val h = Harness(this, FakeBackend(rpc = { method, _ ->
            when (method) {
                "selfbuild.list" -> listJson(run("a", "ready", build = seven), channels = Channels(app = ChannelPair(dev = Channel(current = seven, previous = six))))
                "selfbuild.rollback" -> buildJsonObject { put("channels", HermesJson.encodeToJsonElement(Channels.serializer(), Channels(app = ChannelPair(dev = Channel(current = six, previous = seven))))) }
                else -> throw refusal("target must be app or gateway")
            }
        }))
        h.repo.refresh()
        h.repo.rollback(BuildTarget.App, SelfBuildWire.CHANNEL_DEV)
        assertTrue(h.repo.pendingRollbacks.value.isEmpty())
    }

    @Test fun aGatewayWithoutTheMethodLeavesTheFeatureHidden() = test {
        val store = MemorySelfBuildStore().apply { setSupported("c1", true) }
        val h = Harness(this, FakeBackend(rpc = { _, _ -> throw RpcException(-32601, "Method not found") }), store)
        h.repo.refresh()
        assertFalse(h.repo.supported.value)
        assertTrue(h.repo.runs.value.isEmpty())
        assertNull(h.repo.error.value)
        assertFalse(store.supported("c1"))
        assertEquals(listOf("selfbuild.list"), h.backend.calls) // no REST attempt after a clear "no"
    }

    @Test fun withoutASocketItListsOverRestAndA404MeansUnsupported() = test {
        val ok = Harness(this, FakeBackend(hasSocket = false, socketReady = false, rest = { listJson(run("a", "ready", actions = listOf("promote", "abandon"))) }))
        assertTrue(ok.repo.supported.value) // listed at once on creation
        assertEquals(listOf("REST"), ok.backend.calls)
        assertFalse(ok.repo.canAct)
        // Read-only: what the gateway would allow cannot be done from here, so none of it is offered.
        assertTrue(ok.repo.run("a")!!.actions.isEmpty())
        val missing = Harness(this, FakeBackend(hasSocket = false, socketReady = false, rest = { throw HttpException(404, "not found") }))
        assertFalse(missing.repo.supported.value)
        assertNull(missing.repo.error.value)
    }

    @Test fun aDroppedSocketFallsBackToRest() = test {
        val h = Harness(this, FakeBackend(socketReady = false, rest = { listJson(run("a", "building")) }))
        h.repo.refresh()
        assertEquals(listOf("REST"), h.backend.calls)
        assertEquals(RunState.Building, h.repo.runs.value.single().state)
    }

    @Test fun eventsAreTakenWhateverSessionTheyName() = test {
        val h = Harness(this, FakeBackend(rpc = { _, _ -> listJson() }))
        h.repo.refresh()
        h.event(run("a", "working", session = "ws-9"), session = "ws-9")
        h.event(run("b", "filing", created = 200.0, session = null), session = null)
        assertEquals(listOf("b", "a"), h.repo.runs.value.map { it.id })
        h.event(run("a", "ready", updated = 150.0, session = "ws-9", build = appBuild()), session = "some-other-chat", channels = Channels(app = ChannelPair(dev = Channel(current = appBuild()))))
        assertEquals(RunState.Ready, h.repo.run("a")!!.state)
        assertEquals("app-dev-0007", h.repo.channels.value.app.dev.current?.id)
    }

    @Test fun anEventAloneProvesTheGatewayKnowsSelfBuild() = test {
        val h = Harness(this, FakeBackend())
        h.event(run("a", "filing"))
        assertTrue(h.repo.supported.value)
    }

    @Test fun theFirstSyncTellsOnlyWhatWaitsOnThePerson() = test {
        val h = Harness(this, FakeBackend(rpc = { _, _ ->
            listJson(run("done", "promoted", created = 1.0), run("broke", "failed", created = 2.0), run("waiting", "ready", created = 3.0))
        }))
        h.repo.refresh()
        // A build that is ready on a server just added is news; its old history is not.
        assertEquals(listOf("waiting"), h.notices.map { it.run.id })
        h.repo.refresh()
        assertEquals(1, h.notices.size)
    }

    @Test fun eachStateIsToldOnce() = test {
        val h = Harness(this, FakeBackend(rpc = { _, _ -> listJson(run("old", "promoted", created = 1.0)) }))
        h.repo.refresh()
        assertTrue(h.notices.isEmpty())
        h.event(run("a", "working", created = 50.0))
        assertTrue(h.notices.isEmpty())
        h.event(run("a", "ready", created = 50.0, updated = 60.0))
        h.event(run("a", "ready", created = 50.0, updated = 61.0, phase = "still ready"))
        h.repo.refresh()
        assertEquals(listOf(NoticeKind.Ready), h.notices.map { it.kind })
        assertEquals("a", h.notices.single().run.id)
    }

    @Test fun whatWasToldSurvivesARestart() = test {
        val store = MemorySelfBuildStore()
        val first = Harness(this, FakeBackend(rpc = { _, _ -> listJson() }), store)
        first.repo.refresh()
        first.event(run("a", "failed", error = RunError("checking", "2 tests failed")))
        assertEquals(1, first.notices.size)
        // A new process: the same run is listed again, and a newer one finished while offline.
        val second = Harness(this, FakeBackend(rpc = { _, _ -> listJson(run("a", "failed"), run("b", "ready", created = 300.0)) }), store)
        second.repo.refresh()
        assertEquals(listOf("b"), second.notices.map { it.run.id })
    }

    @Test fun aRetryThatFailsAgainIsToldAgain() = test {
        val h = Harness(this, FakeBackend(rpc = { _, _ -> listJson() }))
        h.repo.refresh()
        h.event(run("a", "failed", updated = 1.0))
        h.event(run("a", "working", updated = 2.0, attempt = 2))
        h.event(run("a", "failed", updated = 3.0, attempt = 2))
        assertEquals(2, h.notices.size)
    }

    @Test fun actionsCallTheirMethodsAndFoldTheAnswerIn() = test {
        val seen = mutableListOf<Pair<String, JsonObject>>()
        val h = Harness(
            this,
            FakeBackend(rpc = { method, params ->
                seen += method to params
                when (method) {
                    "selfbuild.list" -> listJson(run("a", "ready", actions = listOf("promote")))
                    "selfbuild.promote" -> buildJsonObject { put("run", runJson(run("a", "promoting", updated = 500.0))) }
                    "selfbuild.rollback" -> buildJsonObject {
                        put("channels", HermesJson.encodeToJsonElement(Channels.serializer(), Channels(app = ChannelPair(dev = Channel(current = appBuild("app-dev-0006", "3.0.0-compose.16-dev.6"))))))
                        put("run", runJson(run("a", "rolled_back", updated = 600.0)))
                    }
                    "selfbuild.log" -> buildJsonObject { put("text", "line 1\nline 2") }
                    "selfbuild.start" -> buildJsonObject { put("run", runJson(run("n", "filing", created = 900.0))) }
                    else -> buildJsonObject { put("run", runJson(run("a", "working", updated = 700.0))) }
                }
            }),
        )
        h.repo.refresh()
        assertEquals(RunState.Promoting, h.repo.promote("a")?.state)
        assertEquals(RunState.Promoting, h.repo.run("a")!!.state)
        val channels = h.repo.rollback(BuildTarget.App, SelfBuildWire.CHANNEL_DEV)
        assertEquals("app-dev-0006", channels.app.dev.current?.id)
        assertEquals("app-dev-0006", h.repo.channels.value.app.dev.current?.id)
        assertEquals(RunState.RolledBack, h.repo.run("a")!!.state)
        assertEquals("line 1\nline 2", h.repo.log("a"))
        h.repo.start("the list jumps", sessionId = "ws-1", target = BuildTarget.Gateway)
        assertEquals("n", h.repo.runs.value.first().id)
        h.repo.answer("a", optionId = "app")
        val byMethod = seen.toMap()
        assertEquals("\"app\"", byMethod.getValue("selfbuild.rollback")["target"].toString())
        assertEquals("\"dev\"", byMethod.getValue("selfbuild.rollback")["channel"].toString())
        assertEquals("\"gateway\"", byMethod.getValue("selfbuild.start")["target"].toString())
        assertEquals("\"ws-1\"", byMethod.getValue("selfbuild.start")["session_id"].toString())
        assertEquals("\"app\"", byMethod.getValue("selfbuild.answer")["option_id"].toString())
    }

    @Test fun aRunIsFoundForTheMessageThatStartedIt() {
        val runs = listOf(
            run("a", "ready", created = 100.0, session = "ws-1", request = "@Hermes fix it"),
            run("b", "working", created = 200.0, session = "ws-1", request = "@Hermes fix it"),
            run("c", "working", created = 150.0, session = "ws-2", request = "@Hermes fix it"),
            run("d", "working", created = 160.0, session = "ws-1", request = "@Hermes something else"),
        )
        assertEquals("b", SelfBuildRepository.runFor(runs, setOf("ws-1"), "@Hermes fix it")!!.id)
        assertEquals("a", SelfBuildRepository.runFor(runs, setOf("ws-1"), "@Hermes fix it", 101_000)!!.id)
        assertEquals("c", SelfBuildRepository.runFor(runs, setOf("rt-2", "ws-2"), " @Hermes fix it ")!!.id)
        assertNull(SelfBuildRepository.runFor(runs, setOf("ws-3"), "@Hermes fix it"))
        assertNull(SelfBuildRepository.runFor(runs, setOf("ws-1"), "@Hermes fix"))
    }
}
