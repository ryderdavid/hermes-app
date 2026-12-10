package com.ryderdavid.hermes.data.surfaces

import android.content.Context
import android.provider.Settings

/**
 * Whether the person turned animations off. The accessibility setting
 * "Remove animations" (and the developer animation scales) set the system
 * animator duration scale to 0; that is what is read.
 *
 * The messages to the hosted pages (canvas, MockStudio) carry this, so a
 * page holds still when the rest of the phone does. [enabled] is the last
 * value read; the UI keeps it current with `rememberReducedMotion` while
 * a surface is on screen.
 */
object ReducedMotion {
    @Volatile
    var enabled: Boolean = false
        internal set

    fun read(context: Context): Boolean =
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f

    /** Reads the setting and remembers it for the wire builders. */
    fun refresh(context: Context): Boolean = read(context).also { enabled = it }
}
