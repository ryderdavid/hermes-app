package com.ryderdavid.hermes.data.devloop

import androidx.compose.runtime.Immutable
import com.ryderdavid.hermes.core.network.friendlyMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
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
        }
        if (p == true) refreshOffers()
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

    /** Reads requests and offers (the Development screen). */
    suspend fun refreshAll() {
        if (_present.value != true) return
        refreshOffers()
        runCatching { source.requests() }
            .onSuccess { _requests.value = it }
            .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it; _error.value = it.friendlyMessage() }
    }

    /** The board for a request card's Kanban screen. */
    suspend fun board(): String = board ?: (runCatching { currentBoard() }.getOrNull() ?: DEFAULT_BOARD).also { board = it }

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

    companion object {
        const val DEFAULT_BOARD = "default"
    }
}
