package com.ryderdavid.hermes.service

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.ryderdavid.hermes.MainActivity
import com.ryderdavid.hermes.R
import com.ryderdavid.hermes.data.push.ServerNotice

/** What the gateway says about the server itself (docs/push-protocol.md §4.2), in its own words. */
class ServerNoticeNotifier(private val context: Context) {
    private val manager = NotificationManagerCompat.from(context)

    init {
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "Server notices", NotificationManager.IMPORTANCE_DEFAULT)
                .apply { description = "What the gateway says about the server itself" },
        )
    }

    /** One notification per notice key; a newer notice with the same key replaces the older one. */
    @android.annotation.SuppressLint("MissingPermission") // mayPost() checks POST_NOTIFICATIONS
    fun post(notice: ServerNotice) {
        if (!mayPost()) return
        val id = ("server:" + notice.key).hashCode()
        val open = PendingIntent.getActivity(
            context, id,
            Intent(context, MainActivity::class.java).apply { flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(notice.title)
            .setContentText(notice.body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(notice.body))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        runCatching { manager.notify(id, notification) }
    }

    private fun mayPost(): Boolean =
        (Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) &&
            manager.areNotificationsEnabled()

    companion object {
        /** Kept from when this channel also carried self-build news, so a person's channel settings stay. */
        const val CHANNEL = "hermes_updates"
    }
}
