package com.ryderdavid.hermes.data.surfaces

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaImagesTest {
    @Test fun hostPathsAndUrlsInOrderWithoutRepeats() {
        val text = "Here.\nMEDIA:/tmp/out/chart.png\nand MEDIA:`/home/a b/photo.JPG`, MEDIA:https://example.com/x/cat.webp?s=2 " +
            "MEDIA:/tmp/report.html MEDIA:notapath.png MEDIA:/tmp/out/chart.png MEDIA:\"~/pics/anim.gif\""
        assertEquals(
            listOf(
                MediaImage("/tmp/out/chart.png", remote = false),
                MediaImage("/home/a b/photo.JPG", remote = false),
                MediaImage("https://example.com/x/cat.webp?s=2", remote = true),
                MediaImage("~/pics/anim.gif", remote = false),
            ),
            MediaImages.images(text),
        )
    }

    @Test fun everyImageExtension() {
        listOf("png", "jpg", "jpeg", "gif", "webp", "bmp", "heic", "heif").forEach { ext ->
            assertEquals(ext, 1, MediaImages.images("MEDIA:/a/b.$ext").size)
        }
        assertTrue(MediaImages.images("MEDIA:/a/b.pdf MEDIA:/a/b.html").isEmpty())
        assertTrue(MediaImages.images("no media here").isEmpty())
    }

    @Test fun trailingPunctuationIsNotPartOfThePath() {
        assertEquals(listOf(MediaImage("/tmp/a.png", false)), MediaImages.images("Saved to MEDIA:/tmp/a.png."))
        assertEquals(listOf(MediaImage("/tmp/b.jpg", false)), MediaImages.images("(MEDIA:/tmp/b.jpg)"))
    }

    @Test fun proseDropsImageTagsButKeepsOthers() {
        val text = "I made a chart.\nMEDIA:/tmp/out/chart.png\nAlso MEDIA:/tmp/data.csv stays, and see MEDIA:/tmp/b.jpg here."
        assertEquals("I made a chart.\nAlso MEDIA:/tmp/data.csv stays, and see  here.", MediaImages.prose(text))
        assertEquals("untouched", MediaImages.prose("untouched"))
    }

    @Test fun proseComposesWithHtmlArtifacts() {
        val text = "Done.\nMEDIA:/tmp/r.html\nMEDIA:/tmp/p.png"
        assertEquals("Done.", MediaImages.prose(HtmlArtifacts.prose(text)))
    }

    @Test fun fileNameOfPathAndUrl() {
        assertEquals("chart.png", MediaImage("/tmp/out/chart.png", false).fileName)
        assertEquals("cat.webp", MediaImage("https://example.com/x/cat.webp?s=2", true).fileName)
        assertFalse(MediaImage("/a.png", false).remote)
    }
}
