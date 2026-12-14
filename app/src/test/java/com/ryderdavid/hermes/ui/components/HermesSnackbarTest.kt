package com.ryderdavid.hermes.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

class HermesSnackbarTest {
    @Test fun errorMessagesClassifyAsErrorTone() {
        assertEquals(SnackbarTone.Error, snackbarTone("Could not draw a map of this chat."))
        assertEquals(SnackbarTone.Error, snackbarTone("Failed to upload file"))
        assertEquals(SnackbarTone.Error, snackbarTone("Can't reach the gateway"))
    }

    @Test fun confirmationMessagesClassifyAsSuccessTone() {
        assertEquals(SnackbarTone.Success, snackbarTone("Stopped 2 threads"))
        assertEquals(SnackbarTone.Success, snackbarTone("Copied to clipboard"))
        assertEquals(SnackbarTone.Success, snackbarTone("Saved changes"))
    }

    @Test fun neutralMessagesClassifyAsInfoTone() {
        assertEquals(SnackbarTone.Info, snackbarTone("Drawing a map of this chat…"))
        assertEquals(SnackbarTone.Info, snackbarTone("Opening branch"))
    }
}
