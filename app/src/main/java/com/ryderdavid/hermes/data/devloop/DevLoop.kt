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
    /** The installed versionCode of a package; defaults to the app's reader, else the attached card's device. */
    installedVersion: ((String) -> Long?)? = InstalledVersions.installed,
) {
    private val deviceName = deviceModel.ifBlank { "phone" }
    private val by = "owner on $deviceName"
    private val flow = OfferInstallFlow(source, runningPackage, by)
    private val installedReader: (String) -> Long? = installedVersion ?: { pkg -> device?.installedVersionCode(pkg) }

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
        _loopError.value = if (p == null) HEALTH_ERROR else null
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

    /**
     * The app came back to the front: re-reads offers and the pending build (or asks again whether
     * the plugin is there, when the last probe could not tell), and re-checks the installed version.
     */
    suspend fun onFront(): Boolean? {
        recheckInstalled()
        if (_present.value == null) return probe()
        refreshOffers()
        refreshPending()
        return _present.value
    }

    private val _loopError = MutableStateFlow<String?>(null)
    /** Why the last `/health` or `/pending` read failed (shown on Home and Development); null when it worked. */
    val loopError: StateFlow<String?> = _loopError.asStateFlow()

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

    // --- The pending build (specs batched-app-delivery, pending-build-install-button) ---------------

    private val _pending = MutableStateFlow<PendingBuild?>(null)
    /** `GET /pending`; null until read, or when the plugin has no pending builds (before 0.3.0). */
    val pending: StateFlow<PendingBuild?> = _pending.asStateFlow()
    private val _local = MutableStateFlow(memory.load())
    private val _pendingProgress = MutableStateFlow<Map<String, OfferProgress>>(emptyMap())

    /**
     * This session's card UI: Build and install starting, its error, a counter that re-reads the
     * installed version, done builds hidden from Needs you until the app is next opened, and the
     * "GitHub copy unavailable" line per offer.
     */
    private data class PendingUi(
        val starting: Boolean = false,
        val error: String? = null,
        val installedCheck: Int = 0,
        val hiddenReady: Set<String> = emptySet(),
        val notes: Map<String, String> = emptyMap(),
    )
    private val _ui = MutableStateFlow(PendingUi())

    @Volatile private var device: OfferDevice? = null
    private val attached = java.util.concurrent.atomic.AtomicInteger(0)
    /** Offers this process already told the server it runs (`POST /installed`, once each). */
    private val reportedInstalled = java.util.Collections.synchronizedSet(HashSet<String>())
    private var watcher: Job? = null

    private val _buildNotices = MutableSharedFlow<BuildNotice>(extraBufferCapacity = 4)
    /** A build ended while no pending card was on screen (posted as a notification by the app). */
    val buildNotices: SharedFlow<BuildNotice> = _buildNotices.asSharedFlow()

    private fun state(): PendingCardState? {
        if (_present.value != true) return null
        val s = _ui.value
        return pendingCardState(_pending.value, _local.value, installedReader, _pendingProgress.value, s.starting, s.error, s.notes)
            .also(::reportInstalled)
    }

    /** The release card in its current state: More > Development always shows it; never dismissed. */
    val pendingCard: StateFlow<PendingCardState?> = combine(_pending, _local, _pendingProgress, _present, _ui) { _, _, _, _, _ -> state() }
        .stateIn(scope, SharingStarted.Eagerly, null)

    /** [pendingCard] while Home's Needs you lists it (Keep working, Not yet and Hide take it out). */
    val pendingNeedsYou: StateFlow<PendingCardState?> = combine(pendingCard, _local, _ui) { card, local, ui ->
        card?.takeIf { listedInNeedsYou(it, local, ui.hiddenReady) }
    }.stateIn(scope, SharingStarted.Eagerly, null)

    /**
     * Reads `GET /pending`. A build that ends while no card is on screen becomes a [BuildNotice];
     * while one runs, it is re-read until it ends. Nothing is downloaded or installed from here:
     * only the owner's tap on "Install the new version" ([installPending]) does that.
     */
    suspend fun refreshPending() {
        if (_present.value != true) return
        val before = _pending.value?.build
        val now = try {
            source.pending()
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            // A plugin without pending builds (before 0.3.0) answers 404: no card, no error.
            if (e is HttpException && e.code == 404) {
                _pending.value = null
                _loopError.value = null
            } else {
                _loopError.value = "Couldn't read the pending build: ${e.friendlyMessage()}"
            }
            return
        }
        _loopError.value = null
        _pending.value = now
        _ui.update { it.copy(installedCheck = it.installedCheck + 1) }
        val run = now.build
        if (before?.state == BuildRunState.Building && run != null && run.state != BuildRunState.Building && attached.get() == 0) {
            BuildNotice.of(run)?.let { _buildNotices.tryEmit(it) }
        }
        if (run?.state == BuildRunState.Building) watch()
    }

    /** "Build and install": one build of `main`. A build already running (409) is simply shown. */
    fun startBuild() {
        if (_ui.value.starting) return
        _ui.update { it.copy(starting = true, error = null) }
        scope.launch {
            try {
                source.startBuild(by)?.let { run -> _pending.update { it?.copy(build = run) } }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                _ui.update { it.copy(error = "Could not start the build: ${e.friendlyMessage()}") }
            }
            _ui.update { it.copy(starting = false) }
            refreshPending()
        }
    }

    /** "Not yet": out of Needs you until `main` moves. Development keeps the card; nothing is dropped. */
    fun notYet() {
        val main = _pending.value?.main ?: return
        remember(_local.value.copy(dismissedMain = main))
    }

    /** Keep working on an installed build: out of Needs you; Development keeps it with Wrap up. */
    fun keepWorking(offerId: String) {
        remember(_local.value.copy(finishedOffer = offerId))
    }

    /** Hides a done, not installed build from Needs you until the app is next opened. */
    fun hideReady(offerId: String) {
        _ui.update { it.copy(hiddenReady = it.hiddenReady + offerId) }
    }

    /**
     * Wrap up was sent for [offer]: remembered here at once and told to the server
     * (`POST /offers/{id}/wrapped`), whose `wrapped_at` survives reinstalling and other phones.
     */
    fun wrapUp(offer: DevOffer) {
        remember(_local.value.copy(wrappedOffer = offer.id, finishedOffer = offer.id))
        scope.launch {
            try {
                source.markWrapped(offer.id, by)
                refreshPending()
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                // An older plugin (404) or a failed post: this phone's record stands.
            }
        }
    }

    /** "Install the new version": download, verify and hand a finished build to Android's installer. */
    fun installPending(offer: DevOffer, device: OfferDevice) {
        if (jobs[offer.id]?.isActive == true) return
        _ui.update { it.copy(notes = it.notes - offer.id) }
        jobs[offer.id] = scope.launch {
            flow.run(offer, device) { p ->
                if (p is OfferProgress.Downloading && p.note != null) _ui.update { it.copy(notes = it.notes + (offer.id to p.note)) }
                _pendingProgress.update { it + (offer.id to p) }
            }
        }
    }

    /** Reads the installed version again (the app or the card came back to the front). */
    fun recheckInstalled() {
        _ui.update { it.copy(installedCheck = it.installedCheck + 1) }
    }

    /**
     * A pending card is on screen with [device]: polling is faster and no notification is posted.
     * Call the returned function when the card leaves the screen.
     */
    fun attachPendingCard(device: OfferDevice): () -> Unit {
        this.device = device
        attached.incrementAndGet()
        recheckInstalled()
        val done = java.util.concurrent.atomic.AtomicBoolean(false)
        return { if (done.compareAndSet(false, true)) attached.decrementAndGet() }
    }

    /** Tells the server once per offer that this phone runs it (best effort; older plugins answer 404). */
    private fun reportInstalled(state: PendingCardState?) {
        val s = state as? PendingCardState.Installed ?: return
        if (!reportedInstalled.add(s.offer.id)) return
        val code = installedReader(s.offer.packageName)
        scope.launch {
            try {
                source.markInstalled(s.offer.id, by, deviceName, code)
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
            }
        }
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

    companion object {
        const val DEFAULT_BOARD = "default"
        /** While a build runs and its card is on screen. */
        const val POLL_MS = 5_000L
        /** While a build runs and no card is on screen (for the notification). */
        const val BACKGROUND_POLL_MS = 15_000L
        const val HEALTH_ERROR = "Couldn't reach the development loop on this server. Trying again when you come back."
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
