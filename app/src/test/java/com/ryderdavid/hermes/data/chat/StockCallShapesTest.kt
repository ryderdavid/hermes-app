package com.ryderdavid.hermes.data.chat

import com.ryderdavid.hermes.core.model.PendingRequest
import com.ryderdavid.hermes.core.network.FakeStockGateway
import com.ryderdavid.hermes.core.network.GatewaySocket
import com.ryderdavid.hermes.core.network.SocketState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * The calls the chat transport makes, against a fake of stock Hermes: each carries exactly the
 * keys stock's canonical contract takes (verified live against Hermes v1.0.3).
 */
class StockCallShapesTest {
    private val fake = FakeStockGateway()
    private lateinit var socket: GatewaySocket
    private lateinit var transport: SocketChatTransport
    private val scope = CoroutineScope(Dispatchers.IO)
    private val events = MutableSharedFlow<ChatEvent>(replay = 64)

    private val sid = "local-abc"
    private var revision = 0
    private var generation = 0

    private fun snapshot() = """"result":{"session_id":"$sid","stored_session_id":"$sid","messages":[],"message_count":1,"running":false,
        "revision":$revision,"execution_generation":$generation,"queue_held":false,"pending":[],"prompts":[],"open_requests":[]}"""

    @Before
    fun setUp(): Unit = runBlocking {
        fake.answer = { method, params ->
            when (method) {
                "session.create", "session.resume" -> snapshot()
                "session.mutate" -> {
                    val op = (params["operation"] as JsonPrimitive).content
                    revision++
                    if (op != "branch") generation++
                    val extra = if (op == "branch") ""","branched_session_id":"local-child","copied_messages":2""" else ""
                    """"result":{"session_id":"$sid","operation":"$op","revision":$revision,"execution_generation":$generation$extra}"""
                }
                "approval.respond", "clarify.respond" -> """"result":{"status":"resolved","prompt_id":"${(params["prompt_id"] as JsonPrimitive).content}"}"""
                else -> fake.default(method)
            }
        }
        socket = fake.start()
        socket.start()
        withTimeout(5_000) { socket.state.first { it == SocketState.Ready } }
        transport = SocketChatTransport(socket)
        scope.launch { transport.events().collect { events.emit(it) } }
        delay(100)
        transport.bind(null, "m", null)
        Unit
    }

    @After
    fun tearDown() {
        transport.close()
        scope.cancel()
        socket.close()
        fake.stop()
    }

    private fun JsonObject.sentKeys(): Set<String> = keys.filter { it != "profile" }.toSet()
    private fun JsonObject.s(key: String) = (this[key] as? JsonPrimitive)?.content

    @Test fun clientCapabilitiesSendsOnlyWhatStockTakes() {
        // Two calls, each with only what stock takes: the capabilities, then the client's identity
        // on its own (an older backend refuses only that one).
        val calls = fake.calls("client.capabilities")
        assertEquals(listOf(setOf("server_requests"), setOf("client")), calls.map { it.sentKeys() })
        val client = calls[1]["client"] as JsonObject
        assertEquals("hermes-android", client.s("name"))
        assertEquals("mobile", client.s("kind"))
        assertEquals(setOf("name", "version", "kind"), client.keys)
    }

    @Test fun promptSubmitAsksForTheClarifyBatchAndSendsNoRoute() = runBlocking {
        transport.send("hello", emptyList(), emptyList(), null, "quick")
        val submit = fake.calls("prompt.submit").single()
        assertEquals(setOf("session_id", "text", "submission_id", "clarify_batch"), submit.sentKeys())
        assertEquals("true", submit.s("clarify_batch"))
    }

    @Test fun interruptNamesTheTurnsGeneration() = runBlocking {
        fake.event("message.start", sid, """{"turn_id":"t"}""", generation = 4)
        delay(200)
        transport.interrupt()
        val call = fake.calls("session.interrupt").single()
        assertEquals(setOf("session_id", "execution_generation"), call.sentKeys())
        assertEquals("4", call.s("execution_generation"))
    }

    @Test fun staleInterruptIsRetriedAtTheSnapshotsGeneration() = runBlocking {
        var refused = false
        val base = fake.answer
        fake.answer = { method, params ->
            if (method == "session.interrupt" && !refused) {
                refused = true
                """"error":{"code":4001,"message":"stale_generation","data":{"reason":"stale_generation"}}"""
            } else base(method, params)
        }
        generation = 7
        transport.interrupt()
        val calls = fake.calls("session.interrupt")
        assertEquals(listOf("0", "7"), calls.map { it.s("execution_generation") })
    }

    @Test fun approvalEventIsAnsweredByPromptId() = runBlocking {
        fake.event(
            "approval.request", sid,
            """{"kind":"approval","prompt_id":"p1","execution_generation":3,"command":"rm -rf /tmp/x","description":"delete","choices":["once","deny","session","always"]}""",
            generation = 3,
        )
        val request = (withTimeout(3_000) { events.first { it is ChatEvent.Request } } as ChatEvent.Request).request
        assertTrue(request is PendingRequest.Approval)
        assertNull(request.wireId)
        assertEquals("p1", request.requestId)
        transport.answer(request, RequestAnswer.Approval("deny"))
        val call = fake.calls("approval.respond").single()
        assertEquals(setOf("session_id", "execution_generation", "prompt_id", "choice"), call.sentKeys())
        assertEquals(listOf(sid, "3", "p1", "deny"), listOf(call.s("session_id"), call.s("execution_generation"), call.s("prompt_id"), call.s("choice")))
    }

