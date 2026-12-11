package com.ryderdavid.hermes.ui.improvements

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertTrue
import org.junit.Test

class ImprovementPillTest {
    // The target pill ("App") sits in one row with the tappable bead and chat pills; it must be
    // as tall as they are (hermes-agent-0pq: it was 32dp beside their 40dp).
    @Test fun everyPillIsAtLeastTheTappableHeight() {
        assertTrue("pill height $PILL_MIN_HEIGHT", PILL_MIN_HEIGHT >= 40.dp)
    }
}
