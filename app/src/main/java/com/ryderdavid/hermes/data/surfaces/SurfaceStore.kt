package com.ryderdavid.hermes.data.surfaces

import android.util.Log
import com.ryderdavid.hermes.core.json.HermesJson
import com.ryderdavid.hermes.core.network.RpcException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

enum class SurfaceLoadFailure { UnknownSurface, Unavailable }

/** The provisional parts of one pending revision, kept beside the committed one. */
data class SurfaceStreamParts(val revision: Int, val nextSeq: Int, val messages: List<JsonObject>, val sizeHint: SurfaceSizeHint?)

/** What the chat knows about one surface. */
data class SurfaceEntry(
    val surfaceId: String,
    val envelope: SurfaceEnvelope? = null,
    /** From the history row, until the envelope is read. */
    val row: SurfaceRowAnnotation? = null,
    val loading: Boolean = false,
    val failure: SurfaceLoadFailure? = null,
    val stream: SurfaceStreamParts? = null,
    /** The card being written could not be finished (`stream_abort` invalid/error). */
    val streamFailed: Boolean = false,
    /** The streamed card was withdrawn before it committed: draw nothing. */
    val withdrawn: Boolean = false,
    /** canvas: the latest facts (`ui.canvas.facts`), merged per card. */
    val canvasFacts: JsonObject? = null,
    /** canvas: the latest hint (`ui.canvas.hint`). */
    val canvasHint: JsonObject? = null,
) {
    val title: String get() = envelope?.title ?: row?.title.orEmpty()
    val fallbackText: String get() = envelope?.fallbackText ?: row?.fallbackText.orEmpty()
    val renderer: String? get() = envelope?.renderer ?: row?.renderer?.takeIf { it.isNotEmpty() }
    val status: SurfaceStatus get() = envelope?.status ?: row?.status ?: if (stream != null) SurfaceStatus.Streaming else SurfaceStatus.Unknown
}

/** One line of the surface log: ids and reasons only, never payloads or form values. */
data class SurfaceDiagnostic(val event: String, val surfaceId: String?, val reason: String? = null)

/**
 * The surfaces of one chat (Flutter `lib/core/surfaces/surface_store.dart`),
 * kept current by the client rule of the wire contract:
 *
 * - a snapshot with a higher revision replaces the copy held;
 * - a patch applies only on top of its `base_revision`, a status or removed
 *   event only on top of `revision - 1`;
 * - an event at or below the revision held is a duplicate;
 * - anything else (a gap, an unknown `ui.surface.*` type, an event for a
 *   surface not held) is repaired by reading the surface again with [fetch].
 *
 * Streamed parts of a card still being written are kept beside the
 * committed revision and never mixed into it.
 */
