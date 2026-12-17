package com.ryderdavid.hermes.ui.chat

import org.junit.Assert.assertTrue
import org.junit.Test

/** The paused card says the outcome is unknown and how many messages wait (hermes-app-awg). */
class PausedCardTextTest {
    @Test fun saysTheOutcomeIsUnknownAndCountsHeldMessages() {
        assertTrue(pausedBody(0).contains("outcome is unknown"))
        assertTrue(pausedBody(0).contains("Nothing runs here"))
        assertTrue(pausedBody(1).contains("Your message is saved"))
        assertTrue(pausedBody(3).contains("Your 3 messages are saved"))
    }
}
