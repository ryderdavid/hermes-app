package com.ryderdavid.hermes.data.selfbuild

import com.ryderdavid.hermes.core.json.arrAt
import com.ryderdavid.hermes.core.json.obj
import com.ryderdavid.hermes.core.json.str
import com.ryderdavid.hermes.core.network.GatewayEvent
import com.ryderdavid.hermes.core.network.HttpException
import com.ryderdavid.hermes.core.network.RpcException
import com.ryderdavid.hermes.core.network.friendlyMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** How the repository reaches the gateway: JSON-RPC on the shared socket, REST without one. */
interface SelfBuildBackend {
    /** True when this connection has the gateway socket (needed for every action). */
    val hasSocket: Boolean
    /** True while the socket is connected; false sends a refresh to REST. */
    val socketReady: Boolean
    suspend fun rpc(method: String, params: JsonObject): JsonElement
    /** `GET /api/selfbuild/runs?limit=…`. */
    suspend fun restList(limit: Int): JsonElement
}

open class SelfBuildUnavailable(message: String) : Exception(message)

/** The gateway does not know the method (-32601): it is older than this app. */
class SelfBuildTooOld : SelfBuildUnavailable("This gateway cannot do that yet.")

/** The gateway refused a request (code 5081); [message] is its own sentence for the owner. */
class SelfBuildRefused(message: String) : Exception(message)

/**
 * Hermes improving itself, as this app sees it (docs/self-build-protocol.md): the runs, the
 * channels, and the owner's actions. One instance per workspace. It hears `selfbuild.run` for
 * every session (the per-chat transports drop events of other chats), merges runs by id with the
 * newer `updated_at` winning, lists again on every socket Ready, and falls back to REST without
 * a socket. A gateway that does not know the methods leaves [supported] false and the feature
 * hidden.
 */
