package com.ryderdavid.hermes.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationManagerCompat
import com.ryderdavid.hermes.AppContainer
import com.ryderdavid.hermes.HermesApplication
import com.ryderdavid.hermes.core.model.TranscriptItem
import com.ryderdavid.hermes.data.chat.RequestAnswer

/** Answers an approval straight from its notification. */
class NotificationActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val container = (context.applicationContext as HermesApplication).container
        when (intent.action) {
            ACTION_APPROVAL -> approval(context, container, intent)
        }
    }

    private fun approval(context: Context, container: AppContainer, intent: Intent) {
        val chatKey = intent.getStringExtra(TurnNotifier.EXTRA_CHAT_KEY) ?: return
        val requestId = intent.getStringExtra(EXTRA_REQUEST_ID) ?: return
        val choice = intent.getStringExtra(EXTRA_CHOICE) ?: return
        val chat = container.workspace.value?.chatByKey(chatKey) ?: return
        val item = chat.state.value.items.filterIsInstance<TranscriptItem.Request>()
            .firstOrNull { it.request.requestId == requestId && it.answered == null } ?: return
        chat.answer(item, RequestAnswer.Approval(choice), if (choice == "deny") "Denied" else "Approved once")
        NotificationManagerCompat.from(context).cancel(intent.getStringExtra(EXTRA_NOTIFICATION_TAG), intent.getIntExtra(EXTRA_NOTIFICATION_ID, 0))
    }

    companion object {
        const val ACTION_APPROVAL = "com.ryderdavid.hermes.APPROVAL"
        const val EXTRA_REQUEST_ID = "request_id"
        const val EXTRA_CHOICE = "choice"
        const val EXTRA_NOTIFICATION_ID = "notification_id"
        const val EXTRA_NOTIFICATION_TAG = "notification_tag"
    }
}
