package com.ryderdavid.hermes.ui.improvements

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** How the three marks are drawn as one track (OpenSpec change progress-marks-expressive). */
class ProgressTrackTest {
    private fun marks(a: MarkState, b: MarkState, c: MarkState) = ProgressMarks(
        Mark(ProgressMarks.LABEL_DEVICE, a, ""),
        Mark(ProgressMarks.LABEL_MAIN, b, ""),
        Mark(ProgressMarks.LABEL_PHONE, c, ""),
    )

    @Test fun promotingMovesTheFirstSegmentOnly() {
        assertEquals(
            listOf(TrackSegment.Moving, TrackSegment.Plain),
            trackSegments(marks(MarkState.Done, MarkState.Doing, MarkState.Todo)),
        )
    }

    @Test fun everythingDoneFillsBothSegments() {
        assertEquals(
            listOf(TrackSegment.Done, TrackSegment.Done),
            trackSegments(marks(MarkState.Done, MarkState.Done, MarkState.Done)),
        )
    }

    @Test fun onMainButNotOnThePhoneFillsOnlyTheFirst() {
        assertEquals(
            listOf(TrackSegment.Done, TrackSegment.Plain),
            trackSegments(marks(MarkState.Done, MarkState.Done, MarkState.Todo)),
        )
    }

    @Test fun aSegmentAfterAMarkNotDoneNeverShowsProgress() {
        // Not tried never counts as done, so the track does not run on from it.
        assertEquals(
            listOf(TrackSegment.Plain, TrackSegment.Done),
            trackSegments(marks(MarkState.NotTried, MarkState.Done, MarkState.Done)),
        )
        assertEquals(
            listOf(TrackSegment.Plain, TrackSegment.Plain),
            trackSegments(marks(MarkState.Failed, MarkState.Doing, MarkState.Todo)),
        )
    }

    @Test fun everyStateHasItsOwnShape() {
        val shapes = MarkState.entries.map { it.shape }
        assertEquals(MarkState.entries.size, shapes.toSet().size)
    }

    @Test fun completionIsShownOnlyOnTheChangeToDone() {
        assertTrue(justCompleted(MarkState.Doing, MarkState.Done))
        assertTrue(justCompleted(MarkState.Todo, MarkState.Done))
        // First sight of a done mark (a list scrolled into view) does not replay the moment.
        assertFalse(justCompleted(null, MarkState.Done))
        assertFalse(justCompleted(MarkState.Done, MarkState.Done))
        assertFalse(justCompleted(MarkState.Todo, MarkState.Doing))
    }
}
