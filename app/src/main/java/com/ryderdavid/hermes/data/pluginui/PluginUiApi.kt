package com.ryderdavid.hermes.data.pluginui

import com.ryderdavid.hermes.core.network.DashboardApi
import com.ryderdavid.hermes.core.network.HttpException
import com.ryderdavid.hermes.core.network.friendlyMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.put

/** What a plugin route gave: the value, nothing because the plugin (or the item) is not there (404), or a failure. */
sealed interface PluginFetch<out T> {
    data class Ok<T>(val value: T) : PluginFetch<T>

    /** 404: the plugin is not installed or does not know the id. The marker then reads as plain text. */
    data object Missing : PluginFetch<Nothing>

    data class Failed(val message: String) : PluginFetch<Nothing>
}

/** An Atlas canvas as its card shows it. */
data class AtlasCanvasInfo(val id: String, val title: String, val revision: Int)

/** Summary row from `GET /api/plugins/atlas-intelligent-ui/canvases`. */
data class AtlasCanvasSummary(
    val id: String,
    val title: String,
    val revision: Int,
    val updatedAt: String?,
)

/** Summary row from `GET /api/plugins/hermes-rich-ui/views`. */
data class RichViewSummary(
    val id: String,
    val title: String,
    val subtitle: String?,
    val updatedAt: String?,
)

/** A saved, unsent edit of a canvas (`GET …/draft`). */
data class AtlasDraft(val baseRevision: Int, val canvas: JsonObject)

/** One OpenDesign project from `GET /api/plugins/open-design/projects`. */
data class OpenDesignProject(
    val id: String,
    val title: String,
    val designSystem: String?,
    val updatedAt: String?,
    val previewUrl: String?,
)

/** One mock-review board from the dashboard's list. [chatId] is the chat that made it, when it said. */
data class MockReview(
    val reviewId: String,
    val title: String,
    val status: String?,
    val rounds: Int?,
    val boardUrl: String?,
    val chatId: String?,
    val updatedAt: String?,
)

/**
 * The dashboard routes of hermes-rich-ui, atlas-intelligent-ui and mock-review, through the
 * app's [DashboardApi] (its auth, 401 retry). None of these routes takes a profile, so none is
 * scoped. Reads that cannot change (a rich card) are kept in memory for the process.
 */
class PluginUiApi(private val dashboard: DashboardApi, private val cacheScope: String) {

    suspend fun richCard(cardId: String): PluginFetch<RichCard> {
        val key = "$cacheScope\nrich\n$cardId"
        Cache.get<RichCard>(key)?.let { return PluginFetch.Ok(it) }
        return fetch { dashboard.request("GET", "plugins/hermes-rich-ui/cards/${seg(cardId)}", scoped = false) }.map { json ->
            RichUi.parse(json).also { Cache.put(key, it) }
        }
    }

    suspend fun richViews(): PluginFetch<List<RichViewSummary>> =
        fetch { dashboard.request("GET", "plugins/hermes-rich-ui/views", scoped = false) }.map(RichViews::parse)

    suspend fun atlasCanvases(): PluginFetch<List<AtlasCanvasSummary>> =
        fetch { dashboard.request("GET", "plugins/atlas-intelligent-ui/canvases", scoped = false) }.map(Atlas::parseList)

    suspend fun atlasCanvas(canvasId: String): PluginFetch<AtlasCanvasInfo> =
        fetch { dashboard.request("GET", "plugins/atlas-intelligent-ui/canvases/${seg(canvasId)}", scoped = false) }.map { json ->
            Atlas.info(json as JsonObject, canvasId)
        }

    /** The canvas as one self-contained page (`…/export?format=html`), ~0.6 MB. */
    suspend fun atlasExport(canvasId: String, locale: String = "en"): PluginFetch<String> =
        fetch {
            dashboard.request("GET", "plugins/atlas-intelligent-ui/canvases/${seg(canvasId)}/export", mapOf("format" to "html", "locale" to locale), scoped = false)
        }.map { json -> ((json as JsonObject)["content"] as JsonPrimitive).content }

    suspend fun atlasDraft(canvasId: String): AtlasDraft? = runCatching {
        val json = dashboard.request("GET", "plugins/atlas-intelligent-ui/canvases/${seg(canvasId)}/draft", scoped = false)
        Atlas.draft(json)
    }.getOrNull()

    /** Keeps what the person changed on the canvas, so the agent sees it on the next turn. */
    suspend fun saveAtlasDraft(canvasId: String, canvas: JsonObject, baseRevision: Int) {
        dashboard.request("PUT", "plugins/atlas-intelligent-ui/canvases/${seg(canvasId)}/draft", body = Atlas.draftBody(canvas, baseRevision), scoped = false)
    }

