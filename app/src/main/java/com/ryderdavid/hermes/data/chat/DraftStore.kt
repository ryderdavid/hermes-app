package com.ryderdavid.hermes.data.chat

import android.content.Context
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put

/**
 * Unsent text of every compose box (chat composer, new chat, Home, thread steer and
 * follow-up), kept on the phone so backing out, the app being killed, or a chat
 * being released never loses what was typed (hermes-agent-0ha).
 * Reads are synchronous so a reopened screen starts with its draft, not a flash of empty.
 */
interface DraftStore {
    fun load(key: String): DraftState?
    /** Saves [draft]; a blank text removes the entry. */
    fun save(key: String, draft: DraftState)
}

object Drafts {
    @Volatile var installed: DraftStore? = null

    /** An existing chat's composer. */
    fun chatKey(connectionId: String?, sessionId: String) = "${connectionId ?: "local"}|session:$sessionId"

    /**
     * A new chat's composer, one slot per place a new chat starts (no project, or a
     * project): the + button reopens the text typed there until it is sent.
     */
    fun newChatKey(connectionId: String?, projectId: String?) = "${connectionId ?: "local"}|new:${projectId.orEmpty()}"

    /** Any other compose box: [scope] names it (`home`, `thread:<chat>:<id>:steer`). */
    fun key(connectionId: String?, scope: String) = "${connectionId ?: "local"}|$scope"
}

internal object DraftCodec {
    fun encode(d: DraftState): String = Json.encodeToString(
        JsonObject.serializer(),
        buildJsonObject { put("t", d.text); put("s", d.selectionStart); put("e", d.selectionEnd) },
    )

    fun decode(raw: String?): DraftState? {
        val o = runCatching { Json.parseToJsonElement(raw ?: return null) as JsonObject }.getOrNull() ?: return null
        val text = (o["t"] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return null
        if (text.isBlank()) return null
        val start = ((o["s"] as? JsonPrimitive)?.intOrNull ?: text.length).coerceIn(0, text.length)
        val end = ((o["e"] as? JsonPrimitive)?.intOrNull ?: text.length).coerceIn(0, text.length)
        return DraftState(text, start, end)
    }
}

/** SharedPreferences: synchronous reads, and `apply()` coalesces the writes of fast typing. */
class SharedPrefsDraftStore(context: Context) : DraftStore {
    private val prefs = context.applicationContext.getSharedPreferences("hermes_drafts", Context.MODE_PRIVATE)

    override fun load(key: String): DraftState? = DraftCodec.decode(prefs.getString(key, null))

    override fun save(key: String, draft: DraftState) {
        val e = prefs.edit()
        if (draft.text.isBlank()) e.remove(key) else e.putString(key, DraftCodec.encode(draft))
        e.apply()
    }
}

/** For tests, and a fallback when nothing is installed. */
class MemoryDraftStore : DraftStore {
    val entries = mutableMapOf<String, DraftState>()
    override fun load(key: String) = entries[key]
    override fun save(key: String, draft: DraftState) {
        if (draft.text.isBlank()) entries.remove(key) else entries[key] = draft
    }
}
