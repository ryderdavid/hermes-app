package com.ryderdavid.hermes.push

import android.content.Context
import android.content.pm.PackageManager

/**
 * A way to wake the app from outside (docs/push-protocol.md). The app knows only this
 * interface; an extension module, such as `:push-fcm`, brings the implementation and names it
 * in its manifest. A build without an extension finds none.
 */
interface PushProvider {
    /** The provider's name on the wire: "fcm". */
    val id: String

    /** Called once, when the process starts, before anything else. */
    fun start(context: Context, host: PushHost)

    /** Whether this build and this phone can use the provider (it has a config for this app's package). */
    fun isAvailable(context: Context): Boolean

    /** The project the app was built for; the gateway refuses a different one. */
    fun projectId(context: Context): String?

    /** Turns delivery on and returns the registration token to give the gateway. */
    suspend fun enable(context: Context): String

    /** Turns delivery off on this phone and drops the token. */
    suspend fun disable(context: Context)
}

/** What a provider tells the app. Both may be called on any thread, in a process started just for it. */
interface PushHost {
    /** The provider replaced the token: register it again. */
    fun onNewToken(providerId: String, token: String)

    /** A message arrived. It carries no text to show: the app reads the truth from the gateway. */
    fun onMessage(providerId: String, data: Map<String, String>)
}

object PushProviders {
    /** `<meta-data>` in an extension's manifest: the class name of its [PushProvider]. */
    const val META_PROVIDER = "com.ryderdavid.hermes.push.provider"

    /** The class the merged manifest names, or null in a build without an extension. */
    fun providerClassName(context: Context): String? = runCatching {
        context.packageManager.getApplicationInfo(context.packageName, PackageManager.GET_META_DATA)
            .metaData?.getString(META_PROVIDER)
    }.getOrNull()?.takeIf { it.isNotBlank() }

    /** The extension's provider, or null when there is none or it cannot be made. */
    fun discover(context: Context): PushProvider? = instantiate(providerClassName(context))

    fun instantiate(className: String?): PushProvider? {
        if (className.isNullOrBlank()) return null
        return runCatching { Class.forName(className).getDeclaredConstructor().newInstance() as? PushProvider }.getOrNull()
    }
}
