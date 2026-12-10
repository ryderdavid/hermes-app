package com.ryderdavid.hermes.push.fcm

import android.content.Context
import com.google.android.gms.tasks.Task
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.messaging.FirebaseMessaging
import com.ryderdavid.hermes.push.PushHost
import com.ryderdavid.hermes.push.PushProvider
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Firebase Cloud Messaging. Named in this module's manifest; the app never refers to it. */
class FcmPushProvider : PushProvider {
    override val id: String = ID

    override fun start(context: Context, host: PushHost) {
        FcmPushProvider.host = host
        // The messaging service may run in a process started just for it: Firebase must be up by then.
        runCatching { app(context) }
    }

    override fun isAvailable(context: Context): Boolean = FcmConfig.clientFor(context.packageName) != null

    override fun projectId(context: Context): String? = BuildConfig.PROJECT_ID.takeIf { it.isNotBlank() }

    override suspend fun enable(context: Context): String {
        app(context) ?: error("This build has no Firebase app for ${context.packageName}.")
        val messaging = FirebaseMessaging.getInstance()
        messaging.isAutoInitEnabled = true
        return messaging.token.await()
    }

    override suspend fun disable(context: Context) {
        app(context) ?: return
        val messaging = FirebaseMessaging.getInstance()
        messaging.isAutoInitEnabled = false
        runCatching { messaging.deleteToken().await() }
    }

    /** The default Firebase app, made once from the compiled-in values. Null when this package has none. */
    private fun app(context: Context): FirebaseApp? {
        val appContext = context.applicationContext
        FirebaseApp.getApps(appContext).firstOrNull { it.name == FirebaseApp.DEFAULT_APP_NAME }?.let { return it }
        val client = FcmConfig.clientFor(appContext.packageName) ?: return null
        val options = FirebaseOptions.Builder()
            .setApplicationId(client.appId)
            .setApiKey(client.apiKey)
            .setProjectId(BuildConfig.PROJECT_ID)
            .setGcmSenderId(BuildConfig.SENDER_ID)
            .build()
        return synchronized(lock) {
            FirebaseApp.getApps(appContext).firstOrNull { it.name == FirebaseApp.DEFAULT_APP_NAME }
                ?: FirebaseApp.initializeApp(appContext, options)
        }
    }

    companion object {
        const val ID = "fcm"
        private val lock = Any()

        /** Set by [start]; the messaging service hands everything to it. */
        @Volatile internal var host: PushHost? = null
    }
}

private suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { cont ->
    addOnCompleteListener { task ->
        val error = task.exception
        when {
            error != null -> cont.resumeWithException(error)
            task.isCanceled -> cont.cancel()
            else -> cont.resume(task.result)
        }
    }
}
