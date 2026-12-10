package com.ryderdavid.hermes.ui.surfaces

import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.ryderdavid.hermes.data.surfaces.ReducedMotion

/**
 * True when the person turned animations off ("Remove animations", or an
 * animator duration scale of 0). Read when first composed and again
 * whenever the setting changes, so a surface on screen follows it; each
 * read also updates [ReducedMotion.enabled] for the hosted pages' messages.
 */
@Composable
fun rememberReducedMotion(): Boolean {
    val context = LocalContext.current.applicationContext
    var reduced by remember(context) { mutableStateOf(ReducedMotion.refresh(context)) }
    DisposableEffect(context) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                reduced = ReducedMotion.refresh(context)
            }
        }
        context.contentResolver.registerContentObserver(Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE), false, observer)
        // The setting may have changed between the first read and the observer.
        reduced = ReducedMotion.refresh(context)
        onDispose { context.contentResolver.unregisterContentObserver(observer) }
    }
    return reduced
}
