package com.ryderdavid.hermes.ui.components

import androidx.compose.material3.SnackbarDuration
import org.junit.Assert.assertEquals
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

    @Test fun barAppearsAsTheTitlePillThenStretches() {
        // Fully drawn after the first quarter of the morph: it grows out of the title pill rather than fading in at full width.
        assertEquals(0f, toastShapeAlpha(0f), 0.001f)
        assertEquals(0.5f, toastShapeAlpha(0.125f), 0.001f)
        assertEquals(1f, toastShapeAlpha(0.25f), 0.001f)
        assertEquals(1f, toastShapeAlpha(1f), 0.001f)
        assertEquals(0f, toastShapeAlpha(-0.1f), 0.001f)
    }
}
