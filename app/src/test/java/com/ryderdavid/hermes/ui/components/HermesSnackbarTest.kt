package com.ryderdavid.hermes.ui.components

import androidx.compose.material3.SnackbarDuration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HermesSnackbarTest {
    @Test fun errorMessagesClassifyAsErrorTone() {
        assertEquals(SnackbarTone.Error, snackbarTone("Could not draw a map of this chat."))
        assertEquals(SnackbarTone.Error, snackbarTone("Failed to upload file"))
        assertEquals(SnackbarTone.Error, snackbarTone("Can't reach the gateway"))
        assertEquals(SnackbarTone.Error, snackbarTone("Message didn't send"))
    }

    @Test fun confirmationMessagesClassifyAsSuccessTone() {
        assertEquals(SnackbarTone.Success, snackbarTone("Stopped 2 threads"))
        assertEquals(SnackbarTone.Success, snackbarTone("Copied to clipboard"))
        assertEquals(SnackbarTone.Success, snackbarTone("Saved changes"))
    }

    @Test fun warningMessagesClassifyAsWarningTone() {
        assertEquals(SnackbarTone.Warning, snackbarTone("Gateway is slow to reply"))
        assertEquals(SnackbarTone.Warning, snackbarTone("Retrying in 5 s"))
        assertEquals(SnackbarTone.Warning, snackbarTone("Warning: the worktree has changes"))
        assertEquals(SnackbarTone.Warning, snackbarTone("This may take a minute"))
        assertEquals(SnackbarTone.Warning, snackbarTone("Read aloud is unavailable on this device."))
        assertEquals(SnackbarTone.Warning, snackbarTone("Host ops helper not reachable on :9141"))
    }

    @Test fun errorWinsOverWarning() {
        assertEquals(SnackbarTone.Error, snackbarTone("Failed, retrying"))
    }

    @Test fun neutralMessagesClassifyAsInfoTone() {
        assertEquals(SnackbarTone.Info, snackbarTone("Drawing a map of this chat…"))
        assertEquals(SnackbarTone.Info, snackbarTone("Opening branch"))
    }

    @Test fun durationsFollowSnackbarDuration() {
        assertEquals(4000L, toastDurationMillis(SnackbarDuration.Short, hasAction = false, accessibility = null))
        assertEquals(10000L, toastDurationMillis(SnackbarDuration.Long, hasAction = true, accessibility = null))
        assertEquals(Long.MAX_VALUE, toastDurationMillis(SnackbarDuration.Indefinite, hasAction = false, accessibility = null))
    }

    @Test fun onlyNoticesWithAnActionWiden() {
        assertTrue(toastWidens("Retry"))
        assertFalse(toastWidens(null))
        assertFalse(toastWidens(" "))
    }
}