    @Test fun clarifyEventIsAnsweredByPromptId() = runBlocking {
        fake.event(
            "clarify.request", sid,
            """{"kind":"clarify","prompt_id":"c1","execution_generation":2,"question":"Pick","choices":["apple (Recommended)","pear"],"multi_select":false}""",
            generation = 2,
        )
        val request = (withTimeout(3_000) { events.first { it is ChatEvent.Request } } as ChatEvent.Request).request as PendingRequest.Clarify
        assertEquals(listOf("apple", "pear"), request.questions.single().choices)
        assertEquals("apple", request.questions.single().recommended)
        transport.answer(request, RequestAnswer.Clarify(mapOf(request.questions.single().id to "pear")))
        val call = fake.calls("clarify.respond").single()
        assertEquals(setOf("session_id", "execution_generation", "prompt_id", "answer"), call.sentKeys())
        assertEquals(listOf("2", "c1", "pear"), listOf(call.s("execution_generation"), call.s("prompt_id"), call.s("answer")))
    }

    @Test fun clarifyBatchIsAnsweredOnTheServerRequest() = runBlocking {
        fake.request(
            "srq-1", "clarify",
            """{"session_id":"$sid","questions":[{"qid":"q0","question":"Color","choices":["red","blue"]},{"qid":"q1","question":"Size","choices":["S","L"]}]}""",
        )
        val request = (withTimeout(3_000) { events.first { it is ChatEvent.Request } } as ChatEvent.Request).request
        transport.answer(request, RequestAnswer.Clarify(mapOf("q0" to "blue", "q1" to "")))
        delay(200)
        val reply = fake.frames.single { it.id == "srq-1" && it.method == null }.result!!
        assertEquals("""{"answers":{"q0":"blue","q1":null}}""", reply.toString())
    }

    @Test fun declinedSecretAnswersAnEmptyValue() = runBlocking {
        fake.request("srq-2", "secret", """{"session_id":"$sid","env_var":"API_KEY","prompt":"Key?"}""")
        val request = (withTimeout(3_000) { events.first { it is ChatEvent.Request } } as ChatEvent.Request).request
        transport.answer(request, RequestAnswer.Secret(null))
        delay(200)
        assertEquals("""{"value":""}""", fake.frames.single { it.id == "srq-2" && it.method == null }.result.toString())
        assertTrue(fake.calls("secret.respond").isEmpty())
    }

    @Test fun modelPickIsASessionMutation() = runBlocking {
        revision = 5; generation = 2
        fake.event("session.info", sid, """{"revision":5,"execution_generation":2}""", generation = 2)
        delay(200)
        transport.setModel("google-ai-ultra", "gemini-4-hydrogen")
        val call = fake.calls("session.mutate").single()
        assertEquals(setOf("session_id", "request_id", "expected_revision", "expected_generation", "operation", "payload"), call.sentKeys())
        assertEquals(listOf("5", "2", "model"), listOf(call.s("expected_revision"), call.s("expected_generation"), call.s("operation")))
        assertEquals("""{"model":"gemini-4-hydrogen","provider":"google-ai-ultra"}""", call["payload"].toString())
        assertTrue(fake.calls("config.set").isEmpty())
    }

    @Test fun mutationsFollowTheirOwnReceipts() = runBlocking {
        transport.setModel(null, "m2")
        transport.branch(null)
        val calls = fake.calls("session.mutate")
        assertEquals("""{"model":"m2"}""", calls[0]["payload"].toString())
        // The second names the revision and generation the first reached.
        assertEquals(listOf("1", "1"), listOf(calls[1].s("expected_revision"), calls[1].s("expected_generation")))
    }

    @Test fun projectMoveIsASidebarMutation() = runBlocking {
        transport.setProjectMembership("p_b92482bc")
        val call = fake.calls("session.mutate").single()
        assertEquals("sidebar", call.s("operation"))
        assertEquals(setOf("session_id", "request_id", "expected_revision", "expected_generation", "operation", "payload"), call.sentKeys())
        assertEquals("""{"project_membership":{"state":"assigned","project_id":"p_b92482bc"}}""", call["payload"].toString())
        transport.setProjectMembership(null)
        assertEquals("""{"project_membership":{"state":"detached"}}""", fake.calls("session.mutate").last()["payload"].toString())
    }

    @Test fun branchIsASessionMutation() = runBlocking {
        val child = transport.branch(207L)
        assertEquals("local-child", child)
        val call = fake.calls("session.mutate").single()
        assertEquals("branch", call.s("operation"))
        assertEquals("""{"through_message_id":207}""", call["payload"].toString())
        assertEquals("""{}""", run { transport.branch(null); fake.calls("session.mutate").last()["payload"].toString() })
        assertTrue(fake.calls("session.branch_whole").isEmpty() && fake.calls("session.branch").isEmpty())
    }

