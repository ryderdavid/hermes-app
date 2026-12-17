package com.ryderdavid.hermes.data.devloop

import androidx.compose.runtime.Immutable
import com.ryderdavid.hermes.core.json.arrAt
import com.ryderdavid.hermes.core.json.bool
import com.ryderdavid.hermes.core.json.double
import com.ryderdavid.hermes.core.json.long
import com.ryderdavid.hermes.core.json.str
import kotlinx.serialization.json.JsonObject

/*
 * The dev-loop plugin (ours, `~/Code/HomeAgentic/hermes-dev-loop`, contract in its docs/CLIENT.md):
 * the owner describes a change, a chat routes it to a skill, an extension or this app, Kanban cards
 * carry it out, and an app change comes back as a build offer the owner approves here
 * (spec app-on-stock-hermes: "Self-build is replaced by a small development loop", "The owner
 * approves builds for the owner's phone").
 */

/** The skill the first message of a development chat names. */
const val REQUEST_SKILL = "dev-loop:request"

/** The first message of a new development chat, as the plugin's `POST /requests` builds it. */
fun requestMessage(text: String): String = "Use the $REQUEST_SKILL skill for this change I want: ${text.trim()}"

/** The most the plugin accepts for one request. */
const val MAX_REQUEST_CHARS = 4000

/** Where a build offer stands. Only [Offered] waits for the owner; only [Approved] is ever downloaded. */
enum class OfferState(val wire: String, val label: String) {
    Offered("offered", "Waiting for you"),
    Approved("approved", "Approved"),
    Refused("refused", "Refused"),
    Superseded("superseded", "Superseded"),
    /** The build failed on the test phone and the worker took it back. Treated like [Refused]. */
    Withdrawn("withdrawn", "Withdrawn"),
    Unknown("", "Unknown"),
    ;

    /** Refused, superseded or withdrawn (or a state this app does not know): never installed from the app. */
    val neverInstall: Boolean get() = this != Offered && this != Approved

    companion object {
        fun of(value: String?): OfferState = entries.firstOrNull { it.wire.isNotEmpty() && it.wire == value } ?: Unknown
    }
}

/** One card in a pending build's offer (`cards` of the offer). */
@Immutable
data class OfferCardRef(val card: String, val bead: String?, val title: String)

/** One app build offer (`GET /offers`). */
@Immutable
data class DevOffer(
    val id: String,
    val state: OfferState,
    val version: String,
    val versionCode: Long,
    val packageName: String,
    val commit: String?,
    val tag: String?,
    val summary: String,
    val changes: List<String>,
    val sha256: String,
    val size: Long?,
    val createdAt: Double?,
    val decidedAt: Double?,
    val decidedBy: String?,
    val note: String?,
    val dryRun: Boolean,
    /** A pending build's offer: the cards (and beads) among its changes. */
    val cards: List<OfferCardRef> = emptyList(),
    /** A pending build's offer: the `main` commit it was built from. */
    val main: String? = null,
    /** The GitHub release asset (dev-loop 0.7.0), set only once the plugin checked its sha256; https only. */
    val apkUrl: String? = null,
    /** The GitHub release page; https only. */
    val releaseUrl: String? = null,
    /** When the wrap-up for this build was sent (`POST /offers/{id}/wrapped`); null until then. */
    val wrappedAt: Double? = null,
) {
    val shortCommit: String? get() = commit?.take(10)

    companion object {
        /** An offer's link, kept only when it is https. */
        private fun https(url: String?): String? = url?.trim()?.takeIf { it.startsWith("https://", ignoreCase = true) && it.length > 8 }

        /** Null for a record without the fields an approval needs (id, package, sha256). */
        fun parse(o: JsonObject): DevOffer? {
            val id = o.str("id") ?: return null
            val pkg = o.str("package") ?: return null
            val sha = o.str("sha256")?.lowercase() ?: return null
            return DevOffer(
                id = id,
                state = OfferState.of(o.str("state")),
                version = o.str("version").orEmpty(),
                versionCode = o.long("versionCode") ?: 0L,
                packageName = pkg,
                commit = o.str("commit"),
                tag = o.str("tag"),
                summary = o.str("summary").orEmpty(),
                changes = o.arrAt("changes").strings(),
                sha256 = sha,
                size = o.long("size"),
                createdAt = o.double("created_at"),
                decidedAt = o.double("decided_at"),
                decidedBy = o.str("decided_by"),
                note = o.str("note"),
                dryRun = o.bool("dry_run") ?: false,
                cards = o.arrAt("cards")?.mapNotNull { e ->
                    val c = e as? JsonObject ?: return@mapNotNull null
                    val card = c.str("card") ?: return@mapNotNull null
                    OfferCardRef(card, c.str("bead"), c.str("title") ?: card)
                }.orEmpty(),
                main = o.str("main"),
                apkUrl = https(o.str("apk_url")),
                releaseUrl = https(o.str("release_url")),
                wrappedAt = o.double("wrapped_at"),
            )
        }

        fun parseList(o: JsonObject): List<DevOffer> =
            o.arrAt("offers")?.mapNotNull { (it as? JsonObject)?.let(::parse) }.orEmpty()
    }
}

