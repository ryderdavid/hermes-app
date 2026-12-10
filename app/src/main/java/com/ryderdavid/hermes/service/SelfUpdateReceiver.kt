package com.ryderdavid.hermes.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.ryderdavid.hermes.BuildConfig
import com.ryderdavid.hermes.HermesApplication

/**
 * Android closes an app to replace it. When the replacement was an install this app started
 * itself, say that it worked, with a tap to come back. Installs from elsewhere (adb, a store)
 * left no marker and stay quiet.
 */
class SelfUpdateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        if (!SelfUpdateMarker.take(context)) return
        (context.applicationContext as? HermesApplication)?.container?.improvementNotifier?.postSelfUpdated(BuildConfig.VERSION_NAME)
    }
}

/** A note written just before this app hands the installer a build of itself. */
object SelfUpdateMarker {
    private const val FILE = "hermes_self_update"
    private const val KEY = "pending"

    @android.annotation.SuppressLint("ApplySharedPref", "UseKtx")
    fun set(context: Context) {
        // commit(): the process may be killed the moment the install finishes.
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putBoolean(KEY, true).commit()
    }

    fun clear(context: Context) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().remove(KEY).apply()
    }

    fun take(context: Context): Boolean {
        val prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        val was = prefs.getBoolean(KEY, false)
        if (was) prefs.edit().remove(KEY).apply()
        return was
    }
}