    @Test fun revisionConflictIsRetriedAtTheNamedFences() = runBlocking {
        var refused = false
        val base = fake.answer
        fake.answer = { method, params ->
            if (method == "session.mutate" && !refused) {
                refused = true
                """"error":{"code":4001,"message":"revision_conflict","data":{"reason":"revision_conflict","revision":9,"execution_generation":4}}"""
            } else base(method, params)
        }
        transport.setModel(null, "m3")
        val calls = fake.calls("session.mutate")
        assertEquals(2, calls.size)
        assertEquals(listOf("9", "4"), listOf(calls[1].s("expected_revision"), calls[1].s("expected_generation")))
    }

    @Test fun openPromptsComeBackOnResume() = runBlocking {
        val base = fake.answer
        fake.answer = { method, params ->
            if (method == "session.resume") {
                """"result":{"session_id":"$sid","stored_session_id":"$sid","messages":[],"message_count":2,"running":true,"revision":1,"execution_generation":6,
                "pending":[],"prompts":[{"kind":"approval","prompt_id":"p9","execution_generation":6,"command":"ls","choices":["once","deny"]}],"open_requests":[]}"""
            } else base(method, params)
        }
        transport.close()
        transport = SocketChatTransport(socket)
        scope.launch { transport.events().collect { events.emit(it) } }
        delay(100)
        transport.bind(sid, null, null)
        val request = (withTimeout(3_000) { events.first { it is ChatEvent.Request && it.request.requestId == "p9" } } as ChatEvent.Request).request
        assertEquals(false, (request as PendingRequest.Approval).allowPermanent)
        transport.answer(request, RequestAnswer.Approval("once"))
        assertEquals("6", fake.calls("approval.respond").single().s("execution_generation"))
    }

    /** hermes-app-awg: a turn lost across a restart, as stock's `session.resume` lists it. */
    private fun pausedSnapshot() = """"result":{"session_id":"$sid","stored_session_id":"$sid","messages":[],"message_count":4,"running":false,
        "revision":2,"execution_generation":3,"queue_held":false,"prompts":[],"open_requests":[],"pending":[
        {"admission_id":"adm-lost","ref":{"profile_id":"default","session_id":"$sid"},"sequence":7,"status":"unknown","outcome":null,"authority_epoch":5,"execution_generation":3,"input_id":"i1","text":"build it"},
        {"admission_id":"adm-held","ref":{"profile_id":"default","session_id":"$sid"},"sequence":8,"status":"queued","outcome":null,"authority_epoch":5,"execution_generation":null,"input_id":"i2","text":"Are you stuck?"}]}"""

    private suspend fun rebindPaused() {
        val base = fake.answer
        fake.answer = { method, params -> if (method == "session.resume") pausedSnapshot() else base(method, params) }
        transport.close()
        transport = SocketChatTransport(socket)
        scope.launch { transport.events().collect { events.emit(it) } }
        delay(100)
        transport.bind(sid, null, null)
    }

    @Test fun aLostTurnOnResumePausesTheChatAndDiscardSendsWhatStockTakes() = runBlocking {
        rebindPaused()
        val lost = (withTimeout(3_000) { events.first { it is ChatEvent.Paused && it.lost != null } } as ChatEvent.Paused).lost!!
        assertEquals(LostTurn("adm-lost", 3, held = 1), lost)

        transport.resolveLostTurn(lost)
        val call = fake.calls("prompt.resolve_unknown").single()
        assertEquals(setOf("session_id", "admission_id", "execution_generation"), call.sentKeys())
        assertEquals(listOf(sid, "adm-lost", "3"), listOf(call.s("session_id"), call.s("admission_id"), call.s("execution_generation")))
    }

    @Test fun aSendThatNoTurnPicksUpReadsThePauseAgain() = runBlocking {
        rebindPaused()
        withTimeout(3_000) { events.first { it is ChatEvent.Paused && it.lost != null } }
        val resumesBefore = fake.calls("session.resume").size
        transport.send("still there?", emptyList(), emptyList(), null)
        withTimeout(SocketChatTransport.PAUSE_CHECK_DELAY_MS + 3_000) {
            while (events.replayCache.count { it is ChatEvent.Paused && it.lost != null } < 2) delay(50)
        }
        assertEquals(resumesBefore + 1, fake.calls("session.resume").size)
    }

    @Test fun aSendWhoseTurnStartsDoesNotReadTheSnapshot() = runBlocking {
        val resumesBefore = fake.calls("session.resume").size
        transport.send("hi", emptyList(), emptyList(), null)
        fake.event("message.start", sid, "{}")
        delay(SocketChatTransport.PAUSE_CHECK_DELAY_MS + 500)
        assertEquals(resumesBefore, fake.calls("session.resume").size)
        assertTrue(events.replayCache.none { it is ChatEvent.Paused && it.lost != null })
    }
}

