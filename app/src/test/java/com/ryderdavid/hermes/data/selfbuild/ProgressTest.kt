package com.ryderdavid.hermes.data.selfbuild

import com.ryderdavid.hermes.core.json.HermesJson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** `progress` and `build.apk.version_code` (protocol §2): read when sent, rebuilt when not. */
class ProgressTest {
    private fun runOf(json: String): Run =
        SelfBuildWire.list(HermesJson.parseToJsonElement("""{"runs":[$json]}""")).runs.single()

    private val head = """"id":"x","created_at":1,"updated_at":1,"request":"@Hermes x""""

    @Test fun progressIsReadAsSent() {
        val run = runOf(
            """{$head,"state":"promoted","build":{"id":"app-stable-3.0.0-compose.38","target":"app","channel":"stable","version":"3.0.0-compose.38",
               "apk":{"sha256":"ab","size":1,"package":"p","version_code":38}},
               "progress":{"device":{"state":"passed","seen":"connected","device":"KFONWI","android":"9","reason":"","from":"dev","new":1},
                           "main":{"state":"done","version":"3.0.0-compose.38","version_code":38,"tag":"v3.0.0-compose.38","at":1797000000.0,"with":2}}}""",
        )
        assertEquals(38L, run.build!!.apk!!.versionCode)
        val progress = run.marksSource
        assertEquals("Opened on KFONWI (Android 9): connected.", progress.device!!.check.line)
        assertEquals(ProgressDevice.FROM_DEV, progress.device!!.from)
        assertEquals(ProgressMain.STATE_DONE, progress.main.state)
        assertEquals(38L, progress.main.versionCode)
        assertEquals(2, progress.main.with)
    }

    @Test fun anOlderGatewaySendsNoProgressAndTheMarksComeFromTheStateAndTheBuild() {
        val ready = runOf(
            """{$head,"state":"ready","build":{"id":"app-dev-0007","target":"app","channel":"dev","version":"v",
               "device_check":{"state":"passed","seen":"main","device":"KFONWI","android":"9"}}}""",
        )
        assertNull(ready.progress)
        assertEquals("Opened on KFONWI (Android 9): the main screen.", ready.marksSource.device!!.check.line)
        assertEquals(ProgressDevice.FROM_DEV, ready.marksSource.device!!.from)
        assertEquals(ProgressMain.STATE_TODO, ready.marksSource.main.state)

        val promoted = runOf(
            """{$head,"state":"promoted","build":{"id":"app-stable-3.0.0-compose.36","target":"app","channel":"stable","version":"3.0.0-compose.36","tag":"v3.0.0-compose.36"}}""",
        )
        assertEquals(ProgressMain.STATE_DONE, promoted.marksSource.main.state)
        assertEquals("3.0.0-compose.36", promoted.marksSource.main.version)
        assertNull(promoted.marksSource.main.versionCode)
        assertEquals(DeviceCheck.STATE_NOT_TRIED, promoted.marksSource.device!!.state)

        assertEquals(ProgressMain.STATE_DOING, runOf("""{$head,"state":"promoting"}""").marksSource.main.state)
        assertEquals(
            ProgressMain.STATE_FAILED,
            runOf("""{$head,"state":"failed","error":{"phase":"promoting","summary":"x"}}""").marksSource.main.state,
        )
        val working = runOf("""{$head,"state":"working"}""").marksSource
        assertNull(working.device)
        assertEquals(ProgressMain.STATE_TODO, working.main.state)
    }

    @Test fun aRunThatWasTakenBackHasNoProgress() {
        assertNull(runOf("""{$head,"state":"rolled_back","progress":null}""").progress)
    }
}
