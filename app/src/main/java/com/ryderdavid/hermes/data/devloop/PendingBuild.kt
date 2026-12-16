package com.ryderdavid.hermes.data.devloop

import android.content.Context
import androidx.compose.runtime.Immutable
import com.ryderdavid.hermes.core.json.arrAt
import com.ryderdavid.hermes.core.json.bool
import com.ryderdavid.hermes.core.json.double
import com.ryderdavid.hermes.core.json.objAt
import com.ryderdavid.hermes.core.json.str
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/*
 * The pending build (spec batched-app-delivery; docs/CLIENT.md in hermes-dev-loop, `GET /pending`
 * and `POST /pending/build`): every change merged into `main` since the build the owner last
 * approved. One "Build and install" builds `main` once; the phone's newest build is always the sum
 * of everything finished so far.
 */

internal fun JsonArray?.strings(): List<String> =
    this?.mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content?.takeIf(String::isNotBlank) }.orEmpty()

/** One change on `main` since the approved base: a card's merge (with card and bead) or a hand commit. */
@Immutable
data class PendingChange(
    val commit: String,
    val title: String,
    val card: String? = null,
    val bead: String? = null,
    val changes: List<String> = emptyList(),
) {
    /** "t_0d01d43a · hermes-app-nx5" for a card's merge; the short commit for a hand commit. */
    val ref: String get() = listOfNotNull(card, bead).joinToString(" · ").ifEmpty { commit.take(10) }

    companion object {
        fun parse(o: JsonObject): PendingChange? {
            val commit = o.str("commit") ?: return null
            return PendingChange(commit, o.str("title") ?: commit.take(10), o.str("card"), o.str("bead"), o.arrAt("changes").strings())
        }

        fun parseList(a: JsonArray?): List<PendingChange> = a?.mapNotNull { (it as? JsonObject)?.let(::parse) }.orEmpty()
    }
}

/** The newest build the owner approved: what "since" means. */
@Immutable
data class PendingBase(val version: String, val commit: String?, val offer: String?)

enum class BuildRunState(val wire: String) {
    Building("building"), Failed("failed"), Done("done"), Unknown("");

    companion object {
        fun of(value: String?): BuildRunState = entries.firstOrNull { it.wire.isNotEmpty() && it.wire == value } ?: Unknown
    }
}

@Immutable
data class BuildStep(val step: String, val ok: Boolean, val tail: String?)

/** The latest build of `main` (`build` of `GET /pending`). */
@Immutable
data class BuildRun(
    val state: BuildRunState,
    val step: String?,
    val steps: List<BuildStep>,
    val main: String?,
    val changes: List<PendingChange>,
    val error: String?,
    /** The already-approved offer, once [state] is [BuildRunState.Done]. */
    val offer: DevOffer?,
    val bumpError: String?,
    val startedAt: Double?,
    val finishedAt: Double?,
) {
    companion object {
        fun parse(o: JsonObject): BuildRun = BuildRun(
            state = BuildRunState.of(o.str("state")),
            step = o.str("step"),
            steps = o.arrAt("steps")?.mapNotNull { e ->
                val s = e as? JsonObject ?: return@mapNotNull null
                BuildStep(s.str("step") ?: return@mapNotNull null, s.bool("ok") ?: false, s.str("tail"))
            }.orEmpty(),
            main = o.str("main"),
            changes = PendingChange.parseList(o.arrAt("changes")),
            error = o.str("error"),
            offer = o.objAt("offer")?.let(DevOffer::parse),
            bumpError = o.str("bump_error"),
            startedAt = o.double("started_at"),
            finishedAt = o.double("finished_at"),
        )
    }
}

/** `GET /pending`. */
@Immutable
data class PendingBuild(val base: PendingBase?, val main: String, val changes: List<PendingChange>, val build: BuildRun?) {
    companion object {
        /** Null without a `main` commit (nothing could be built). */
        fun parse(o: JsonObject): PendingBuild? {
            val main = o.str("main") ?: return null
            val base = o.objAt("base")?.let { b -> PendingBase(b.str("version").orEmpty(), b.str("commit"), b.str("offer")) }
            return PendingBuild(base, main, PendingChange.parseList(o.arrAt("changes")), o.objAt("build")?.let(BuildRun::parse))
        }
    }
}

/** The four lines of the building card (approved mock, round 1), each a group of the plugin's steps. */
enum class BuildPhase(val running: String, val done: String) {
    Checks("Checks", "Checks passed"),
    Version("Next version", "Version"),
    Release("Release build and signing", "Release build and signing"),
    Deliver("Tag and hand to this phone", "Tagged and handed to this phone"),
    ;

    companion object {
        /** Which phase a plugin step belongs to; an unknown step counts as the release build. */
        fun of(step: String?): BuildPhase = when (step) {
            null, "release worktree", "clean worktree", "checks" -> Checks
            "check-free", "bump commit" -> Version
            "test phone install", "test phone start", "test phone running", "tag", "push tag",
            "offer approved", "bump back to main" -> Deliver
            else -> Release
        }
    }
}

enum class PhaseStatus { Done, Running, Failed, Todo }

/** Each phase and where the build is in it. */
fun BuildRun.phases(): List<Pair<BuildPhase, PhaseStatus>> {
    val at = BuildPhase.of(step).ordinal
    return BuildPhase.entries.map { p ->
        p to when {
            state == BuildRunState.Done -> PhaseStatus.Done
            p.ordinal < at -> PhaseStatus.Done
            p.ordinal > at -> PhaseStatus.Todo
            state == BuildRunState.Failed -> PhaseStatus.Failed
            else -> PhaseStatus.Running
        }
    }
}

