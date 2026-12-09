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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import com.ryderdavid.hermes.AppContainer
import com.ryderdavid.hermes.MainActivity
import com.ryderdavid.hermes.R
import com.ryderdavid.hermes.core.model.PendingRequest
import com.ryderdavid.hermes.data.workspace.Workspace
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Posts a notification when a reply finishes or the agent needs the person,
 * but only while the app is in the background. Also starts the keep-alive
 * service while turns run in the background.
 */
class TurnNotifier(private val context: Context, private val container: AppContainer) {
    private val manager = NotificationManagerCompat.from(context)
    private var jobs: List<Job> = emptyList()

    init {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_REPLIES, context.getString(R.string.notification_channel_turns), NotificationManager.IMPORTANCE_DEFAULT),
            )
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ATTENTION, "Needs you", NotificationManager.IMPORTANCE_HIGH)
                    .apply { description = "Approvals and questions from the agent" },
            )
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_KEEPALIVE, context.getString(R.string.notification_channel_keepalive), NotificationManager.IMPORTANCE_LOW),
            )
        }
    }

    private val inBackground: Boolean
        get() = !ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)

    fun attach(workspace: Workspace) {
        jobs.forEach { it.cancel() }
        val scope = workspace.scope
        jobs = listOf(
            scope.launch {
                workspace.outcomes.collect { outcome ->
                    val settings = container.preferences.settings.first()
                    if (!settings.notifyOnReply || !inBackground) return@collect
                    val title = outcome.title ?: "Hermes"
                    val text = outcome.error ?: outcome.preview?.let(::plainText)?.takeIf { it.isNotBlank() } ?: "Reply finished"
                    post(outcome.chatKey.hashCode(), CHANNEL_REPLIES, title, text, outcome.chatKey, outcome.sessionId)
                }
            },
            scope.launch {
                workspace.attentionEvents.collect { item ->
                    if (!inBackground) return@collect
                    val (headline, body) = when (val r = item.request) {
                        is PendingRequest.Approval -> "Approval needed" to r.command
                        is PendingRequest.Clarify -> "Hermes has a question" to (r.questions.firstOrNull()?.text ?: "")
                        is PendingRequest.Secret -> "Hermes needs a secret" to r.prompt
                    }
                    post(
                        item.request.requestId.hashCode(), CHANNEL_ATTENTION, headline, body, item.chatKey, item.sessionId,
                        approval = item.request as? PendingRequest.Approval,
                    )
                }
            },
            scope.launch {
                workspace.runningChats.collect { running ->
                    val settings = container.preferences.settings.first()
                    if (running.isNotEmpty() && inBackground && settings.keepAliveDuringTurns) {
                        TurnKeepAliveService.start(context)
                    } else if (running.isEmpty()) {
                        TurnKeepAliveService.stop(context)
                    }
                }
            },
        )
    }

    /** Called when the app goes to the background with turns still running. */
    fun onBackgrounded(workspace: Workspace?) {
        val ws = workspace ?: return
        container.appScope.launch {
            if (ws.runningChats.value.isNotEmpty() && container.preferences.settings.first().keepAliveDuringTurns) {
                TurnKeepAliveService.start(context)
            }
        }
    }

    private fun post(
        id: Int,
        channel: String,
        title: String,
        text: String,
        chatKey: String,
        sessionId: String?,
        approval: PendingRequest.Approval? = null,
    ) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val open = PendingIntent.getActivity(
            context, id,
            Intent(context, MainActivity::class.java).apply {
                action = ACTION_OPEN_CHAT
                putExtra(EXTRA_CHAT_KEY, chatKey)
                putExtra(EXTRA_SESSION_ID, sessionId)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .setCategory(if (approval != null) NotificationCompat.CATEGORY_REMINDER else NotificationCompat.CATEGORY_MESSAGE)
        if (approval != null) {
            listOf("once" to "Approve once", "deny" to "Deny").forEachIndexed { i, (choice, label) ->
                val intent = PendingIntent.getBroadcast(
                    context, id * 10 + i,
                    Intent(context, NotificationActionReceiver::class.java).apply {
                        action = NotificationActionReceiver.ACTION_APPROVAL
                        putExtra(EXTRA_CHAT_KEY, chatKey)
                        putExtra(NotificationActionReceiver.EXTRA_REQUEST_ID, approval.requestId)
                        putExtra(NotificationActionReceiver.EXTRA_CHOICE, choice)
                        putExtra(NotificationActionReceiver.EXTRA_NOTIFICATION_ID, id)
                    },
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
                builder.addAction(0, label, intent)
            }
        }
        runCatching { manager.notify(id, builder.build()) }
    }

    companion object {
        /** Markdown reduced to plain text for a notification line. */
        fun plainText(markdown: String): String = markdown
            .replace(Regex("```[A-Za-z0-9]*"), "")
            .replace(Regex("""\[([^\]]+)]\([^)]*\)"""), "$1")
            .replace(Regex("""\*\*|__|`|~~"""), "")
            .replace(Regex("""(?m)^\s{0,3}(#{1,6}|>|[-*+])\s+"""), "")
            .replace(Regex("""\s+"""), " ")
            .trim()

        const val CHANNEL_REPLIES = "hermes_replies"
        const val CHANNEL_ATTENTION = "hermes_attention"
        const val CHANNEL_KEEPALIVE = "hermes_keepalive"
        const val ACTION_OPEN_CHAT = "com.ryderdavid.hermes.OPEN_CHAT"
        const val EXTRA_CHAT_KEY = "chat_key"
        const val EXTRA_SESSION_ID = "session_id"
    }
}
