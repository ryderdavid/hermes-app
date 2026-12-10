package com.ryderdavid.hermes.ui.util

import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalView

/**
 * The app's touch feedback, in the few places a tap changes something real: sending,
 * answering a request, branching, copying, toggling. Each effect is a system constant, so
 * the phone's own haptics setting and strength apply. [enabled] is Settings › Haptics.
 */
class Haptics(private val view: View?, private val enabled: Boolean) {
    /** A light tick: a selection, a copy, a fold. */
    fun tick() = perform(HapticFeedbackConstants.CLOCK_TICK)

    /** A firm tap: a message sent, a branch made. */
    fun confirm() = perform(HapticFeedbackConstants.CONFIRM)

    /** A refusal: Deny, Stop, a failed send. */
    fun reject() = perform(HapticFeedbackConstants.REJECT)

    /** A held press opening a menu. */
    fun longPress() = perform(HapticFeedbackConstants.LONG_PRESS)

    private fun perform(constant: Int) {
        if (enabled) view?.performHapticFeedback(constant)
    }
}

val LocalHaptics = staticCompositionLocalOf { Haptics(null, false) }

@Composable
fun rememberHaptics(enabled: Boolean): Haptics {
    val view = LocalView.current
    return remember(view, enabled) { Haptics(view, enabled) }
}
