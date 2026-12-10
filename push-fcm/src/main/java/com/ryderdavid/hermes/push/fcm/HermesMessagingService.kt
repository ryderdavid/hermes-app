package com.ryderdavid.hermes.push.fcm

import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

/**
 * Hands Firebase's two callbacks to the app. A message is data only and is never shown: the
 * app decides what it means and reads the truth from the gateway (docs/push-protocol.md §4).
 */
class HermesMessagingService : FirebaseMessagingService() {
    override fun onNewToken(token: String) {
        FcmPushProvider.host?.onNewToken(FcmPushProvider.ID, token)
    }

    override fun onMessageReceived(message: RemoteMessage) {
        FcmPushProvider.host?.onMessage(FcmPushProvider.ID, message.data)
    }
}
