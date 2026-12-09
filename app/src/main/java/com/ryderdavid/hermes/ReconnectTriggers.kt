package com.ryderdavid.hermes

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.ryderdavid.hermes.data.workspace.Workspace

/**
 * Asks the current workspace's socket to reconnect at once when there is
 * reason to expect it to work: the app came to the foreground, or the
 * phone's default network became available or changed. The socket decides
 * (see `ReconnectPolicy`); a healthy connection is left alone.
 */
class ReconnectTriggers(private val context: Context, private val workspace: () -> Workspace?) {
    private var installed = false

    /** Call once, on the main thread (the process lifecycle requires it). */
    fun install() {
        if (installed) return
        installed = true
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                workspace()?.reconnectNow("foreground")
            }
        })
        val connectivity = context.getSystemService(ConnectivityManager::class.java) ?: return
        runCatching {
            // onAvailable fires for each new default network (Wi-Fi to mobile, VPN up again).
            connectivity.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    workspace()?.reconnectNow("network available")
                }
            })
        }
    }
}
