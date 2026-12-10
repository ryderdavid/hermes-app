package com.ryderdavid.hermes.data.mindmap

import com.ryderdavid.hermes.core.json.arrAt
import com.ryderdavid.hermes.core.json.double
import com.ryderdavid.hermes.core.json.obj
import com.ryderdavid.hermes.core.json.str
import com.ryderdavid.hermes.core.network.RpcException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** One gateway call; null when there is no gateway connection to make it on. */
typealias MindMapRpc = suspend (method: String, params: JsonObject, timeoutMs: Long) -> JsonElement?

/** The gateway's answer when a note changed since it was read (`assist.notes.put`). */
private const val NOTE_CONFLICT = 4090

/**
 * Mind maps kept as notes in the wiki, through the gateway (`assist.notes.*`), so they sit beside
 * everything else Hermes knows and open in any Markdown editor.
 */
class GatewayMindMapStore(private val rpc: MindMapRpc) : MindMapStore {
    private suspend fun call(method: String, params: JsonObject): JsonObject =
        rpc(method, params, 20_000)?.obj ?: throw RpcException(-32601, "Mind maps need the gateway connection")

    override suspend fun list(): List<MindMapInfo> =
        call("assist.notes.list", buildJsonObject { put("kind", "mindmap") }).arrAt("notes").orEmpty().mapNotNull { e ->
            val o = e.obj ?: return@mapNotNull null
            val name = o.str("name") ?: return@mapNotNull null
            MindMapInfo(
                name, o.str("title")?.takeIf { it.isNotBlank() } ?: name, o.double("nodes")?.toInt() ?: 0,
                ((o.double("modified_at") ?: 0.0) * 1000).toLong(), o.str("hash").orEmpty(),
            )
        }

    override suspend fun get(name: String): MindMapDoc? = try {
        val o = call("assist.notes.get", buildJsonObject { put("kind", "mindmap"); put("name", name) })
        o.str("content")?.let { MindMapDoc(o.str("name") ?: name, it, o.str("hash") ?: mindMapHash(it)) }
    } catch (e: RpcException) {
        if (e.code == 4004 || e.code == 4040) null else throw e
    }

    override suspend fun put(name: String, content: String, baseHash: String?): MindMapPut = try {
        val o = call("assist.notes.put", buildJsonObject {
            put("kind", "mindmap"); put("name", name); put("content", content)
            if (baseHash != null) put("base_hash", baseHash)
        })
        MindMapPut.Saved(o.str("hash") ?: mindMapHash(content))
    } catch (e: RpcException) {
        if (e.code != NOTE_CONFLICT) throw e
        // The note changed since it was read. If it is gone altogether, this save simply makes it again.
        val current = get(name)
        if (current != null) MindMapPut.Conflict(current)
        else if (baseHash != null) put(name, content, null)
        else throw e
    }

    override suspend fun delete(name: String) {
        call("assist.notes.delete", buildJsonObject { put("kind", "mindmap"); put("name", name) })
    }
}

/**
 * The store the app uses: the wiki when the bound gateway keeps mind maps, this phone otherwise.
 * Maps drawn on the phone move to the wiki the first time it is there, so there is one list.
 */
class RoutedMindMapStore(
    private val local: MindMapStore,
    private val remote: MindMapStore,
    private val remoteReady: () -> Boolean,
) : MindMapStore {
    private var movedUp = false

    private suspend fun active(): MindMapStore {
        if (!remoteReady()) return local
        if (!movedUp) {
            movedUp = true
            runCatching {
                val mine = local.list()
                if (mine.isNotEmpty()) {
                    val taken = remote.list().map { it.name }.toMutableList()
                    for (info in mine) {
                        val doc = local.get(info.name) ?: continue
                        val name = uniqueMindMapName(info.name, taken)
                        if (remote.put(name, doc.content, null) is MindMapPut.Saved) {
                            taken += name
                            local.delete(info.name)
                        }
                    }
                }
            }.onFailure { movedUp = false }
        }
        return remote
    }

    override suspend fun list() = active().list()
    override suspend fun get(name: String) = active().get(name)
    override suspend fun put(name: String, content: String, baseHash: String?) = active().put(name, content, baseHash)
    override suspend fun delete(name: String) = active().delete(name)
}

/** The gateway's part in mind maps: ideas for a node, and a map drawn from a chat. */
class GatewayMindMapAssist(private val rpc: MindMapRpc, private val ready: () -> Boolean) : MindMapAssist {
    override val available: Boolean get() = ready()

    override suspend fun expand(root: String, path: List<String>, siblings: List<String>, children: List<String>): List<Suggestion> {
        fun strings(items: List<String>) = JsonArray(items.map(::JsonPrimitive))
        val raw = rpc("assist.mindmap.expand", buildJsonObject {
            put("root", root); put("path", strings(path)); put("siblings", strings(siblings)); put("children", strings(children))
        }, 45_000)
        return raw?.obj?.arrAt("children").orEmpty().mapNotNull { e ->
            val o = e.obj ?: return@mapNotNull null
            Suggestion(o.str("text")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null, o.str("note")?.takeIf { it.isNotBlank() })
        }
    }

    override suspend fun fromChat(sessionId: String): Pair<String, String>? {
        val o = rpc("assist.mindmap.from_chat", buildJsonObject { put("session_id", sessionId) }, 60_000)?.obj ?: return null
        val md = o.str("markdown")?.takeIf { it.isNotBlank() } ?: return null
        return (o.str("title")?.takeIf { it.isNotBlank() } ?: "Chat map") to md
    }
}
