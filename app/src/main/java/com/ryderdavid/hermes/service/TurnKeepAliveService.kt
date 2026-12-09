package com.ryderdavid.hermes.service

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.ryderdavid.hermes.R

/**
 * Keeps the process (and its gateway socket) alive while a turn runs with
 * the app in the background. Stops as soon as no turn is running.
 */
class TurnKeepAliveService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        val notification = NotificationCompat.Builder(this, TurnNotifier.CHANNEL_KEEPALIVE)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle("Hermes")
            .setContentText("Finishing your request")
            .setOngoing(true)
            .setSilent(true)
            .build()
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0
        runCatching { ServiceCompat.startForeground(this, 41, notification, type) }
            .onFailure { stopSelf() }
        return START_NOT_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        stopSelf()
    }

    companion object {
        private const val ACTION_STOP = "stop"

        fun start(context: Context) {
            runCatching {
                androidx.core.content.ContextCompat.startForegroundService(context, Intent(context, TurnKeepAliveService::class.java))
            }
        }

        fun stop(context: Context) {
            runCatching { context.stopService(Intent(context, TurnKeepAliveService::class.java)) }
        }
    }
}
