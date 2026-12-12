package com.ryderdavid.hermes.data.selfbuild

import com.ryderdavid.hermes.core.json.HermesJson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The list of a dev gateway (protocol §10): it says so, and a run names what is done on main. */
class DevGatewayListTest {
    private fun list(json: String) = SelfBuildWire.list(HermesJson.parseToJsonElement(json))

    @Test
    fun `a dev gateway's list says so and its run names the actions of the main gateway`() {
        val listed = list(
            """{"runs":[{"id":"sb_1","state":"ready","actions":["abandon"],"main_actions":["promote"]}],
               "enabled":true,"actions":[],"gateway":{"role":"dev"}}""",
        )
        assertTrue(listed.fromDevGateway)
        val run = listed.runs.single()
        assertFalse(run.can(RunAction.PROMOTE))
        assertTrue(run.onMainOnly(RunAction.PROMOTE))
        assertFalse(run.onMainOnly(RunAction.ABANDON))
        assertFalse(run.onMainOnly(RunAction.ROLLBACK))
    }

    @Test
    fun `the main gateway and any older gateway send no role and no main actions`() {
        val listed = list("""{"runs":[{"id":"sb_1","state":"ready","actions":["abandon","promote"]}],"actions":["promote_all"]}""")
        assertNull(listed.gatewayRole)
        assertFalse(listed.fromDevGateway)
        assertTrue(listed.runs.single().can(RunAction.PROMOTE))
        assertFalse(listed.runs.single().onMainOnly(RunAction.PROMOTE))
        assertEquals(emptyList<String>(), listed.runs.single().mainActions)
    }

    @Test
    fun `a role this app does not know, or a malformed one, is not a dev gateway`() {
        assertFalse(list("""{"runs":[],"gateway":{"role":"main"}}""").fromDevGateway)
        assertFalse(list("""{"runs":[],"gateway":"dev"}""").fromDevGateway)
        assertFalse(list("""{"runs":[],"gateway":{"role":7}}""").fromDevGateway)
    }
}
