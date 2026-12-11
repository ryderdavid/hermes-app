package com.ryderdavid.hermes.data.selfbuild

import com.ryderdavid.hermes.core.json.HermesJson
import com.ryderdavid.hermes.ui.improvements.promoteMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** `build.device_check` (protocol §2): parsed when present, harmless when absent, worded plainly. */
class DeviceCheckTest {
    private fun buildOf(deviceCheck: String?): Build {
        val extra = deviceCheck?.let { ""","device_check":$it""" }.orEmpty()
        val body = HermesJson.parseToJsonElement(
            """{"runs":[{"id":"x","state":"ready","created_at":1,"updated_at":1,"request":"@Hermes x","build":{"id":"app-dev-0007","target":"app","channel":"dev","version":"v"$extra}}]}""",
        )
        return SelfBuildWire.list(body).runs.single().build!!
    }

    @Test fun aBuildFromAnOlderGatewayHasNoCheckAndReadsAsNotTried() {
        val build = buildOf(null)
        assertNull(build.deviceCheck)
        assertEquals("Not tried on a device: no test device is set.", DeviceCheck.lineOf(build.deviceCheck))
    }

    @Test fun aPassSaysWhereItOpenedAndWhatWasSeen() {
        val check = buildOf("""{"state":"passed","seen":"connected","device":"KFONWI","android":"9","screenshot":"device.png","seconds":41,"a_new_field":1}""").deviceCheck!!
        assertTrue(check.passed)
        assertTrue(check.hasScreenshot)
        assertEquals("Opened on KFONWI (Android 9): connected.", check.line)
        assertEquals("Opened on KFONWI (Android 9): the first-run screen.", check.copy(seen = "first_run").line)
        assertEquals("Opened on KFONWI (Android 9): a screen that was not recognised.", check.copy(seen = "something-new").line)
    }

    @Test fun notTriedIsNeverWordedAsAPass() {
        val check = buildOf("""{"state":"not_tried","reason":"the device is locked","device":"KFONWI"}""").deviceCheck!!
        assertFalse(check.passed)
        assertFalse(check.hasScreenshot)
        assertEquals("Not tried on a device: the device is locked.", check.line)
        // A state this app does not know is not a pass either.
        assertEquals("Not tried on a device: no test device is set.", check.copy(state = "teleported", reason = "").line)
    }

    @Test fun thePromoteDialogSaysWhatHappenedOnTheTestDevice() {
        val opened = buildOf("""{"state":"passed","seen":"connected","device":"KFONWI","android":"9"}""").deviceCheck
        assertEquals(
            "This builds a signed release of the app. You can roll back. This phone has not run this build yet. Opened on KFONWI (Android 9): connected.",
            promoteMessage("This builds a signed release of the app.", true, opened),
        )
        // A build that was not tried says so in the dialog too: it is never left out.
        assertEquals(
            "This deploys to the live gateway and restarts it. You can roll back. Not tried on a device: no test device is set.",
            promoteMessage("This deploys to the live gateway and restarts it.", false, null),
        )
    }

    @Test fun whenAndHowLongAreParsedAndOptional() {
        val check = buildOf("""{"state":"passed","seen":"connected","at":1765430000.0,"seconds":41}""").deviceCheck!!
        assertEquals(1765430000.0, check.at!!, 0.0)
        assertEquals(41.0, check.seconds!!, 0.0)
        // An older gateway sends neither: both stay unknown.
        val older = buildOf("""{"state":"passed","seen":"connected"}""").deviceCheck!!
        assertNull(older.at)
        assertNull(older.seconds)
    }

    @Test fun theTimingLineSaysOnlyWhatIsKnown() {
        val zone = java.time.ZoneOffset.UTC
        val at = java.time.LocalDateTime.of(2026, 12, 11, 11, 1, 5).toEpochSecond(zone).toDouble()
        val now = ((at + 3600) * 1000).toLong()
        val check = DeviceCheck(state = "passed", at = at, seconds = 22.0)
        assertEquals("Checked 11:01, took 22 s.", DeviceCheck.timingOf(check, now, zone))
        assertEquals("Checked 11:01.", DeviceCheck.timingOf(check.copy(seconds = null), now, zone))
        assertEquals("Took 22 s.", DeviceCheck.timingOf(check.copy(at = 0.0), now, zone))
        assertEquals("Checked 11:01, took 1 min 5 s.", DeviceCheck.timingOf(check.copy(seconds = 65.0), now, zone))
        assertEquals("Checked 11:01, took 2 min.", DeviceCheck.timingOf(check.copy(seconds = 120.0), now, zone))
        // Absent or zero is unknown; with neither known there is no line at all.
        assertNull(DeviceCheck.timingOf(check.copy(at = null, seconds = null), now, zone))
        assertNull(DeviceCheck.timingOf(check.copy(at = 0.0, seconds = 0.0), now, zone))
        assertNull(DeviceCheck.timingOf(null, now, zone))
    }

    @Test fun aCheckFromAnotherDaySaysTheDay() {
        val saved = java.util.Locale.getDefault()
        java.util.Locale.setDefault(java.util.Locale.ENGLISH)
        try {
            val zone = java.time.ZoneOffset.UTC
            val at = java.time.LocalDateTime.of(2026, 12, 9, 11, 1).toEpochSecond(zone).toDouble()
            val now = ((at + 2 * 86400) * 1000).toLong()
            assertEquals("Checked 9 Dec, 11:01, took 41 s.", DeviceCheck.timingOf(DeviceCheck(at = at, seconds = 41.0), now, zone))
        } finally {
            java.util.Locale.setDefault(saved)
        }
    }

    @Test fun aFailureCarriesItsReason() {
        val check = buildOf("""{"state":"failed","reason":"The app crashed when it was started on the test device","device":"KFONWI","android":"9"}""").deviceCheck!!
        assertTrue(check.failed)
        assertEquals("Did not open on KFONWI (Android 9): The app crashed when it was started on the test device.", check.line)
    }
}
