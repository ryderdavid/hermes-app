package com.ryderdavid.hermes.data.chat

import com.ryderdavid.hermes.core.json.long
import com.ryderdavid.hermes.core.json.str
import kotlinx.serialization.json.JsonObject
import java.util.concurrent.ConcurrentHashMap

/**
 * The two fences stock Hermes puts on a session's controls (its canonical session authority):
 *
 * - [generation], the session's `execution_generation`: every turn control (`session.interrupt`,
 *   `approval.respond`, `clarify.respond`) and most `session.mutate` operations name it, so an
 *   answer meant for one turn can never reach the next.
 * - [revision], the session's CAS `revision`: every `session.mutate` names it as `expected_revision`.
 *
 * Both arrive on the `session.create` / `session.resume` snapshot, on live events (the generation
 * beside each event's payload; the revision on `session.info`) and on mutation receipts and fence
 * refusals. Neither ever moves backwards here, except that `session.info` states the revision
 * outright, as the desktop client takes it. Prompts (approval and clarify cards) remember the
 * generation they were asked in.
 */
class SessionFences {
    @Volatile var revision: Long? = null
        private set
    @Volatile var generation: Long? = null
        private set
    /** The snapshot said whether the queue is held (`queue_held`): this server takes `hold_queue` on an interrupt. */
    @Volatile var holdQueueSupported: Boolean = false
        private set

    private val promptGenerations = ConcurrentHashMap<String, Long>()

    /** A `session.create` / `session.resume` snapshot: the session's fences as they are now. */
    fun adoptSnapshot(snapshot: JsonObject) {
        snapshot.long("revision")?.let { revision = it }
        snapshot.long("execution_generation")?.let { raiseGeneration(it) }
        if (snapshot["queue_held"] != null) holdQueueSupported = true
    }

    /**
     * A live event of this session. [frameGeneration] is the generation stamped beside the payload.
     * Returns false for a frame older than the generation already seen (a late frame of an earlier turn).
     */
    fun adoptEvent(type: String, frameGeneration: Long?, payload: JsonObject): Boolean {
        val gen = frameGeneration ?: payload.long("execution_generation")
        if (gen != null) {
            val current = generation
            if (current != null && gen < current) return false
            generation = gen
        }
        val rev = payload.long("revision")
        if (rev != null) {
            if (type == "session.info") revision = rev
            else if (type == "session.updated") raiseRevision(rev)
        }
        if (type == "approval.request" || type == "clarify.request") {
            val id = payload.str("prompt_id")
            val promptGen = payload.long("execution_generation") ?: gen
            if (id != null && promptGen != null) promptGenerations[id] = promptGen
        } else if (type.endsWith(".settled")) {
            payload.str("prompt_id")?.let { promptGenerations.remove(it) }
        }
        return true
    }

    /** A prompt restored from a snapshot's `prompts`. */
    fun adoptPrompt(promptId: String, generation: Long?) {
        if (generation != null) promptGenerations[promptId] = generation
    }

    /** The generation prompt [promptId] was asked in; the session's current one when not known. */
    fun promptGeneration(promptId: String): Long? = promptGenerations[promptId] ?: generation

    /** A `session.mutate` receipt: the revision and generation it reached. */
    fun adoptReceipt(receipt: JsonObject) {
        receipt.long("revision")?.let(::raiseRevision)
        receipt.long("execution_generation")?.let(::raiseGeneration)
    }

    /** A fence refusal (`revision_conflict`, `stale_generation`) names the current fences in its `data`. */
    fun adoptRefusal(data: JsonObject?) {
        data ?: return
        data.long("revision")?.let(::raiseRevision)
        data.long("execution_generation")?.let(::raiseGeneration)
    }

    private fun raiseRevision(value: Long) {
        val current = revision
        if (current == null || value > current) revision = value
    }

    private fun raiseGeneration(value: Long) {
        val current = generation
        if (current == null || value > current) generation = value
    }

    companion object {
        /** Refusal reasons after which a mutation wrote nothing and may be retried once at the named fences. */
        val FENCE_REASONS = setOf("revision_conflict", "stale_generation")
    }
}