class SurfaceStore(
    private val scope: CoroutineScope,
    private val fetch: (suspend (String) -> SurfaceEnvelope)?,
) {
    private val _entries = MutableStateFlow<Map<String, SurfaceEntry>>(emptyMap())
    val entries: StateFlow<Map<String, SurfaceEntry>> = _entries.asStateFlow()

    /** What the person set on this chat's cards and the gateway does not hold; gone with the chat. */
    val local = SurfaceLocalStore()

    private val refetch = mutableSetOf<String>()

    private val _canvasPatches = kotlinx.coroutines.flow.MutableSharedFlow<SurfaceEvent.Patch>(extraBufferCapacity = 64)

    /** Canvas patches as they apply, for an open canvas page to replay. */
    val canvasPatches: kotlinx.coroutines.flow.SharedFlow<SurfaceEvent.Patch> = _canvasPatches

    /** Reads wait until the chat is bound to a session; until then they are only noted. */
    private var ready = false
    private val deferred = linkedSetOf<String>()

    /** The chat is (re)bound: run the reads that waited. */
    fun setReady(value: Boolean) {
        ready = value
        if (!value) return
        val waiting = deferred.toList()
        deferred.clear()
        waiting.forEach { repair(it) }
    }
    private val _diagnostics = ArrayDeque<SurfaceDiagnostic>()
    val diagnostics: List<SurfaceDiagnostic> get() = _diagnostics.toList()

    fun entry(surfaceId: String): SurfaceEntry? = _entries.value[surfaceId]

    private fun log(event: String, surfaceId: String?, reason: String? = null) {
        _diagnostics.addLast(SurfaceDiagnostic(event, surfaceId, reason))
        while (_diagnostics.size > 200) _diagnostics.removeFirst()
        Log.d(TAG, "$event ${surfaceId.orEmpty()} ${reason.orEmpty()}")
    }

    private fun edit(surfaceId: String, block: (SurfaceEntry) -> SurfaceEntry) =
        _entries.update { it + (surfaceId to block(it[surfaceId] ?: SurfaceEntry(surfaceId))) }

    /**
     * Applies one routed event (`ui.surface.*`, `ui.canvas.facts|hint`).
     * Returns the id of a surface the chat should place in its transcript
     * if it has not yet, or null.
     */
    fun apply(type: String, payload: JsonObject): String? {
        when (type) {
            SurfaceEventType.CANVAS_FACTS -> {
                val id = payload["surface_id"].nonEmpty() ?: return null
                val facts = payload["facts"] as? JsonObject ?: return null
                edit(id) { e -> e.copy(canvasFacts = JsonObject((e.canvasFacts ?: currentFacts(e)).orEmpty() + facts)) }
                return null
            }
            SurfaceEventType.CANVAS_HINT -> {
                val id = payload["surface_id"].nonEmpty() ?: return null
                edit(id) { it.copy(canvasHint = payload) }
                return null
            }
        }
        return when (val event = SurfaceEvent.parse(type, payload) ?: return null) {
            is SurfaceEvent.Snapshot -> { applySnapshot(event.surface); event.surfaceId }
            is SurfaceEvent.Patch -> { applyPatch(event); event.surfaceId }
            is SurfaceEvent.Status -> { applyStatus(event); event.surfaceId }
            is SurfaceEvent.Removed -> { applyRemoved(event); null }
            is SurfaceEvent.Stream -> { applyStream(event); event.surfaceId }
            is SurfaceEvent.StreamAbort -> { applyStreamAbort(event); null }
            is SurfaceEvent.StreamIgnored -> { log("stream_unreadable", event.surfaceId, event.type); null }
            is SurfaceEvent.Unknown -> {
                log("unknown_event", event.surfaceId, event.type)
                event.surfaceId?.let { repair(it); it }
            }
        }
    }

    private fun currentFacts(e: SurfaceEntry): JsonObject? = e.envelope?.payload?.get("facts") as? JsonObject

    /** Takes [surface] as a snapshot is taken (also the result of `ui.canvas.create`). */
    fun applySnapshot(surface: SurfaceEnvelope) {
        val held = entry(surface.surfaceId)?.envelope
        val replaces = held == null || surface.revision > held.revision ||
            (surface.revision == held.revision && !held.hasPayload && surface.hasPayload)
        edit(surface.surfaceId) { e ->
            val stream = e.stream?.takeIf { it.revision > surface.revision }
            if (!replaces) e.copy(stream = stream) else e.copy(envelope = surface, stream = stream, failure = null, withdrawn = false, streamFailed = false)
        }
        if (!replaces) log("duplicate", surface.surfaceId, "snapshot")
    }

    private fun applyPatch(patch: SurfaceEvent.Patch) {
        val held = entry(patch.surfaceId)?.envelope
        if (held == null) {
            log("gap", patch.surfaceId, "patch_without_base"); repair(patch.surfaceId); return
        }
        if (patch.revision <= held.revision) {
            log("duplicate", patch.surfaceId, "patch"); return
        }
        if (patch.ops != null) {
            val next = if (patch.baseRevision == held.revision) CanvasOps.envelopeAfterPatch(held, patch) else null
            if (next == null) {
                log("gap", patch.surfaceId, "canvas_patch"); repair(patch.surfaceId); return
            }
            edit(patch.surfaceId) { it.copy(envelope = next) }
            _canvasPatches.tryEmit(patch)
            return
        }
        val messages = held.a2uiMessages
        if (patch.baseRevision != held.revision || messages == null) {
            log("gap", patch.surfaceId, "patch"); repair(patch.surfaceId); return
        }
        val all = messages + patch.messages
        if (payloadBytes(all) > SurfaceClientCapabilities.MAX_PAYLOAD_BYTES || all.size > MAX_PATCH_MESSAGES) {
            log("gap", patch.surfaceId, "patch_over_limit")
            edit(patch.surfaceId) { it.copy(envelope = held.withoutPayload()) }
            repair(patch.surfaceId)
            return
        }
        val next = held.copy(
            revision = patch.revision,
            status = patch.status ?: held.status,
            statusReason = if (patch.status == null || patch.status == held.status) held.statusReason else null,
            actions = patch.actions ?: held.actions,
            payload = JsonObject(held.payload.orEmpty() + ("messages" to JsonArray(all))),
        )
        edit(patch.surfaceId) { e -> e.copy(envelope = next, stream = e.stream?.takeIf { it.revision > next.revision }) }
    }

    private fun applyStatus(event: SurfaceEvent.Status) {
        val held = entry(event.surfaceId)?.envelope
        if (held == null) {
            log("gap", event.surfaceId, "status_without_base"); repair(event.surfaceId); return
        }
        if (event.revision <= held.revision) {
            log("duplicate", event.surfaceId, "status"); return
        }
        if (event.revision - 1 != held.revision) {
            log("gap", event.surfaceId, "status"); repair(event.surfaceId); return
        }
        val payload = if (event.answer != null && held.payload != null) JsonObject(held.payload + ("answer" to event.answer)) else held.payload
        edit(event.surfaceId) {
            it.copy(envelope = held.copy(revision = event.revision, status = event.status, payload = payload, statusReason = event.reason))
        }
    }

    private fun applyRemoved(event: SurfaceEvent.Removed) {
        val held = entry(event.surfaceId)?.envelope
        if (held == null) {
            log("gap", event.surfaceId, "removed_without_base"); repair(event.surfaceId); return
        }
        if (event.revision <= held.revision) return
        if (event.revision - 1 != held.revision) {
            repair(event.surfaceId); return
        }
        edit(event.surfaceId) { it.copy(envelope = held.copy(revision = event.revision, status = SurfaceStatus.Removed, actions = emptyList(), statusReason = null)) }
        local.forget(event.surfaceId)
    }

    private fun applyStream(event: SurfaceEvent.Stream) {
        val e = entry(event.surfaceId)
        val committed = e?.envelope?.revision ?: 0
        // Only the revision after the committed one is pending.
        if (event.revision <= committed) return
        val parts = e?.stream
        val next = when {
            parts == null || parts.revision != event.revision -> if (event.seq == 0) SurfaceStreamParts(event.revision, 1, event.messages, event.sizeHint) else null
            event.seq == parts.nextSeq -> parts.copy(nextSeq = parts.nextSeq + 1, messages = parts.messages + event.messages, sizeHint = event.sizeHint ?: parts.sizeHint)
            event.seq < parts.nextSeq -> parts // a duplicate
            else -> null // a gap: wait for the snapshot
        }
        if (next == null) {
            log("stream_gap", event.surfaceId)
            edit(event.surfaceId) { it.copy(stream = parts?.takeIf { p -> p.revision == event.revision }) }
            return
        }
        edit(event.surfaceId) { it.copy(stream = next, withdrawn = false, streamFailed = false) }
    }

    private fun applyStreamAbort(event: SurfaceEvent.StreamAbort) {
        val e = entry(event.surfaceId) ?: return
        if (e.stream == null || e.stream.revision != event.revision) return
        edit(event.surfaceId) {
            it.copy(
                stream = null,
                streamFailed = event.isFailure && it.envelope == null,
                withdrawn = !event.isFailure && it.envelope == null,
            )
        }
    }

    /** A `ui_surface` history row was seen: its title and fallback show at once; the payload is read. */
    fun seedFromRow(row: SurfaceRowAnnotation) {
        val e = entry(row.surfaceId)
        edit(row.surfaceId) { it.copy(row = row) }
        val held = e?.envelope
        val stale = held == null || !held.hasPayload || (row.revision != null && row.revision > held.revision)
        if (stale && e?.loading != true && e?.failure == null) repair(row.surfaceId)
    }

    /** Reads [surfaceId] if no payload is held yet (a card coming into view). */
    fun ensureLoaded(surfaceId: String) {
        val e = entry(surfaceId)
        if (e?.envelope?.hasPayload == true || e?.loading == true || e?.failure != null || e?.stream != null) return
        repair(surfaceId)
    }

    /** Reads the surface again after a failed read (the card's Retry). */
    fun retry(surfaceId: String) {
        edit(surfaceId) { it.copy(failure = null) }
        repair(surfaceId)
    }

    /** Reads [surfaceId] again and replaces the copy held. One read per surface at a time. */
    fun repair(surfaceId: String) {
        val fetch = fetch ?: return
        if (!ready) {
            deferred += surfaceId
            return
        }
        if (entry(surfaceId)?.loading == true) {
            refetch += surfaceId
            return
        }
        edit(surfaceId) { it.copy(loading = true, failure = null) }
        scope.launch {
            try {
                do {
                    refetch -= surfaceId
                    val surface = fetch(surfaceId)
                    if (surface.surfaceId != surfaceId) throw IllegalStateException("read returned another surface")
                    val heldNow = entry(surfaceId)?.envelope
                    // A read older than what events brought since must not replace it.
                    if (heldNow != null && (surface.revision < heldNow.revision ||
                            (surface.revision == heldNow.revision && heldNow.hasPayload && !surface.hasPayload))
                    ) {
                        log("stale_read", surfaceId)
                        continue
                    }
                    edit(surfaceId) { it.copy(envelope = surface, stream = it.stream?.takeIf { s -> s.revision > surface.revision }) }
                    log("repaired", surfaceId)
                } while (surfaceId in refetch)
                edit(surfaceId) { it.copy(loading = false) }
            } catch (e: Throwable) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                val unknown = e is RpcException && (SurfaceRefusalReason.parse(e.reason) == SurfaceRefusalReason.UnknownSurface || e.code == 4004)
                log("read_failed", surfaceId, if (unknown) "unknown_surface" else "unavailable")
                edit(surfaceId) {
                    it.copy(loading = false, failure = if (unknown) SurfaceLoadFailure.UnknownSurface else SurfaceLoadFailure.Unavailable)
                }
                refetch -= surfaceId
            }
        }
    }

    /** Reads every surface held again (after a reconnect). */
    fun reseed() {
        _entries.value.keys.forEach { repair(it) }
    }

    companion object {
        private const val TAG = "SurfaceStore"
        const val MAX_PATCH_MESSAGES = 2000

        fun payloadBytes(messages: List<JsonElement>): Int =
            HermesJson.encodeToString(JsonArray.serializer(), JsonArray(messages)).toByteArray(Charsets.UTF_8).size
    }
}
