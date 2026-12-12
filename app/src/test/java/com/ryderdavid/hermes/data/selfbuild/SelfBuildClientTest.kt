package com.ryderdavid.hermes.data.selfbuild

import com.ryderdavid.hermes.core.json.HermesJson
import com.ryderdavid.hermes.core.network.ConnectCalls
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** `selfbuild.client` and a run's `source` (protocol §11). */
class SelfBuildClientTest {
    @Test
    fun `a dev build says its number, its bead and its commit`() {
        val params = SelfBuildClient.params("dev", "3.0.0-compose.42-dev.14", 14, "hermes-agent-abc", "0123abcd")
        assertEquals(
            """{"channel":"dev","version":"3.0.0-compose.42-dev.14","dev_build":14,"dev_bead":"hermes-agent-abc","dev_commit":"0123abcd"}""",
            params.toString(),
        )
    }

    @Test
    fun `the main app says its version and nothing about a dev build`() {
        assertEquals("""{"channel":"main","version":"3.0.0-compose.42"}""", SelfBuildClient.params("main", "3.0.0-compose.42", 0, "", "").toString())
        // A build of another flavour is not a dev build, whatever its fields hold.
        assertEquals("""{"channel":"main","version":"3.0.0-lab"}""", SelfBuildClient.params("lab", "3.0.0-lab", 7, "x", "y").toString())
        // A dev build made by hand has no number and no bead.
        assertEquals("""{"channel":"dev","version":"3.0.0-dev"}""", SelfBuildClient.params("dev", "3.0.0-dev", 0, "", "").toString())
    }

    @Test
    fun `once installed, every connect makes the call with this app's own build`() = runBlocking {
        SelfBuildClient.install()
        val calls = ConnectCalls.all()
        assertEquals(SelfBuildClient.own(), calls[SelfBuildClient.METHOD])
        assertTrue(calls.getValue(SelfBuildClient.METHOD).containsKey("channel"))
    }

    @Test
    fun `a run says where it came from`() {
        val run = SelfBuildWire.run(HermesJson.parseToJsonElement(
            """{"id":"sb_1","state":"working","source":{"gateway":"dev","app":{"channel":"dev","version":"3.0.0-compose.42-dev.14","dev_build":14,"dev_bead":"hermes-agent-abc"}}}""",
        ))!!
        assertTrue(run.source!!.fromDevGateway)
        assertTrue(run.source!!.app!!.isDev)
        assertEquals("Sent from dev build 14 on the dev gateway", run.source!!.line)
    }

    @Test
    fun `a run names the fixes it was built on, and an ordinary or older run names none`() {
        fun run(json: String) = SelfBuildWire.run(HermesJson.parseToJsonElement("""{"id":"sb_2","state":"ready"$json}"""))!!
        val built = run(""","built_on":[{"run_id":"sb_1","bead_id":"hermes-agent-abc","title":"The send button"},{"run_id":"sb_0","bead_id":"hermes-agent-xyz"}]""")
        assertEquals(listOf("The send button", "hermes-agent-xyz"), built.builtOn.map { it.name })
        assertEquals("sb_1", built.builtOn.first().runId)
        assertTrue(run(""","built_on":[]""").builtOn.isEmpty())
        assertTrue(run("").builtOn.isEmpty())
    }

    @Test
    fun `a run says which fixes it waits for, and an older gateway's run waits for none`() {
        fun run(json: String) = SelfBuildWire.run(HermesJson.parseToJsonElement("""{"id":"sb_2","state":"ready"$json}"""))!!
        val waiting = run(""","actions":["abandon"],"built_on":[{"run_id":"sb_1","bead_id":"hermes-agent-abc","title":"The send button"}],"waits_for":[{"run_id":"sb_1","bead_id":"hermes-agent-abc","title":"The send button"}]""")
        assertEquals(listOf("sb_1"), waiting.waitsFor.map { it.runId })
        assertFalse(waiting.can(RunAction.PROMOTE))
        assertTrue(run(""","actions":["promote"],"built_on":[],"waits_for":[]""").waitsFor.isEmpty())
        assertTrue(run(""","actions":["promote"]""").waitsFor.isEmpty())
    }

    @Test
    fun `a source without an app, from the main app, and a missing one`() {
        fun source(json: String) = SelfBuildWire.run(HermesJson.parseToJsonElement("""{"id":"sb_1","state":"ready"$json}"""))!!.source
        assertEquals("Sent on the main gateway", source(""","source":{"gateway":"main","app":null}""")!!.line)
        assertEquals("Sent from the main app on the dev gateway", source(""","source":{"gateway":"dev","app":{"channel":"main","version":"3.0.0-compose.42"}}""")!!.line)
        assertFalse(source(""","source":{"gateway":"main"}""")!!.fromDevGateway)
        assertNull(source(""","source":{"gateway":"later"}""")!!.line)
        assertNull(source(""))
    }
}