    /** The boards list, shared for [REVIEWS_TTL_MS] by every card of the server (one chat has many messages). */
    suspend fun mockReviews(fresh: Boolean = false): PluginFetch<List<MockReview>> = reviewsLock.withLock {
        val key = "$cacheScope\nreviews"
        val cached = Cache.get<Pair<Long, PluginFetch<List<MockReview>>>>(key)
        val now = System.currentTimeMillis()
        if (!fresh && cached != null && now - cached.first < REVIEWS_TTL_MS) return@withLock cached.second
        val result = fetch { dashboard.request("GET", "plugins/mock-review/reviews", scoped = false) }.map(MockReviews::parse)
        if (result !is PluginFetch.Failed) Cache.put(key, now to result)
        result
    }

    /** The read-only page of one round, as the `data:` URL the plugin gives. */
    suspend fun mockReviewView(reviewId: String): PluginFetch<String> =
        fetch { dashboard.request("GET", "plugins/mock-review/reviews/${seg(reviewId)}/view", scoped = false) }.map { json ->
            ((json as JsonObject)["data_url"] as? JsonPrimitive)?.content?.takeIf { it.startsWith("data:text/html") }
                ?: throw IllegalStateException("No preview for this board")
        }

    suspend fun openDesignProjects(): PluginFetch<List<OpenDesignProject>> =
        fetch { dashboard.request("GET", "plugins/open-design/projects", scoped = false) }.map { json ->
            val arr = (json as? JsonObject)?.get("projects") as? JsonArray ?: return@map emptyList()
            arr.mapNotNull { el ->
                val o = el as? JsonObject ?: return@mapNotNull null
                val id = (o["id"] as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val title = (o["title"] as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() } ?: id
                val designSystem = (o["design_system"] as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() && it != "null" }
                val updatedAt = (o["updated_at"] as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() && it != "null" }
                val previewUrl = (o["preview_url"] as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() && it != "null" }
                OpenDesignProject(id = id, title = title, designSystem = designSystem, updatedAt = updatedAt, previewUrl = previewUrl)
            }
        }

    suspend fun openDesignPreview(projectId: String): PluginFetch<String> =
        fetch { dashboard.request("GET", "plugins/open-design/projects/${seg(projectId)}/preview", scoped = false) }.map { json ->
            ((json as JsonObject)["html"] as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() }
                ?: throw IllegalStateException("No HTML preview for this OpenDesign project")
        }

    private suspend fun fetch(block: suspend () -> JsonElement): PluginFetch<JsonElement> = try {
        PluginFetch.Ok(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: HttpException) {
        if (e.code == 404) PluginFetch.Missing else PluginFetch.Failed(e.friendlyMessage())
    } catch (e: Exception) {
        PluginFetch.Failed(e.friendlyMessage())
    }

    private inline fun <T> PluginFetch<JsonElement>.map(transform: (JsonElement) -> T): PluginFetch<T> = when (this) {
        is PluginFetch.Ok -> try {
            PluginFetch.Ok(transform(value))
        } catch (e: Exception) {
            PluginFetch.Failed(e.message ?: "Unreadable answer")
        }
        PluginFetch.Missing -> PluginFetch.Missing
        is PluginFetch.Failed -> this
    }

    /** One path segment: ids are checked by the marker grammar already; this keeps a slash out anyway. */
    private fun seg(id: String) = java.net.URLEncoder.encode(id, "UTF-8").replace("+", "%20")

    private companion object {
        const val REVIEWS_TTL_MS = 20_000L
        val reviewsLock = kotlinx.coroutines.sync.Mutex()
    }

    private object Cache {
        private const val MAX = 48
        private val map = object : LinkedHashMap<String, Any>(MAX, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Any>?) = size > MAX
        }

        @Synchronized @Suppress("UNCHECKED_CAST")
        fun <T> get(key: String): T? = map[key] as? T

        @Synchronized fun put(key: String, value: Any) {
            map[key] = value
        }
    }
}

/** Pure readings of the Atlas answers. */
object Atlas {
    fun parseList(json: JsonElement): List<AtlasCanvasSummary> {
        val arr = when (json) {
            is JsonArray -> json
            is JsonObject -> (json["canvases"] as? JsonArray) ?: (json["items"] as? JsonArray)
            else -> null
        }.orEmpty()
        return arr.mapNotNull { e ->
            val o = e as? JsonObject ?: return@mapNotNull null
            val id = o.text("id") ?: return@mapNotNull null
            val title = o.text("title")?.takeIf { it.isNotBlank() }
                ?: ((o["canvas"] as? JsonObject)?.text("title")?.takeIf { it.isNotBlank() })
                ?: "Canvas"
            val rev = (o["revision"] as? JsonPrimitive)?.doubleOrNull?.toInt() ?: 1
            AtlasCanvasSummary(
                id = id,
                title = title,
                revision = rev,
                updatedAt = o.text("updated_at") ?: o.text("updatedAt"),
            )
        }
    }

