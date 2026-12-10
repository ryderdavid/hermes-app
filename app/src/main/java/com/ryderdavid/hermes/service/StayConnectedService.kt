package com.ryderdavid.hermes.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.ryderdavid.hermes.HermesApplication
import com.ryderdavid.hermes.MainActivity
import com.ryderdavid.hermes.R
import com.ryderdavid.hermes.core.network.SocketState
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

/**
 * "Stay connected": keeps the process, and with it the workspace's gateway socket, alive while
 * the app is closed, so a `selfbuild.run` event reaches [ImprovementNotifier] within seconds.
 * It opens no socket of its own: it makes sure the last-used server's workspace is open (after
 * a boot or a restart nothing else has opened it) and leaves reconnecting to that socket.
 *
 * Separate from [TurnKeepAliveService], which lasts one turn: Android limits a `dataSync`
 * service to six hours a day and will not start one at boot, so this one is `specialUse`.
 */
class StayConnectedService : Service() {
    private var job: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.notification_channel_stay_connected), NotificationManager.IMPORTANCE_LOW)
                .apply {
                    description = getString(R.string.notification_channel_stay_connected_about)
                    setShowBadge(false)
                },
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val type = when {
            Build.VERSION.SDK_INT >= 34 -> ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            Build.VERSION.SDK_INT >= 29 -> ServiceInfo.FOREGROUND_SERVICE_TYPE_MANIFEST
            else -> 0
        }
        val started = runCatching { ServiceCompat.startForeground(this, NOTIFICATION_ID, notification(null, false), type) }
        if (started.isFailure) {
            // Android refused (started from the background): the 15-minute check carries on.
            stopSelf()
            return START_NOT_STICKY
        }
        if (job == null) job = hold()
        // Restarted by Android after it reclaimed the process, with a null intent.
        return START_STICKY
    }

    /** Opens the last-used server if nothing has, then keeps the notification true to the socket. */
    private fun hold(): Job? {
        val container = (application as? HermesApplication)?.container ?: return null
        return container.appScope.launch {
            if (container.workspace.value == null) {
                container.connections.lastConnectionId.first()?.let { runCatching { container.open(it) } }
            }
            container.workspace.collectLatest { ws ->
                if (ws == null) {
                    show(notification(null, false))
                    return@collectLatest
                }
                val states = ws.socket?.state ?: flowOf(null)
                states.collect { state -> show(notification(ws.connection.label, ws.socket == null || state == SocketState.Ready, ws.socket != null)) }
            }
        }
    }

    private fun show(notification: android.app.Notification) {
        runCatching { getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification) }
    }

    private fun notification(server: String?, connected: Boolean, live: Boolean = true): android.app.Notification {
        val (title, text) = lines(server, connected, live)
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setSilent(true)
            .setShowWhen(false)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(
                PendingIntent.getActivity(
                    this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                ),
            )
            .build()
    }

    override fun onDestroy() {
        job?.cancel()
        job = null
        super.onDestroy()
    }

    companion object {
        const val CHANNEL = "hermes_stay_connected"
        private const val NOTIFICATION_ID = 42

        /** The two lines of the ongoing notification. */
        fun lines(server: String?, connected: Boolean, live: Boolean = true): Pair<String, String> = when {
            server == null -> "Staying connected" to "Waiting for a server"
            !live -> "Staying connected" to "$server has no live connection. Hermes checks every 15 minutes."
            connected -> "Staying connected" to "Listening for updates from $server"
            else -> "Staying connected" to "Reconnecting to $server"
        }

        /** Starts or stops the service. A refused start is not an error: the 15-minute check remains. */
        fun sync(context: Context, on: Boolean) {
            val intent = Intent(context, StayConnectedService::class.java)
            runCatching { if (on) ContextCompat.startForegroundService(context, intent) else context.stopService(intent) }
        }
    }
}

/** After a restart of the phone, or an update of the app: bring "Stay connected" back. */
class StayConnectedBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val container = (context.applicationContext as? HermesApplication)?.container ?: return
        val pending = goAsync()
        container.appScope.launch {
            try {
                container.push.syncService()
            } finally {
                pending.finish()
            }
        }
    }
}
