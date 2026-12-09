package com.ryderdavid.hermes.ui.webhost

import android.content.ComponentCallbacks2
import android.content.Context
import android.content.res.Configuration
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner

/**
 * A small pool of loaded T1 pages (Flutter `T1HostPool`, placement rules W3
 * and W5), so a chat with several charts or a canvas opened twice does not
 * load the page again each time.
 *
 * - [acquire] hands out an idle page of the same asset (already loaded, no
 *   `ready` again) or a new one, loaded now. A page is never shared by two
 *   holders, and T2/T3 views never come from here.
 * - [release] parks the page: it is kept for [GRACE_MS], at most
 *   [MAX_IDLE] pages in all, oldest destroyed first.
 * - The app going to the background or trim-memory destroys every parked
 *   page at once; a held page is its holder's to destroy.
 */
class T1HostPool private constructor(private val app: Context) {
    private val idle = ArrayDeque<Parked>()
    private val held = mutableSetOf<TrustedHost>()
    private val main = Handler(Looper.getMainLooper())

    private class Parked(val host: TrustedHost, val expiry: Runnable)

    init {
        app.registerComponentCallbacks(object : ComponentCallbacks2 {
            override fun onTrimMemory(level: Int) {
                if (level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) trim()
            }
            override fun onConfigurationChanged(newConfig: Configuration) = Unit
            @Deprecated("Deprecated in Java")
            override fun onLowMemory() = trim()
        })
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStop(owner: LifecycleOwner) = trim()
        })
    }

    /** How many pages are alive now, held or parked (debugging and tests). */
    val liveCount: Int get() = idle.size + held.size

    fun acquire(page: HostPage): TrustedHost {
        val index = idle.indexOfLast { it.host.page == page && !it.host.destroyed && !it.host.failed.value }
        if (index >= 0) {
            val parked = idle.removeAt(index)
            main.removeCallbacks(parked.expiry)
            held += parked.host
            return parked.host
        }
        val host = TrustedHost(app, page)
        host.load()
        held += host
        return host
    }

    fun release(host: TrustedHost) {
        if (!held.remove(host)) return
        (host.webView.view.parent as? ViewGroup)?.removeView(host.webView.view)
        if (host.destroyed || host.failed.value) {
            host.destroy()
            return
        }
        val expiry = Runnable { drop(host) }
        idle.addLast(Parked(host, expiry))
        main.postDelayed(expiry, GRACE_MS)
        while (idle.size > MAX_IDLE) {
            val oldest = idle.removeFirst()
            main.removeCallbacks(oldest.expiry)
            oldest.host.destroy()
        }
    }

    /** Destroys a page now instead of parking it (a dead renderer, a T1 page that misbehaved). */
    fun discard(host: TrustedHost) {
        held.remove(host)
        host.destroy()
    }

    private fun drop(host: TrustedHost) {
        val index = idle.indexOfFirst { it.host === host }
        if (index >= 0) idle.removeAt(index).host.destroy()
    }

    /** Destroys every parked page. */
    fun trim() {
        idle.forEach { main.removeCallbacks(it.expiry); it.host.destroy() }
        idle.clear()
    }

    companion object {
        const val MAX_IDLE = 3
        const val GRACE_MS = 60_000L

        @Volatile private var instance: T1HostPool? = null

        fun get(context: Context): T1HostPool = instance ?: synchronized(this) {
            instance ?: T1HostPool(context.applicationContext).also { instance = it }
        }
    }
}
