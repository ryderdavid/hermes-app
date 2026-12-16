package com.ryderdavid.hermes.data.devloop

import androidx.compose.runtime.Immutable
import com.ryderdavid.hermes.core.network.HttpException
import com.ryderdavid.hermes.core.network.friendlyMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** One approval card: the offer, where its answer is on this phone, and which app it installs. */
@Immutable
data class OfferCard(val offer: DevOffer, val progress: OfferProgress, val target: InstallTarget?) {
    val installable: Boolean get() = target != null && !offer.state.neverInstall
}

/**
 * One server's development loop: whether the plugin is there, its requests and offers, and the
 * owner's answers to offers. Offers are read when the app starts or comes back to the front, and
 * every few seconds while the Development screen is open; there is no background work.
 */
class DevLoop(
    private val source: DevLoopSource,
    private val scope: CoroutineScope,
    val runningPackage: String,
    deviceModel: String,
    /** Where "Not yet" and a closed finished build are remembered. */
    private val memory: PendingBuildMemory = PendingBuildMemories.installed ?: MemoryPendingBuildMemory(),
    /** The Kanban board the loop's cards are on (the plugin's current board). */
    private val currentBoard: suspend () -> String?,
) {
    private val by = "owner on ${deviceModel.ifBlank { "phone" }}"
    private val flow = OfferInstallFlow(source, runningPackage, by)

    private val _present = MutableStateFlow<Boolean?>(null)
    /** True when the server has the plugin; null until known. */
    val present: StateFlow<Boolean?> = _present.asStateFlow()

    private val _offers = MutableStateFlow<List<DevOffer>>(emptyList())
    val offers: StateFlow<List<DevOffer>> = _offers.asStateFlow()

    private val _requests = MutableStateFlow<List<DevRequest>?>(null)
    /** Null until first read. */
    val requests: StateFlow<List<DevRequest>?> = _requests.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    /** Why the last read failed, quietly shown on the Development screen. */
    val error: StateFlow<String?> = _error.asStateFlow()

    private val _progress = MutableStateFlow<Map<String, OfferProgress>>(emptyMap())
    val progress: StateFlow<Map<String, OfferProgress>> = _progress.asStateFlow()

    /**
     * The approval cards: every offer still waiting for the owner, and any offer whose answer this
     * phone is still carrying out or that failed here (so its error stays on its card).
     */
    val cards: StateFlow<List<OfferCard>> = combine(_offers, _progress, _present) { offers, progress, present ->
        if (present != true) emptyList()
        else offers.mapNotNull { o ->
            val p = progress[o.id] ?: OfferProgress.Idle
            val show = (o.state == OfferState.Offered && p !is OfferProgress.Refusing) ||
                (p != OfferProgress.Idle && p != OfferProgress.Refusing && !o.state.neverInstall)
            if (show) OfferCard(o, p, installTarget(o.packageName, runningPackage)) else null
        }
    }.stateIn(scope, SharingStarted.Eagerly, emptyList())

    private val readLock = Mutex()
    private val jobs = HashMap<String, Job>()
    @Volatile private var board: String? = null

    /** Asks the server whether it has the plugin; reads the offers when it does. */
    suspend fun probe(): Boolean? {
        val p = source.present()
        if (p != null) _present.value = p
        if (p == false) {
            _offers.value = emptyList()
            _requests.value = null
            _pending.value = null
        }
        if (p == true) {
            refreshOffers()
            refreshPending()
        }
        return p
    }

    /** Reads the offers (app start, back to the front). Nothing when the plugin is absent. */
    suspend fun refreshOffers() {
        if (_present.value != true) return
        readLock.withLock {
            runCatching { source.offers() }
                .onSuccess { _offers.value = it; _error.value = null }
                .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it; _error.value = it.friendlyMessage() }
        }
    }

    /** Reads requests, offers and the pending build (the Development screen). */
    suspend fun refreshAll() {
        if (_present.value != true) return
        refreshOffers()
        refreshPending()
        runCatching { source.requests() }
            .onSuccess { _requests.value = it }
            .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it; _error.value = it.friendlyMessage() }
    }

    /** The board for a request card's Kanban screen. */
    suspend fun board(): String = board ?: (runCatching { currentBoard() }.getOrNull() ?: DEFAULT_BOARD).also { board = it }

    /**
     * Reads the requests alone (a chat's Kanban jobs, kanban-jobs-in-chat): null when the plugin
     * is absent or the read failed, so the caller asks the Kanban plugin instead.
     */
    suspend fun readRequests(): List<DevRequest>? {
        if (_present.value == false) return null
        return try {
            source.requests().also { _requests.value = it }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            null
        }
    }

    /** The first message of a new development chat for [text]: the plugin's wording, else the same built here. */
    suspend fun chatMessage(text: String): String = try {
        source.requestMessage(text.trim()).takeIf { it.isNotBlank() } ?: requestMessage(text)
    } catch (e: Exception) {
        if (e is kotlinx.coroutines.CancellationException) throw e
        requestMessage(text)
    }

    /** Approve, then download, verify and hand to Android's installer ([OfferInstallFlow]). */
    fun approve(offer: DevOffer, device: OfferDevice) {
        if (jobs[offer.id]?.isActive == true) return
        jobs[offer.id] = scope.launch {
            flow.run(offer, device) { p -> _progress.update { it + (offer.id to p) } }
            refreshOffers()
        }
    }

    /** Refuses [offer]: the card goes, the list shows it refused, nothing is downloaded. */
    fun refuse(offer: DevOffer) {
        if (jobs[offer.id]?.isActive == true) return
        jobs[offer.id] = scope.launch {
            _progress.update { it + (offer.id to OfferProgress.Refusing) }
            try {
                val answered = source.refuse(offer.id, by)
                _offers.update { list -> list.map { if (it.id == answered.id) answered else it } }
                _progress.update { it - offer.id }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                _progress.update { it + (offer.id to OfferProgress.Failed("Could not refuse: ${e.friendlyMessage()}")) }
            }
            refreshOffers()
        }
    }

    /** Forgets this phone's state for [offerId] (the card's "Dismiss" after a hand-off or a failure). */
    fun dismiss(offerId: String) {
        if (jobs[offerId]?.isActive == true) return
        _progress.update { it - offerId }
    }

    // --- The pending build (spec batched-app-delivery) ---------------------------------------------

    private val _pending = MutableStateFlow<PendingBuild?>(null)
    /** `GET /pending`; null until read, or when the plugin has no pending builds (before 0.3.0). */
    val pending: StateFlow<PendingBuild?> = _pending.asStateFlow()
    private val _local = MutableStateFlow(memory.load())
    private val _pendingProgress = MutableStateFlow<Map<String, OfferProgress>>(emptyMap())

    private data class StartUi(val starting: Boolean = false, val error: String? = null, val installedCheck: Int = 0)
    private val _start = MutableStateFlow(StartUi())

    @Volatile private var device: OfferDevice? = null
    private val attached = java.util.concurrent.atomic.AtomicInteger(0)
    private val autoInstalled = java.util.Collections.synchronizedSet(HashSet<String>())
    private var watcher: Job? = null

    private val _buildNotices = MutableSharedFlow<BuildNotice>(extraBufferCapacity = 4)
    /** A build ended while no pending card was on screen (posted as a notification by the app). */
    val buildNotices: SharedFlow<BuildNotice> = _buildNotices.asSharedFlow()

    private fun state(): PendingCardState? {
        if (_present.value != true) return null
        val s = _start.value
        return pendingCardState(_pending.value, _local.value, { pkg -> device?.installedVersionCode(pkg) }, _pendingProgress.value, s.starting, s.error)
    }

    /** The one pending build card, or null for none. */
    val pendingCard: StateFlow<PendingCardState?> = combine(_pending, _local, _pendingProgress, _present, _start) { _, _, _, _, _ -> state() }
        .stateIn(scope, SharingStarted.Eagerly, null)

    /**
     * Reads `GET /pending`. A build that ends while no card is on screen becomes a [BuildNotice];
     * while one runs, it is re-read until it ends; a finished build installs once a card is on screen.
     */
    suspend fun refreshPending() {
        if (_present.value != true) return
        val before = _pending.value?.build
        val now = try {
            source.pending()
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            // A plugin without pending builds (before 0.3.0) answers 404: no card, no error.
            if (e is HttpException && e.code == 404) _pending.value = null else _error.value = e.friendlyMessage()
            return
        }
        _pending.value = now
        _start.update { it.copy(installedCheck = it.installedCheck + 1) }
        val run = now.build
        if (before?.state == BuildRunState.Building && run != null && run.state != BuildRunState.Building && attached.get() == 0) {
            BuildNotice.of(run)?.let { _buildNotices.tryEmit(it) }
        }
        if (run?.state == BuildRunState.Building) watch()
        autoInstall()
    }

    /** "Build and install": one build of `main`. A build already running (409) is simply shown. */
    fun startBuild() {
        if (_start.value.starting) return
        _start.update { it.copy(starting = true, error = null) }
        scope.launch {
            try {
                source.startBuild(by)?.let { run -> _pending.update { it?.copy(build = run) } }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                _start.update { it.copy(error = "Could not start the build: ${e.friendlyMessage()}") }
            }
            _start.update { it.copy(starting = false) }
            refreshPending()
        }
    }

    /** "Not yet": hide the card until `main` moves. Nothing is dropped on the server. */
    fun notYet() {
        val main = _pending.value?.main ?: return
        remember(_local.value.copy(dismissedMain = main))
    }

    /** Keep working, Wrap up or Dismiss on a finished build: its card goes. */
    fun finishPending(offerId: String) {
        if (jobs[offerId]?.isActive == true) return
        remember(_local.value.copy(finishedOffer = offerId))
        _pendingProgress.update { it - offerId }
    }

    /** Download, verify and hand a finished build to the installer (Try again / Install again). */
    fun installPending(offer: DevOffer, device: OfferDevice) {
        if (jobs[offer.id]?.isActive == true) return
        jobs[offer.id] = scope.launch {
            flow.run(offer, device) { p -> _pendingProgress.update { it + (offer.id to p) } }
        }
    }

    /**
     * A pending card is on screen with [device]: polling is faster, no notification is posted, and a
     * finished build is installed. Call the returned function when the card leaves the screen.
     */
    fun attachPendingCard(device: OfferDevice): () -> Unit {
        this.device = device
        attached.incrementAndGet()
        _start.update { it.copy(installedCheck = it.installedCheck + 1) }
        autoInstall()
        val done = java.util.concurrent.atomic.AtomicBoolean(false)
        return { if (done.compareAndSet(false, true)) attached.decrementAndGet() }
    }

    private fun remember(local: PendingLocal) {
        _local.value = local
        memory.save(local)
    }

    private fun watch() {
        if (watcher?.isActive == true) return
        watcher = scope.launch {
            while (true) {
                delay(if (attached.get() > 0) POLL_MS else BACKGROUND_POLL_MS)
                refreshPending()
                if (_pending.value?.build?.state != BuildRunState.Building) break
            }
        }
    }

    /** No second tap: a finished build goes to the installer once, while a card shows it. */
    private fun autoInstall() {
        if (attached.get() == 0) return
        val d = device ?: return
        val s = state() as? PendingCardState.Ready ?: return
        if (s.progress != OfferProgress.Idle || !autoInstalled.add(s.offer.id)) return
        installPending(s.offer, d)
    }

    companion object {
        const val DEFAULT_BOARD = "default"
        /** While a build runs and its card is on screen. */
        const val POLL_MS = 5_000L
        /** While a build runs and no card is on screen (for the notification). */
        const val BACKGROUND_POLL_MS = 15_000L
    }
}

/** What the notification says when a build ends off screen. */
@Immutable
data class BuildNotice(val title: String, val body: String, val failed: Boolean) {
    companion object {
        fun of(run: BuildRun): BuildNotice? = when (run.state) {
            BuildRunState.Done -> run.offer?.let { o ->
                val n = o.changes.size.takeIf { it > 0 } ?: run.changes.size
                BuildNotice("Hermes ${o.version} is ready to install", "$n change${if (n == 1) "" else "s"} built from main. Open Development to install it.", false)
            }
            BuildRunState.Failed -> BuildNotice(
                "The build didn't finish",
                listOfNotNull(run.step, run.error).joinToString(": ").ifEmpty { "The build stopped." },
                true,
            )
            else -> null
        }
    }
}
