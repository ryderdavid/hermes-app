package com.ryderdavid.hermes.push.fcm

/** One Android app of the Firebase project, as google-services.json lists it. */
data class FcmClient(val packageName: String, val appId: String, val apiKey: String)

/** The Firebase values compiled into this module from google-services.json. */
object FcmConfig {
    /** Parses "package|app id|api key;…"; broken entries are dropped. */
    fun parse(clients: String): List<FcmClient> = clients.split(';').mapNotNull { entry ->
        val parts = entry.split('|')
        if (parts.size != 3 || parts.any { it.isBlank() }) null else FcmClient(parts[0].trim(), parts[1].trim(), parts[2].trim())
    }

    /** The app registered for exactly this package; a package the project does not know has none. */
    fun clientFor(packageName: String, clients: String = BuildConfig.CLIENTS): FcmClient? =
        parse(clients).firstOrNull { it.packageName == packageName }
}