/** One Kanban card of a request, with its live status. */
@Immutable
data class DevRequestCard(
    val card: String,
    val target: String,
    val title: String,
    val status: String,
    val bead: String?,
    val lastFailureError: String?,
    /** The board the card is on; null for the plugin's current board. */
    val board: String? = null,
    /** The card's hand-off once it finished ("merged into main; …"). */
    val result: String? = null,
)

/** One development request (`GET /requests`): why its targets were chosen, and its cards. */
@Immutable
data class DevRequest(val id: String, val reason: String?, val createdAt: Double?, val cards: List<DevRequestCard>) {
    /** "skill", "extension + app": the targets in card order. */
    val targets: List<String> get() = cards.map { it.target }.distinct()

    companion object {
        fun parse(o: JsonObject): DevRequest? {
            val id = o.str("id") ?: return null
            val cards = o.arrAt("cards")?.mapNotNull { e ->
                val c = e as? JsonObject ?: return@mapNotNull null
                val card = c.str("card") ?: return@mapNotNull null
                DevRequestCard(
                    card = card,
                    target = c.str("target") ?: "unknown",
                    title = c.str("title") ?: card,
                    status = c.str("status") ?: "unknown",
                    bead = c.str("bead"),
                    lastFailureError = c.str("last_failure_error"),
                    board = c.str("board"),
                    result = c.str("result"),
                )
            }.orEmpty()
            return DevRequest(id, o.str("reason"), o.double("created_at"), cards)
        }

        fun parseList(o: JsonObject): List<DevRequest> =
            o.arrAt("requests")?.mapNotNull { (it as? JsonObject)?.let(::parse) }.orEmpty()
    }
}

/** How the running app relates to an offer's package. */
enum class InstallTarget {
    /** The offer is a build of this very app: installing updates it. */
    ThisApp,
    /** This is the dev app and the offer is the release app: installing puts it beside this one. */
    ReleaseBesideDev,
}

const val DEV_SUFFIX = ".dev"

/**
 * Whether the app running as [runningPackage] may install [offerPackage]: only its own package,
 * or, from a dev build, the release package it was made from. Anything else is shown, never installed.
 */
fun installTarget(offerPackage: String, runningPackage: String): InstallTarget? = when {
    offerPackage.isBlank() -> null
    offerPackage == runningPackage -> InstallTarget.ThisApp
    runningPackage.endsWith(DEV_SUFFIX) && offerPackage == runningPackage.removeSuffix(DEV_SUFFIX) -> InstallTarget.ReleaseBesideDev
    else -> null
}

/** "Hermes Dev" for a dev package, "Hermes" otherwise. */
fun appName(packageName: String): String = if (packageName.endsWith(DEV_SUFFIX)) "Hermes Dev" else "Hermes"

/** What the approval card says about which app an approval installs. */
fun installLine(offer: DevOffer, runningPackage: String): String = when (installTarget(offer.packageName, runningPackage)) {
    InstallTarget.ThisApp -> "Updates this app (${appName(offer.packageName)}, ${offer.packageName})"
    InstallTarget.ReleaseBesideDev -> "Installs ${appName(offer.packageName)} (${offer.packageName}) beside this dev app"
    null -> "For ${offer.packageName}: this app cannot install it"
}
