package com.ryderdavid.hermes.data.surfaces

import com.ryderdavid.hermes.data.surfaces.a2ui.Frame
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FramesTest {
    private fun frames(json: String) = Frame.parse(obj("""{"frames":$json}""")["frames"])

    @Test fun readsFramesAndSkipsWhatIsNotOne() {
        val read = frames("""[{"highlight":["a","b",3],"note":" First "},"junk",{"note":"Everything"},{"highlight":"a"}]""")
        assertEquals(listOf(Frame(setOf("a", "b", "3"), "First"), Frame(emptySet(), "Everything"), Frame(emptySet(), "")), read)
        assertTrue(Frame.parse(null).isEmpty())
        assertTrue(Frame.parse(obj("""{"frames":{"highlight":["a"]}}""")["frames"]).isEmpty())
    }

    @Test fun usesAtMostTwelveFrames() {
        val many = (1..20).joinToString(",", "[", "]") { """{"highlight":["n$it"],"note":"step $it"}""" }
        val read = frames(many)
        assertEquals(Frame.MAX, read.size)
        assertEquals("step 12", read.last().note)
    }

    @Test fun aFrameShowsWhatItNamesAndDimsTheRest() {
        val frame = Frame(setOf("build", "canary", "e9"), "")
        assertTrue(frame.shows("build"))
        assertFalse(frame.shows("prod"))
        assertFalse(frame.shows(null))
        // A link is in view when named, or when both its ends are.
        assertTrue(frame.showsLink(null, "build", "canary"))
        assertTrue(frame.showsLink("e9", "canary", "prod"))
        assertFalse(frame.showsLink(null, "canary", "prod"))
        assertFalse(frame.showsLink("e1", null, null))
    }

    @Test fun aFrameThatNamesNothingShowsEverything() {
        val frame = Frame(emptySet(), "The whole picture")
        assertFalse(frame.dims)
        assertTrue(frame.shows("anything"))
        assertTrue(frame.showsLink(null, "a", "b"))
    }

    @Test fun theStepStartsAtTheFirstFrameAndStaysInRange() {
        assertEquals(0, Frame.step(null, 5))
        assertEquals(2, Frame.step("2", 5))
        assertEquals(4, Frame.step("9", 5))
        assertEquals(0, Frame.step("-3", 5))
        assertEquals(0, Frame.step("x", 5))
        assertEquals(0, Frame.step("3", 0))
    }
}
