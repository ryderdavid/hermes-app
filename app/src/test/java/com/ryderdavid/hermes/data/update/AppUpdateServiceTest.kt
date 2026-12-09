package com.ryderdavid.hermes.data.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdateServiceTest {
    @Test fun comparesLikeFlutter() {
        assertEquals(0, AppVersions.compare("2.1.19", "2.1.19"))
        assertTrue(AppVersions.compare("2.1.20", "2.1.19") > 0)
        assertTrue(AppVersions.compare("2.1.9", "2.1.19") < 0)
        assertTrue(AppVersions.compare("3.0.0", "2.9.9") > 0)
        assertEquals(0, AppVersions.compare("2.2", "2.2.0"))
        assertTrue(AppVersions.compare("2.1.20-beta.1", "2.1.20") < 0)
        assertTrue(AppVersions.isNewer("v2.1.20", "2.1.19+2159"))
        assertFalse(AppVersions.isNewer("v2.1.19", "2.1.19+2159"))
        assertFalse(AppVersions.isNewer("not a version", "2.1.19"))
        assertTrue(AppVersions.isNewer("v2.1.20", "not a version"))
    }

    @Test fun composeSuffixComparesNumerically() {
        assertTrue(AppVersions.isNewer("v3.0.0-compose.2", "3.0.0-compose.1"))
        assertTrue(AppVersions.isNewer("v3.0.0-compose.10", "3.0.0-compose.9"))
        assertFalse(AppVersions.isNewer("v3.0.0-compose.9", "3.0.0-compose.10"))
        assertTrue(AppVersions.isNewer("v3.0.1-compose.1", "3.0.0-compose.40"))
        assertEquals("3.0.0-compose.4", AppVersions.normalize("v3.0.0-compose.4+12"))
    }

    private val releases = """
        [
          {"tag_name":"v2.1.31-you.111","html_url":"https://x/you111","name":"2.1.31-you.111","draft":false,"prerelease":false},
          {"tag_name":"v3.0.0-compose.3","html_url":"https://x/c3","name":"","body":"**Notes**","draft":false,"prerelease":false},
          {"tag_name":"v3.0.0-compose.10","html_url":"https://x/c10","name":"Compose 10","draft":false,"prerelease":false},
          {"tag_name":"v3.0.0-compose.11","html_url":"https://x/c11","draft":true},
          {"tag_name":"v3.0.0-compose.12","html_url":"https://x/c12","prerelease":true}
        ]
    """.trimIndent()

    @Test fun picksNewestPublishedComposeRelease() {
        val r = AppUpdateService.pickRelease(releases)!!
        assertEquals("3.0.0-compose.10", r.version)
        assertEquals("Compose 10", r.label)
        assertEquals("https://x/c10", r.releaseUrl)
    }

    @Test fun ignoresFlutterOnlyListsAndJunk() {
        assertNull(AppUpdateService.pickRelease("""[{"tag_name":"v2.1.31-you.111","html_url":"https://x"}]"""))
        assertNull(AppUpdateService.pickRelease("{}"))
        assertNull(AppUpdateService.pickRelease("not json"))
    }

    @Test fun releaseWithoutTitleIsLabelledByTag() {
        val r = AppUpdateService.pickRelease(
            """[{"tag_name":"v3.0.0-compose.3","html_url":"https://x/c3","name":""}]""",
        )!!
        assertEquals("v3.0.0-compose.3", r.label)
    }
}
