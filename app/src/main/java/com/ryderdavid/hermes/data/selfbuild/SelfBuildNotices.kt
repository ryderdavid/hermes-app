package com.ryderdavid.hermes.data.selfbuild

/** The run states worth telling the person about, once each. */
enum class NoticeKind { Ready, Failed, NeedsInput, Promoted }

/** One thing to tell the person: a run reached a state that needs them, or that they waited for. */
data class SelfBuildNotice(val kind: NoticeKind, val run: Run, val key: String)

/**
 * Which notifications a list of runs calls for, given what was already told. Pure, so the live
 * socket path and the background poll share it and a state notifies once, across restarts and
 * for events that arrived while the app was offline.
 */
object SelfBuildNotices {
    fun kindOf(run: Run): NoticeKind? = when (run.state) {
        RunState.Ready -> NoticeKind.Ready
        RunState.Failed -> NoticeKind.Failed
        RunState.NeedsInput -> NoticeKind.NeedsInput
        RunState.Promoted -> NoticeKind.Promoted
        else -> null
    }

    /** A stable name for "this run, this attempt, this state" (and this question, when it asks one). */
    fun keyOf(run: Run): String? {
        val kind = kindOf(run) ?: return null
        val detail = if (kind == NoticeKind.NeedsInput) ":" + (run.question?.text.orEmpty().hashCode()) else ""
        return "${run.id}:${run.attempt}:${run.state.wire}$detail"
    }

    /**
     * What a first sync on a connection tells: only what waits on the person now (a ready build,
     * a question). Old outcomes (failed, promoted) are recorded without a word, so adding a
     * server does not replay its history.
     */
    fun first(runs: List<Run>): List<SelfBuildNotice> =
        diff(runs.filter { it.state == RunState.Ready || it.state == RunState.NeedsInput }, emptySet())

    /** Every key the current list holds: what a first sync records. */
    fun keys(runs: List<Run>): Set<String> = runs.mapNotNull(::keyOf).toSet()

    /** The notices to post for [runs], oldest first, leaving out everything in [seen]. */
    fun diff(runs: List<Run>, seen: Set<String>): List<SelfBuildNotice> = runs
        .sortedBy { it.updatedAt }
        .mapNotNull { run ->
            val key = keyOf(run) ?: return@mapNotNull null
            if (key in seen) null else SelfBuildNotice(kindOf(run)!!, run, key)
        }

    /**
     * The seen set to store after a sync: what was seen and is still listed, plus the new keys.
     * Keys of runs that left the list are dropped, so the set cannot grow without bound.
     */
    fun nextSeen(runs: List<Run>, seen: Set<String>): Set<String> {
        val ids = runs.map { it.id }.toSet()
        return seen.filter { it.substringBefore(':') in ids }.toSet() + keys(runs)
    }
}

/** Where the "already told" set and the "this gateway knows self-build" flag are kept, per connection. */
interface SelfBuildStore {
    /** Null until the first sync on this connection, which tells only what waits on the person. */
    suspend fun seen(connectionId: String): Set<String>?
    suspend fun setSeen(connectionId: String, keys: Set<String>)
    suspend fun supported(connectionId: String): Boolean
    suspend fun setSupported(connectionId: String, value: Boolean)
}

class MemorySelfBuildStore : SelfBuildStore {
    private val seen = mutableMapOf<String, Set<String>>()
    private val supported = mutableSetOf<String>()
    override suspend fun seen(connectionId: String): Set<String>? = seen[connectionId]
    override suspend fun setSeen(connectionId: String, keys: Set<String>) { seen[connectionId] = keys }
    override suspend fun supported(connectionId: String): Boolean = connectionId in supported
    override suspend fun setSupported(connectionId: String, value: Boolean) {
        if (value) supported += connectionId else supported -= connectionId
    }
}

/** The process-wide store; [com.ryderdavid.hermes.AppContainer] installs the DataStore one. */
object SelfBuildStores {
    @Volatile var installed: SelfBuildStore = MemorySelfBuildStore()
}