class SelfBuildRepository(
    private val scope: CoroutineScope,
    private val backend: SelfBuildBackend,
    events: Flow<GatewayEvent>,
    /** Emits each time the socket becomes ready (first connect and every reconnect). */
    socketReady: Flow<Unit>,
    private val store: SelfBuildStore,
    private val connectionId: String,
) {
    private val _runs = MutableStateFlow<List<Run>>(emptyList())
    /** Newest first. Failed and abandoned runs stay in. */
    val runs: StateFlow<List<Run>> = _runs.asStateFlow()

    private val _channels = MutableStateFlow(Channels())
    val channels: StateFlow<Channels> = _channels.asStateFlow()

    private val _supported = MutableStateFlow(false)
    /** False until a list succeeds, and after the gateway says it does not know self-build. */
    val supported: StateFlow<Boolean> = _supported.asStateFlow()

    private val _listActions = MutableStateFlow<List<String>>(emptyList())
    /**
     * What the owner can do with the list as a whole (§4), today only `promote_all`. Empty from
     * a gateway that does not send it, and whenever there is no socket to act through.
     */
    val listActions: StateFlow<List<String>> = _listActions.asStateFlow()

    private val _onDevGateway = MutableStateFlow(false)
    /**
     * True when the gateway that answers is a dev gateway (§10): it shows the main gateway's runs
     * and hands requests to it, and it promotes, releases and rolls back nothing.
     */
    val onDevGateway: StateFlow<Boolean> = _onDevGateway.asStateFlow()

    private val _enabled = MutableStateFlow(true)
    /**
     * The gateway's `selfbuild.enabled` switch (§8). Off, a tagged message is an ordinary
     * message and `start` is refused, while the lists still answer: the page stays, read-only,
     * and everything that files a request hides. True until the gateway says otherwise.
     */
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    /** True when a tagged message will be taken as a request: supported, switched on, and a socket to act on. */
    val canTag: Boolean get() = _supported.value && _enabled.value && backend.hasSocket

    private val _pendingRollbacks = MutableStateFlow<Map<String, String>>(emptyMap())
    /**
     * Rollbacks the gateway accepted but has not finished (§8: a stable rollback returns at
     * once). "target:channel" -> the id of the build that was current when it was asked for;
     * the entry goes when that channel's current build changes.
     */
    val pendingRollbacks: StateFlow<Map<String, String>> = _pendingRollbacks.asStateFlow()

    private val _refreshing = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = _refreshing.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    /** Why the last refresh failed, for the page; null once one succeeds. */
    val error: StateFlow<String?> = _error.asStateFlow()

    private val _notices = MutableSharedFlow<SelfBuildNotice>(extraBufferCapacity = 32)
    /** Run states to tell the person about, each once (see [SelfBuildNotices]). */
    val notices: SharedFlow<SelfBuildNotice> = _notices

    /** Actions need the socket; without it the feature is read-only. */
    val canAct: Boolean get() = backend.hasSocket

    private val refreshLock = Mutex()
    private val noticeLock = Mutex()
    private var listedOnce = false

    init {
        scope.launch {
            events.collect { e ->
                if (e.type != SelfBuildWire.EVENT) return@collect
                // Accepted whatever session the envelope names, and with none at all (§5).
                val run = SelfBuildWire.run(e.payload["run"]) ?: return@collect
                SelfBuildWire.channels(e.payload["channels"])?.let(::setChannels)
                _supported.value = true
                _runs.update { mergeRuns(it, listOf(run)) }
                tellNew()
                // A run that reached a resting state changes what waits: ask for the answer again.
                if (!run.state.inProgress && _release.value != null) refreshRelease()
            }
        }
        scope.launch { socketReady.collect { refresh(); refreshRelease() } }
        if (!backend.hasSocket) scope.launch { refresh() }
    }

    /** Lists again. Safe to call often; concurrent calls share one request. */
    suspend fun refresh() {
        if (!refreshLock.tryLock()) {
            refreshLock.withLock { }
            return
        }
        try {
            _refreshing.value = true
            val body = fetchList() ?: return
            val listed = SelfBuildWire.list(body)
            store.setSupported(connectionId, true)
            _supported.value = true
            _error.value = null
            // The feature switch travels with the list; a gateway that does not send it is on.
            _enabled.value = listed.enabled
            _onDevGateway.value = listed.fromDevGateway
            listed.channels?.let(::setChannels)
            // Without the socket nothing the gateway lists can be done from here: offer none of it.
            val runs = if (backend.hasSocket) listed.runs else listed.runs.map { it.copy(actions = emptyList()) }
            _listActions.value = if (backend.hasSocket) listed.actions else emptyList()
            _runs.update { replaceRuns(it, runs) }
            listedOnce = true
            tellNew()
        } finally {
            _refreshing.value = false
            refreshLock.unlock()
        }
    }

    /** The list body, or null when there is none to use (unsupported, or unreachable). */
    private suspend fun fetchList(): JsonElement? {
        if (backend.hasSocket && backend.socketReady) {
            try {
                return backend.rpc("selfbuild.list", buildJsonObject { put("limit", LIMIT); put("include_closed", true) })
            } catch (e: RpcException) {
                if (e.code == METHOD_NOT_FOUND) return unsupported()
                // A dropped socket: REST may still answer.
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }
        return try {
            backend.restList(LIMIT)
        } catch (e: HttpException) {
            if (e.code == 404 || e.code == 405 || e.code == 501) unsupported() else {
                _error.value = e.friendlyMessage()
                null
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _error.value = e.friendlyMessage()
            null
        }
    }

    private fun setChannels(channels: Channels) {
        _channels.value = channels
        _pendingRollbacks.update { pending -> pending.filter { (key, was) -> currentId(channels, key) == was } }
    }

    private fun currentId(channels: Channels, key: String): String? {
        val (target, channel) = key.split(':', limit = 2).let { it[0] to it.getOrElse(1) { "" } }
        val pair = BuildTarget.fromWire(target)?.let(channels::of) ?: return null
        return (if (channel == SelfBuildWire.CHANNEL_STABLE) pair.stable else pair.dev).current?.id
    }

    private suspend fun unsupported(): JsonElement? {
        store.setSupported(connectionId, false)
        _supported.value = false
        _error.value = null
        _runs.value = emptyList()
        return null
    }

    /** Emits a notice for every state not told yet, then records them. The first sync tells only what waits on the person. */
    private suspend fun tellNew() = noticeLock.withLock {
        if (!listedOnce) return@withLock
        val runs = _runs.value
        val seen = store.seen(connectionId)
        if (seen == null) {
            store.setSeen(connectionId, SelfBuildNotices.keys(runs))
            SelfBuildNotices.first(runs).forEach { _notices.tryEmit(it) }
            return@withLock
        }
        val fresh = SelfBuildNotices.diff(runs, seen)
        val next = SelfBuildNotices.nextSeen(runs, seen)
        if (next != seen) store.setSeen(connectionId, next)
        fresh.forEach { _notices.tryEmit(it) }
    }

    // ---- Actions (owner only; never offered to the model) ----

    /** Starts a run without a tagged message. */
    suspend fun start(text: String, sessionId: String? = null, target: BuildTarget? = null): Run =
        runResult("selfbuild.start", buildJsonObject {
            put("text", text)
            if (sessionId != null) put("session_id", sessionId)
            if (target != null) put("target", target.wire)
        })

    suspend fun answer(id: String, optionId: String? = null, text: String? = null): Run =
        runResult("selfbuild.answer", buildJsonObject {
            put("id", id)
            if (optionId != null) put("option_id", optionId)
            if (text != null) put("text", text)
        })

    suspend fun abandon(id: String): Run = runResult("selfbuild.abandon", idParams(id))
    suspend fun retry(id: String): Run = runResult("selfbuild.retry", idParams(id))
    /**
     * Promotes a ready dev build. The run shows "promoting" from the moment of the tap. A
     * gateway promote restarts the gateway (§8), so the answer may never arrive: a dropped
     * connection is not a failure here, the run stays "promoting" and the list after the
     * reconnect says how it ended. A refusal puts the run back as it was.
     */
    suspend fun promote(id: String, whenIdle: Boolean = false): Run? {
        val before = run(id)
        if (before != null) _runs.update { runs -> runs.map { if (it.id == id) it.copy(stateWire = RunState.Promoting.wire, phaseText = null, error = null, actions = emptyList()) else it } }
        return try {
            runResult("selfbuild.promote", if (whenIdle) buildJsonObject { put("id", id); put("when_idle", true) } else idParams(id))
        } catch (e: RpcException) {
            // Code -1 is this app's own "the connection went away", never the gateway's answer.
            if (e.code == TRANSPORT_LOST) null
            else {
                if (before != null) _runs.update { runs -> runs.map { if (it.id == id && it.state == RunState.Promoting && it.updatedAt == before.updatedAt) before else it } }
                throw e
            }
        } catch (e: SelfBuildRefused) {
            if (before != null) _runs.update { runs -> runs.map { if (it.id == id && it.state == RunState.Promoting && it.updatedAt == before.updatedAt) before else it } }
            throw e
        } catch (e: SelfBuildUnavailable) {
            if (before != null) _runs.update { runs -> runs.map { if (it.id == id && it.state == RunState.Promoting && it.updatedAt == before.updatedAt) before else it } }
            throw e
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // The socket went away mid-call (java.io, a timeout): the gateway is restarting.
            null
        }
    }

    /**
     * Releases the ready runs [ids] together, as one release (`selfbuild.promote_all`, §4). Like
     * [promote]: the runs show "promoting" from the tap, a dropped connection is not a failure
     * (a gateway deploy restarts the gateway), and a refusal puts them back as they were.
     */
    suspend fun promoteAll(ids: List<String>): List<Run>? {
        val before = _runs.value.filter { it.id in ids }.associateBy { it.id }
        fun restore() = _runs.update { runs ->
            runs.map { now -> before[now.id]?.takeIf { now.state == RunState.Promoting && now.updatedAt == it.updatedAt } ?: now }
        }
        _runs.update { runs -> runs.map { if (it.id in before) it.copy(stateWire = RunState.Promoting.wire, phaseText = null, error = null, actions = emptyList()) else it } }
        return try {
            val result = call("selfbuild.promote_all", buildJsonObject { put("ids", kotlinx.serialization.json.JsonArray(ids.map { kotlinx.serialization.json.JsonPrimitive(it) })) })
            val runs = result.obj?.arrAt("runs")?.mapNotNull(SelfBuildWire::run).orEmpty()
            _runs.update { mergeRuns(it, runs) }
            tellNew()
            runs
        } catch (e: RpcException) {
            if (e.code == TRANSPORT_LOST) null
            else {
                restore()
                throw e
            }
        } catch (e: SelfBuildRefused) {
            restore()
            throw e
        } catch (e: SelfBuildUnavailable) {
            restore()
            throw e
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }

    /** Returns the channels after the rollback: `channels.<target>.<channel>.current` is what to run now. */
    suspend fun rollback(target: BuildTarget, channel: String): Channels {
        val result = call("selfbuild.rollback", buildJsonObject { put("target", target.wire); put("channel", channel) }).obj
        val channels = SelfBuildWire.channels(result?.get("channels")) ?: throw SelfBuildUnavailable("The gateway did not say what it rolled back to.")
        val before = currentId(_channels.value, "${target.wire}:$channel")
        val after = currentId(channels, "${target.wire}:$channel")
        // Unchanged channels mean the gateway is still at it; the event that swaps them ends the wait.
        if (before != null && before == after) _pendingRollbacks.update { it + ("${target.wire}:$channel" to before) }
        setChannels(channels)
        SelfBuildWire.run(result?.get("run"))?.let { run -> _runs.update { mergeRuns(it, listOf(run)) } }
        return channels
    }

    private val _release = MutableStateFlow<ReleaseStatus?>(null)
    /**
     * What is live, released and waiting (§9); null until the gateway has answered, and on a
     * gateway that does not know the call. The project page's Release section and Home read it.
     */
    val release: StateFlow<ReleaseStatus?> = _release.asStateFlow()

    /** Ask again. Quietly keeps the last answer when the gateway cannot be asked right now. */
    suspend fun refreshRelease(): ReleaseStatus? {
        if (!backend.hasSocket || !backend.socketReady) return _release.value
        val answer = try {
            backend.rpc("selfbuild.release_status", buildJsonObject { put("limit", RELEASE_BRANCHES) })
        } catch (e: CancellationException) {
            throw e
        } catch (e: RpcException) {
            if (e.code == METHOD_NOT_FOUND) _release.value = null
            return _release.value
        } catch (e: Exception) {
            return _release.value
        }
        ReleaseWire.status(answer)?.let { _release.value = it }
        return _release.value
    }

    /**
     * Start one of the owner's release commands (§9 `selfbuild.release_action`). It runs on the
     * gateway's machine, detached; [release] shows how it goes. A refusal carries the gateway's
     * own sentence.
     */
    suspend fun releaseAction(kind: String, whenIdle: Boolean = false, force: Boolean = false, branch: String? = null): ReleaseAction {
        val result = call("selfbuild.release_action", buildJsonObject {
            put("kind", kind)
            if (whenIdle) put("when_idle", true)
            if (force) put("force", true)
            if (branch != null) put("branch", branch)
        })
        val action = ReleaseWire.action(result) ?: throw SelfBuildUnavailable("The gateway did not say what it started.")
        _release.update { it?.copy(actions = listOf(action) + it.actions.filterNot { a -> a.id == action.id }) }
        return action
    }

    /**
     * Where the dev gateway is and what opens it (§15 `selfbuild.dev_gateway`). Only the main
     * gateway answers; the dev gateway refuses with its own sentence. Null from a gateway that
     * is older than the method. The answer is not kept here: the caller saves it as a server
     * and lets go of it.
     */
    suspend fun devGateway(): DevGatewayAccess? {
        val answer = try {
            call("selfbuild.dev_gateway", buildJsonObject { })
        } catch (e: SelfBuildTooOld) {
            return null
        }
        return DevGatewayAccess.from(answer) ?: throw SelfBuildUnavailable("The gateway did not say where the dev gateway is.")
    }

    suspend fun log(id: String, tail: Int = 200): String =
        call("selfbuild.log", buildJsonObject { put("id", id); put("tail", tail) }).obj?.str("text").orEmpty()

    private fun idParams(id: String) = buildJsonObject { put("id", id) }

    private suspend fun runResult(method: String, params: JsonObject): Run {
        val run = SelfBuildWire.run(call(method, params).obj?.get("run")) ?: throw SelfBuildUnavailable("The gateway sent no run back.")
        _runs.update { mergeRuns(it, listOf(run)) }
        tellNew()
        return run
    }

    private suspend fun call(method: String, params: JsonObject): JsonElement {
        if (!backend.hasSocket) throw SelfBuildUnavailable("This needs the desktop gateway connection.")
        return try {
            backend.rpc(method, params)
        } catch (e: RpcException) {
            throw when (e.code) {
                METHOD_NOT_FOUND -> SelfBuildTooOld()
                UNKNOWN_ID -> SelfBuildUnavailable("That improvement is no longer on the gateway.")
                REFUSED -> {
                    if (isTurnedOff(e.message)) _enabled.value = false
                    // The gateway wrote this sentence for the owner (§8): it is shown as it is.
                    SelfBuildRefused(e.message.orEmpty().ifBlank { "The gateway refused that." })
                }
                else -> e
            }
        }
    }

    /** The run a tagged message started; see [SelfBuildTranscript]. */
    fun runFor(sessionIds: Set<String>, messageText: String, messageTimeMs: Long? = null): Run? =
        runFor(_runs.value, sessionIds, messageText, messageTimeMs)

    fun run(id: String): Run? = _runs.value.firstOrNull { it.id == id }

    companion object {
        const val LIMIT = 50
        const val RELEASE_BRANCHES = 15
        const val METHOD_NOT_FOUND = -32601
        const val UNKNOWN_ID = -32004
        /** A request the server refuses, with a sentence for the owner (§8). */
        const val REFUSED = 5081
        const val TRANSPORT_LOST = -1

        internal fun isTurnedOff(message: String?): Boolean = message.orEmpty().contains("turned off", ignoreCase = true)

        /** [incoming] folded into [existing] by id; the newer `updated_at` wins. Newest first. */
        fun mergeRuns(existing: List<Run>, incoming: List<Run>): List<Run> {
            val byId = LinkedHashMap<String, Run>()
            existing.forEach { byId[it.id] = it }
            incoming.forEach { run ->
                val old = byId[run.id]
                if (old == null || run.updatedAt >= old.updatedAt) byId[run.id] = run
            }
            return byId.values.sortedWith(compareByDescending<Run> { it.createdAt }.thenByDescending { it.updatedAt })
        }

        /**
         * A fresh list replaces what was held: a run the list no longer carries is gone, except
         * one created after everything listed (its event beat the list's answer).
         */
        fun replaceRuns(existing: List<Run>, listed: List<Run>): List<Run> {
            val newestListed = listed.maxOfOrNull { it.createdAt } ?: Double.NEGATIVE_INFINITY
            val listedIds = listed.map { it.id }.toSet()
            val kept = existing.filter { it.id in listedIds || it.createdAt > newestListed }
            return mergeRuns(kept, listed)
        }

        /**
         * The run started by a tagged message: same origin session, same request text, newest
         * first; with a message time, the run created closest to it.
         */
        fun runFor(runs: List<Run>, sessionIds: Set<String>, messageText: String, messageTimeMs: Long? = null): Run? {
            val text = messageText.trim()
            val matches = runs.filter { r ->
                val sid = r.origin?.sessionId
                sid != null && sid in sessionIds && sameRequest(r.request, text)
            }
            if (matches.isEmpty()) return null
            if (messageTimeMs == null) return matches.maxByOrNull { it.createdAt }
            return matches.minByOrNull { kotlin.math.abs(it.createdAt * 1000 - messageTimeMs) }
        }

        /** The gateway may append attachment references to the text it was sent. */
        internal fun sameRequest(request: String, messageText: String): Boolean {
            val r = request.trim()
            return r == messageText || (messageText.isNotEmpty() && r.startsWith(messageText + "\n"))
        }
    }
}
