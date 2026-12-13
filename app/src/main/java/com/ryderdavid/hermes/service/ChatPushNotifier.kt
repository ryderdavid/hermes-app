package com.ryderdavid.hermes.service

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import com.ryderdavid.hermes.MainActivity
import com.ryderdavid.hermes.R
import com.ryderdavid.hermes.data.prefs.NotificationPrefs
import com.ryderdavid.hermes.data.push.ChatPush
import com.ryderdavid.hermes.data.push.PushChannel
import com.ryderdavid.hermes.data.push.PushRouting

/** Where a tap on a chat push goes: the chat it is about, through MainActivity's OPEN_CHAT. */
object ChatPushIntents {
    /** The action and extras of the tap intent; null session id opens the app as it was. */
    fun extras(push: ChatPush): Map<String, String?> = mapOf(
        TurnNotifier.EXTRA_SESSION_ID to push.sessionId,
        EXTRA_REQUEST_ID to push.requestId,
    )

    fun action(push: ChatPush): String? = if (push.sessionId != null) TurnNotifier.ACTION_OPEN_CHAT else null

    fun notificationId(push: ChatPush): Int = ("push:" + push.key).hashCode()

    fun channel(push: ChatPush): String = when (push.channel) {
        PushChannel.Attention -> TurnNotifier.CHANNEL_ATTENTION
        PushChannel.Replies -> TurnNotifier.CHANNEL_REPLIES
    }

    const val EXTRA_REQUEST_ID = "request_id"
}

/**
 * Posts chat pushes from the relay on the chat channels ("Replies" and "Needs you", made by
 * [TurnNotifier]), not on server notices. Follows the notification settings: the master switch,
 * the per-kind toggles and "hide content". Nothing is posted while the app is on screen: the
 * open chat already shows it.
 */
class ChatPushNotifier(private val context: Context) {
    private val manager = NotificationManagerCompat.from(context)

    private val inForeground: Boolean
        get() = runCatching { ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) }.getOrDefault(false)

    @android.annotation.SuppressLint("MissingPermission") // mayPost() checks POST_NOTIFICATIONS
    fun post(push: ChatPush, prefs: NotificationPrefs) {
        if (!prefs.kindEnabled(push.notificationKind) || inForeground || !mayPost()) return
        val (title, text) = if (prefs.hideContent) PushRouting.hiddenText(push)
            else push.title to push.body.ifBlank { PushRouting.hiddenText(push).second }
        val id = ChatPushIntents.notificationId(push)
        val intent = Intent(context, MainActivity::class.java).apply {
            ChatPushIntents.action(push)?.let { action = it }
            ChatPushIntents.extras(push).forEach { (k, v) -> if (v != null) putExtra(k, v) }
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val open = PendingIntent.getActivity(context, id, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val notification = NotificationCompat.Builder(context, ChatPushIntents.channel(push))
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .setCategory(if (push.channel == PushChannel.Attention) NotificationCompat.CATEGORY_REMINDER else NotificationCompat.CATEGORY_MESSAGE)
            .build()
        runCatching { manager.notify(id, notification) }
    }

    private fun mayPost(): Boolean =
        (Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) &&
            manager.areNotificationsEnabled()
}