/** What this phone remembers about the pending card. */
data class PendingLocal(
    /** The `main` commit the owner said "Not yet" to: the card hides until `main` moves. */
    val dismissedMain: String? = null,
    /** The finished build's offer the owner closed (Keep working, Wrap up, Dismiss). */
    val finishedOffer: String? = null,
)

/** The one pending build card, by state (approved mock: waiting, building, ready, installed, failed). */
@Immutable
sealed interface PendingCardState {
    val pending: PendingBuild

    /** "N changes ready to install": Not yet, Build and install. */
    data class Waiting(override val pending: PendingBuild, val starting: Boolean = false, val error: String? = null) : PendingCardState

    /** [late]: changes merged after the tap; they go in the next build. */
    data class Building(override val pending: PendingBuild, val run: BuildRun, val late: List<PendingChange>) : PendingCardState

    /** The build is done: download, check and hand to the installer, with no second tap. */
    data class Ready(override val pending: PendingBuild, val run: BuildRun, val offer: DevOffer, val progress: OfferProgress) : PendingCardState

    /** Android's installer has it (or this phone already runs it): Keep working or Wrap up. */
    data class Installed(override val pending: PendingBuild, val run: BuildRun, val offer: DevOffer) : PendingCardState

    /** The build stopped at [BuildRun.step] with [BuildRun.error]; its changes still wait. */
    data class Failed(override val pending: PendingBuild, val run: BuildRun) : PendingCardState
}

/**
 * Whether the card waits on the owner (spec chat-needs-you): Build and install, a failed build,
 * or an installed one waiting for Keep working or Wrap up. Building and Ready (downloading,
 * handing to the installer) are the app's own work and do not count toward Needs you.
 */
val PendingCardState.needsOwner: Boolean
    get() = when (this) {
        is PendingCardState.Waiting, is PendingCardState.Failed, is PendingCardState.Installed -> true
        is PendingCardState.Building, is PendingCardState.Ready -> false
    }

/**
 * The card for [pending], or null for none. A running build always shows. A finished build shows
 * until the owner closes it here; it counts as installed once Android's installer has it or this
 * phone runs that version or newer ([installedVersion] of its package). A failed build, and the
 * waiting card, hide after "Not yet" until `main` moves; with no changes there is no card.
 */
fun pendingCardState(
    pending: PendingBuild?,
    local: PendingLocal,
    installedVersion: (String) -> Long? = { null },
    progress: Map<String, OfferProgress> = emptyMap(),
    starting: Boolean = false,
    startError: String? = null,
): PendingCardState? {
    pending ?: return null
    val run = pending.build
    if (run?.state == BuildRunState.Building) {
        val inBuild = run.changes.map { it.commit }.toSet()
        return PendingCardState.Building(pending, run, pending.changes.filter { it.commit !in inBuild })
    }
    val offer = run?.offer
    if (run?.state == BuildRunState.Done && offer != null && offer.id != local.finishedOffer) {
        val p = progress[offer.id] ?: OfferProgress.Idle
        val installed = (installedVersion(offer.packageName) ?: -1L) >= offer.versionCode && offer.versionCode > 0
        return if (installed || p == OfferProgress.HandedToInstaller) PendingCardState.Installed(pending, run, offer)
        else PendingCardState.Ready(pending, run, offer, p)
    }
    if (pending.changes.isEmpty() || local.dismissedMain == pending.main) return null
    if (run?.state == BuildRunState.Failed && !starting) return PendingCardState.Failed(pending, run)
    return PendingCardState.Waiting(pending, starting, startError)
}

/** "Wrap up all N": one prompt naming every card and bead in the build. */
fun pendingWrapUpPrompt(offer: DevOffer): String {
    val label = listOfNotNull(offer.version.takeIf(String::isNotBlank), offer.shortCommit?.let { "($it)" }).joinToString(" ")
    val n = offer.changes.size
    val beads = offer.cards.mapNotNull { it.bead }.distinct()
    val cards = offer.cards.joinToString(", ") { c -> c.bead?.let { "${c.card} ($it)" } ?: c.card }
    return buildString {
        append("Release $label is installed with $n change${if (n == 1) "" else "s"}.")
        if (cards.isNotEmpty()) append(" Cards: $cards.")
        append(" Please wrap up: ")
        append(if (beads.isEmpty()) "close the tracked Beads issues" else "close the Beads issues ${beads.joinToString(", ")}")
        append(" and archive their OpenSpec changes.")
    }
}

/** Where [PendingLocal] is kept. */
interface PendingBuildMemory {
    fun load(): PendingLocal
    fun save(local: PendingLocal)
}

object PendingBuildMemories {
    /** Installed by the app (SharedPreferences); tests and a bare [DevLoop] keep it in memory. */
    @Volatile var installed: PendingBuildMemory? = null
}

class MemoryPendingBuildMemory(private var local: PendingLocal = PendingLocal()) : PendingBuildMemory {
    override fun load() = local
    override fun save(local: PendingLocal) { this.local = local }
}

class SharedPrefsPendingBuildMemory(context: Context) : PendingBuildMemory {
    private val prefs = context.applicationContext.getSharedPreferences("hermes_dev_loop", Context.MODE_PRIVATE)

    override fun load() = PendingLocal(prefs.getString(DISMISSED, null), prefs.getString(FINISHED, null))

    override fun save(local: PendingLocal) {
        prefs.edit().putString(DISMISSED, local.dismissedMain).putString(FINISHED, local.finishedOffer).apply()
    }

    private companion object {
        const val DISMISSED = "pending_dismissed_main"
        const val FINISHED = "pending_finished_offer"
    }
}