    fun info(json: JsonObject, fallbackId: String): AtlasCanvasInfo {
        val canvas = json["canvas"] as? JsonObject
        val title = (canvas?.get("title") as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() } ?: "Canvas"
        val revision = (json["revision"] as? JsonPrimitive)?.doubleOrNull?.toInt() ?: 1
        return AtlasCanvasInfo((json["id"] as? JsonPrimitive)?.content ?: fallbackId, title, revision)
    }

    fun draft(json: JsonElement): AtlasDraft? {
        val o = json as? JsonObject ?: return null
        val canvas = o["canvas"] as? JsonObject ?: return null
        val base = (o["base_revision"] as? JsonPrimitive)?.doubleOrNull?.toInt() ?: return null
        return AtlasDraft(base, canvas)
    }

    /**
     * The `PUT …/draft` body: the canvas the page reported without the `summary` it adds for
     * hosts (the gateway's model refuses unknown keys), and the revision it was drawn from.
     */
    fun draftBody(canvas: JsonObject, baseRevision: Int): JsonObject = buildJsonObject {
        put("canvas", JsonObject(canvas.filterKeys { it != "summary" }))
        put("base_revision", baseRevision)
    }
}

object RichViews {
    fun parse(json: JsonElement): List<RichViewSummary> {
        val arr = ((json as? JsonObject)?.get("views") as? JsonArray).orEmpty()
        return arr.mapNotNull { e ->
            val o = e as? JsonObject ?: return@mapNotNull null
            val id = o.text("id") ?: o.text("card_id") ?: return@mapNotNull null
            RichViewSummary(
                id = id,
                title = o.text("title")?.takeIf { it.isNotBlank() } ?: "Rich Card",
                subtitle = o.text("subtitle") ?: o.text("summary"),
                updatedAt = o.text("updated_at") ?: o.text("created_at"),
            )
        }
    }
}

object MockReviews {
    fun parse(json: JsonElement): List<MockReview> =
        ((json as? JsonObject)?.get("reviews") as? JsonArray).orEmpty().mapNotNull { e ->
            val o = e as? JsonObject ?: return@mapNotNull null
            val id = o.text("review_id") ?: return@mapNotNull null
            val origin = o["origin"] as? JsonObject
            MockReview(
                reviewId = id,
                title = o.text("title") ?: id,
                status = o.text("status"),
                rounds = (o["rounds"] as? JsonPrimitive)?.doubleOrNull?.toInt(),
                boardUrl = o.text("board_url"),
                chatId = origin?.text("chat_id"),
                updatedAt = o.text("updated_at"),
            )
        }

    /** Boards made from the chat [sessionId] (the plugin stores a Desktop chat's id as its origin `chat_id`). */
    fun forChat(reviews: List<MockReview>, sessionId: String?): List<MockReview> =
        if (sessionId.isNullOrBlank()) emptyList() else reviews.filter { it.chatId == sessionId }

    /**
     * Where to open a board: the link in the message wins (it names the server the agent made the
     * board on), then the board URL the plugin stored. Null when neither is an http(s) URL.
     */
    fun boardUrl(link: MockReviewLink?, review: MockReview?): String? {
        link?.let { return it.boardUrl }
        val stored = review?.boardUrl ?: return null
        return TranscriptMarkers.mockReviewLinks(stored).firstOrNull()?.boardUrl
    }

    /** Fallback board metadata when the plugin list is still loading, failed, or does not include [link]. */
    fun fallback(link: MockReviewLink): MockReview = MockReview(
        reviewId = link.reviewId,
        title = link.reviewId,
        status = null,
        rounds = null,
        boardUrl = link.boardUrl,
        chatId = null,
        updatedAt = null,
    )
}

/** Whether a live board answers at all (any HTTP status counts; only no answer does not). */
object BoardProbe {
    private val client by lazy {
        com.ryderdavid.hermes.core.network.Http.client.newBuilder()
            .connectTimeout(3, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(4, java.util.concurrent.TimeUnit.SECONDS)
            .callTimeout(6, java.util.concurrent.TimeUnit.SECONDS)
            .followRedirects(false)
            .retryOnConnectionFailure(false)
            .build()
    }

    suspend fun reachable(url: String): Boolean = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        runCatching {
            client.newCall(okhttp3.Request.Builder().url(url).get().build()).execute().use { true }
        }.getOrDefault(false)
    }
}
