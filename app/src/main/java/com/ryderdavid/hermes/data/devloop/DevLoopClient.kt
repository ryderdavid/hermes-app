package com.ryderdavid.hermes.data.devloop

import com.ryderdavid.hermes.core.json.obj
import com.ryderdavid.hermes.core.json.objAt
import com.ryderdavid.hermes.core.json.str
import com.ryderdavid.hermes.core.network.DashboardApi
import com.ryderdavid.hermes.core.network.HttpException
import com.ryderdavid.hermes.data.kanban.DashboardRequester
import com.ryderdavid.hermes.data.kanban.requester
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.File

/** A streamed dashboard GET to a file; returns the response's `X-Content-SHA256` header, if any. */
fun interface ApkDownloader {
    suspend fun download(endpoint: String, target: File): String?
}

/** What the app reads from and tells the dev-loop plugin. Tests pass a fake. */
interface DevLoopSource {
    /** True when the plugin answers, false when the server has none (404), null when it could not tell. */
    suspend fun present(): Boolean?
    suspend fun requests(): List<DevRequest>
    suspend fun offers(): List<DevOffer>
    /** The first message for a new development chat (the plugin builds it; it starts nothing). */
    suspend fun requestMessage(text: String): String
    /** The offer as the plugin recorded the answer. */
    suspend fun approve(offerId: String, by: String): DevOffer
    suspend fun refuse(offerId: String, by: String): DevOffer
    /** Streams an approved offer's APK to [target]; returns the server's `X-Content-SHA256`. */
    suspend fun downloadApk(offerId: String, target: File): String?
    /** `GET /pending`: everything on `main` since the approved build, and the latest build. */
    suspend fun pending(): PendingBuild
    /** `POST /pending/build` (Build and install): the started build, or null when one already runs (409). */
    suspend fun startBuild(by: String): BuildRun?
}

/**
 * The plugin's REST (`/api/plugins/dev-loop/…` on the dashboard origin), with the dashboard's
 * auth. Stock Hermes answers 404 for a plugin that is not installed: then the app shows nothing
 * of the loop (spec app-on-stock-hermes: "Features without a backend are hidden").
 */
class DevLoopClient(private val http: DashboardRequester, private val downloader: ApkDownloader) : DevLoopSource {
    constructor(dashboard: DashboardApi) : this(
        dashboard.requester(),
        ApkDownloader { endpoint, target -> dashboard.download(endpoint, target)[SHA_HEADER] },
    )

    private suspend fun get(path: String): JsonObject =
        http.request("GET", "$BASE/$path", emptyMap(), null).obj ?: throw HttpException(502, "dev-loop: $path is not an object")

    private suspend fun post(path: String, body: JsonObject): JsonObject =
        http.request("POST", "$BASE/$path", emptyMap(), body).obj ?: throw HttpException(502, "dev-loop: $path is not an object")

    override suspend fun present(): Boolean? = try {
        get("health")
        true
    } catch (e: HttpException) {
        if (e.code == 404) false else null
    } catch (e: Exception) {
        if (e is kotlinx.coroutines.CancellationException) throw e
        null
    }

    override suspend fun requests() = DevRequest.parseList(get("requests"))

    override suspend fun offers() = DevOffer.parseList(get("offers"))

    override suspend fun requestMessage(text: String): String =
        post("requests", buildJsonObject { put("text", text) }).str("chat_message") ?: requestMessage(text)

    override suspend fun approve(offerId: String, by: String) = decide(offerId, "approve", by)

    override suspend fun refuse(offerId: String, by: String) = decide(offerId, "refuse", by)

    private suspend fun decide(offerId: String, verb: String, by: String): DevOffer {
        val reply = post("offers/${seg(offerId)}/$verb", buildJsonObject { put("by", by) })
        return reply.objAt("offer")?.let(DevOffer::parse) ?: throw HttpException(502, "dev-loop: no offer in the answer")
    }

    override suspend fun downloadApk(offerId: String, target: File): String? =
        downloader.download("$BASE/offers/${seg(offerId)}/apk", target)

    override suspend fun pending(): PendingBuild =
        PendingBuild.parse(get("pending")) ?: throw HttpException(502, "dev-loop: pending has no main commit")

    override suspend fun startBuild(by: String): BuildRun? = try {
        post("pending/build", buildJsonObject { put("by", by) }).objAt("build")?.let(BuildRun::parse)
            ?: throw HttpException(502, "dev-loop: no build in the answer")
    } catch (e: HttpException) {
        if (e.code == 409) null else throw e
    }

    companion object {
        const val BASE = "plugins/dev-loop"
        const val SHA_HEADER = "X-Content-SHA256"

        /** Offer ids are `off_<digits>_<hex>`; encode anyway so a stray character cannot change the path. */
        private fun seg(id: String): String = java.net.URLEncoder.encode(id, "UTF-8").replace("+", "%20")
    }
}
