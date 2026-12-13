package com.ryderdavid.hermes.data.pluginui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TranscriptMarkersTest {
    @Test fun proseWithoutMarkersIsOneSegment() {
        assertEquals(listOf(TranscriptSegment.Text("Hello there")), TranscriptMarkers.segments("Hello there"))
    }

    @Test fun markerLineBecomesCardInPlace() {
        val text = "Here is the table.\n\n::richui{id=\"ru-333804e9c4c6\"}\n\nAnything else?"
        val segs = TranscriptMarkers.segments(text)
        assertEquals(3, segs.size)
        assertEquals("Here is the table.", (segs[0] as TranscriptSegment.Text).text.trim())
        assertEquals("ru-333804e9c4c6", (segs[1] as TranscriptSegment.RichUi).cardId)
        assertEquals("::richui{id=\"ru-333804e9c4c6\"}", (segs[1] as TranscriptSegment.RichUi).raw)
        assertEquals("Anything else?", (segs[2] as TranscriptSegment.Text).text)
    }

    @Test fun atlasMarkerReadsRevisionAndSingleQuotes() {
        val seg = TranscriptMarkers.segments("::atlas{id='cv-12ab' rev=\"3\"}").single() as TranscriptSegment.Atlas
        assertEquals("cv-12ab", seg.canvasId)
        assertEquals(3, seg.revision)
        val noRev = TranscriptMarkers.segments("::atlas{id=\"cv-1\" rev=\"x\"}").single() as TranscriptSegment.Atlas
        assertEquals(null, noRev.revision)
    }

    @Test fun markersInsideCodeFencesStayProse() {
        val text = "```\n::richui{id=\"ru-1\"}\n```"
        assertTrue(TranscriptMarkers.segments(text).all { it is TranscriptSegment.Text })
    }

    @Test fun invalidIdsAndUnknownDirectivesStayProse() {
        assertTrue(TranscriptMarkers.segments("::richui{id=\"bad id/../x\"}").all { it is TranscriptSegment.Text })
        assertTrue(TranscriptMarkers.segments("::richui{}").all { it is TranscriptSegment.Text })
        assertTrue(TranscriptMarkers.segments("::other{id=\"x\"}").all { it is TranscriptSegment.Text })
    }

    @Test fun twoMarkersKeepTheirOrder() {
        val segs = TranscriptMarkers.segments("A\n::richui{id=\"r1\"}\n::atlas{id=\"c1\"}\nB")
        assertEquals(listOf("Text", "RichUi", "Atlas", "Text"), segs.map { it::class.simpleName })
    }

    @Test fun withoutMarkersHidesCompleteAndPartialMarkers() {
        assertEquals("Intro\n\nOutro", TranscriptMarkers.withoutMarkers("Intro\n::richui{id=\"r1\"}\nOutro"))
        assertEquals("Intro", TranscriptMarkers.withoutMarkers("Intro\n::richui{id=\"r"))
        assertEquals("Intro", TranscriptMarkers.withoutMarkers("Intro\n::atl"))
        assertEquals("Plain text", TranscriptMarkers.withoutMarkers("Plain text"))
    }

    @Test fun mockReviewLinksGiveBaseAndId() {
        val text = "Board: http://127.0.0.1:8790/r/landing-page-0123456789abcdef/ and again " +
            "http://127.0.0.1:8790/r/landing-page-0123456789abcdef/?round=2 plus https://mac.tail.ts.net/mock/r/other-0011223344556677"
        val links = TranscriptMarkers.mockReviewLinks(text)
        assertEquals(2, links.size)
        assertEquals("http://127.0.0.1:8790", links[0].base)
        assertEquals("landing-page-0123456789abcdef", links[0].reviewId)
        assertEquals("http://127.0.0.1:8790/r/landing-page-0123456789abcdef/", links[0].boardUrl)
        assertEquals("https://mac.tail.ts.net/mock", links[1].base)
        assertTrue(TranscriptMarkers.mockReviewLinks("no links here").isEmpty())
    }
}
