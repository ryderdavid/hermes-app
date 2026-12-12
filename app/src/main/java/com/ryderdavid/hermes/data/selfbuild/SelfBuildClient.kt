package com.ryderdavid.hermes.data.selfbuild

import com.ryderdavid.hermes.BuildConfig
import com.ryderdavid.hermes.core.network.ConnectCalls
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * What this app says about its own build with `selfbuild.client` after each connect (protocol
 * §11): the main app, or which dev build it is. The gateway files this app's requests with it, so
 * a fix asked for from a dev build is built on that build.
 */
object SelfBuildClient {
    const val METHOD = "selfbuild.client"

    /** The call's params. A dev build names its number, its fix's bead and its commit. */
    fun params(channel: String, version: String, devBuild: Int, devBead: String, devCommit: String): JsonObject = buildJsonObject {
        val dev = channel == SelfBuildWire.CHANNEL_DEV
        put("channel", if (dev) SelfBuildWire.CHANNEL_DEV else "main")
        put("version", version)
        if (dev && devBuild > 0) put("dev_build", devBuild)
        if (dev && devBead.isNotBlank()) put("dev_bead", devBead)
        if (dev && devCommit.isNotBlank()) put("dev_commit", devCommit)
    }

    /** This app's own build. */
    fun own(): JsonObject = params(BuildConfig.CHANNEL, BuildConfig.VERSION_NAME, BuildConfig.DEV_BUILD, BuildConfig.DEV_BEAD, BuildConfig.DEV_COMMIT)

    /** Makes every gateway connection say which build this is. */
    fun install() = ConnectCalls.register(METHOD) { own() }
}
