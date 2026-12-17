package com.ryderdavid.hermes.data.devloop

import com.ryderdavid.hermes.core.network.HttpException
import java.io.File
import java.security.MessageDigest

/** The live plugin's shape of one offer (docs/CLIENT.md in hermes-dev-loop). */
fun offerJson(
    id: String = "off_20261213143547_b575f7",
    state: String = "offered",
    pkg: String = RELEASE,
    sha: String = sha256Of(APK_BYTES),
) = """
    {"id": "$id", "state": "$state", "version": "3.0.0-compose.47", "versionCode": 47,
     "package": "$pkg", "commit": "43c1ada673e93f9262aae71994bfc7cd23e2964b", "tag": "v3.0.0-compose.47",
     "summary": "Adds a clock screen", "changes": ["Clock on Home", "Fix: settings crash"],
     "apk": "hermes-compose-3.0.0-compose.47.apk", "size": 7445971,
     "sha256": "$sha", "signer_sha256": "e0d6ddb5",
     "created_at": 1797197747.1, "card": null, "dry_run": true,
     "decided_at": null, "decided_by": null, "note": null}
""".trimIndent()

const val RELEASE = "com.ryderdavid.hermes_you.compose"
const val DEV = "com.ryderdavid.hermes_you.compose.dev"
val APK_BYTES = "PK\u0003\u0004 a pretend APK".toByteArray()

fun sha256Of(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

const val MAIN = "9f2a000000000000000000000000000000000000"
const val PENDING_OFFER = "off_20261215100000_cd34ef"

/** One `changes[]` entry of `GET /pending`: a card's merge. */
fun changeJson(commit: String, title: String, card: String? = "t_$commit", bead: String? = "hermes-app-$commit") =
    """{"commit": "$commit", "title": "$title"${card?.let { ", \"card\": \"$it\"" } ?: ""}${bead?.let { ", \"bead\": \"$it\"" } ?: ""}, "changes": []}"""

/** The offer a pending build records: already approved, with `cards` and `main` (docs/CLIENT.md). */
fun pendingOfferJson(
    sha: String = sha256Of(APK_BYTES),
    pkg: String = RELEASE,
    apkUrl: String? = null,
    releaseUrl: String? = null,
    wrappedAt: Double? = null,
) = """
    {"id": "$PENDING_OFFER", "state": "approved", "version": "3.0.0-compose.86", "versionCode": 86,
     "package": "$pkg", "commit": "b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0", "tag": "v3.0.0-compose.86",
     "summary": "2 changes: Adds A; Adds B", "changes": ["Adds A", "Adds B"],
     "cards": [{"card": "t_aaaa1111", "bead": "hermes-app-1111", "title": "Adds A"},
               {"card": "t_bbbb2222", "bead": "hermes-app-2222", "title": "Adds B"}],
     "main": "$MAIN", "note": "pending build", "sha256": "$sha", "size": 7445971, "dry_run": false,
     "created_at": 1797400000.0, "decided_at": 1797400000.0, "decided_by": "owner on Pixel 9",
     "apk_url": ${apkUrl?.let { "\"$it\"" } ?: "null"}, "release_url": ${releaseUrl?.let { "\"$it\"" } ?: "null"},
     "wrapped_at": ${wrappedAt ?: "null"}, "wrapped_by": null, "installs": []}
""".trimIndent()

const val GITHUB_APK = "https://github.com/ryderdavid/hermes-app/releases/download/v3.0.0-compose.86/hermes-compose-3.0.0-compose.86.apk"
const val RELEASE_PAGE = "https://github.com/ryderdavid/hermes-app/releases/tag/v3.0.0-compose.86"

/** `build` of `GET /pending`. */
fun buildJson(
    state: String,
    step: String = if (state == "done") "bump back to main" else "checks",
    error: String? = null,
    offer: String? = null,
    changes: String = "[${changeJson("a1", "Adds A")}, ${changeJson("b2", "Adds B")}]",
    main: String = MAIN,
) = """
    {"state": "$state", "step": "$step", "main": "$main", "by": "owner", "started_at": 1797399000.0,
     "steps": [{"step": "release worktree", "ok": true, "code": 0, "tail": ""}, {"step": "$step", "ok": ${state != "failed"}, "code": 0, "tail": "…"}],
     "changes": $changes${error?.let { ", \"error\": \"$it\"" } ?: ""}${offer?.let { ", \"offer\": $it" } ?: ""}}
""".trimIndent()

/** `GET /pending` as docs/CLIENT.md shows it. */
fun pendingJson(
    main: String = MAIN,
    changes: String = """[
        {"commit": "77d0000000", "title": "Adds the model usage hairline", "card": "t_1cfbfdf5",
         "bead": "hermes-app-8ue", "changes": ["hairline under the model pill", "quota cards"]},
        {"commit": "3b9e0000aa", "title": "fix: crash on empty session list"}]""",
    build: String? = null,
) = """
    {"ok": true, "base": {"version": "3.0.0-compose.83", "commit": "5c1e000000", "offer": "off_20261214120000_ab12cd"},
     "main": "$main", "changes": $changes, "build": ${build ?: "null"}}
""".trimIndent()

fun pendingOf(json: String = pendingJson()): PendingBuild =
    PendingBuild.parse(com.ryderdavid.hermes.core.json.HermesJson.parseToJsonElement(json) as kotlinx.serialization.json.JsonObject)!!

fun offer(state: OfferState = OfferState.Offered, pkg: String = RELEASE, sha: String = sha256Of(APK_BYTES), id: String = "off_20261213143547_b575f7") =
    DevOffer(
        id = id, state = state, version = "3.0.0-compose.47", versionCode = 47, packageName = pkg,
        commit = "43c1ada673e93f9262aae71994bfc7cd23e2964b", tag = null, summary = "Adds a clock screen",
        changes = listOf("Clock on Home"), sha256 = sha, size = null, createdAt = 1.0, decidedAt = null,
        decidedBy = null, note = null, dryRun = true,
    )

/** A dev-loop server in memory: records every call. */
class FakeDevLoop(
    var offers: MutableList<DevOffer> = mutableListOf(),
    var present: Boolean? = true,
    var apkBytes: ByteArray = APK_BYTES,
    var header: String? = sha256Of(APK_BYTES),
    var approveFails: Boolean = false,
    var downloadFails: Boolean = false,
    /** What the GitHub release asset holds; null fails that download (HTTP 404). */
    var githubBytes: ByteArray? = APK_BYTES,
) : DevLoopSource {
    val calls = mutableListOf<String>()

    override suspend fun downloadReleaseApk(url: String, target: File) {
        calls += "github:$url"
        val bytes = githubBytes ?: throw HttpException(404, "Not Found")
        target.writeBytes(bytes)
    }

    /** Fails `POST /offers/{id}/wrapped` and `/installed` the way a plugin before 0.4.0 does. */
    var oldPlugin: Boolean = false

    override suspend fun markWrapped(offerId: String, by: String) {
        calls += "wrapped:$offerId"
        if (oldPlugin) throw HttpException(404, "Not Found")
        pending = pending?.let { p -> p.copy(build = p.build?.let { b -> b.copy(offer = b.offer?.copy(wrappedAt = 1797401000.0)) }) }
    }

    override suspend fun markInstalled(offerId: String, by: String, device: String, versionCode: Long?) {
        calls += "installed:$offerId:$versionCode"
        if (oldPlugin) throw HttpException(404, "Not Found")
    }

    /** Fails `GET /pending` with this error (a timeout, a 500) instead of answering. */
    var pendingError: Exception? = null
    val approvedBy = mutableListOf<String>()

    override suspend fun present(): Boolean? { calls += "health"; return present }
    override suspend fun requests(): List<DevRequest> { calls += "requests"; return emptyList() }
    override suspend fun offers(): List<DevOffer> { calls += "offers"; return offers.toList() }
    override suspend fun requestMessage(text: String): String { calls += "post-request"; return requestMessage(text) }

    override suspend fun approve(offerId: String, by: String): DevOffer {
        calls += "approve:$offerId"
        approvedBy += by
        if (approveFails) throw HttpException(409, "offer is already refused")
        return answer(offerId, OfferState.Approved)
    }

    override suspend fun refuse(offerId: String, by: String): DevOffer {
        calls += "refuse:$offerId"
        return answer(offerId, OfferState.Refused)
    }

    private fun answer(id: String, state: OfferState): DevOffer {
        val i = offers.indexOfFirst { it.id == id }
        val o = offers[i].copy(state = state)
        offers[i] = o
        return o
    }

    override suspend fun downloadApk(offerId: String, target: File): String? {
        calls += "download:$offerId"
        if (downloadFails) {
            target.writeBytes(byteArrayOf(1, 2))
            throw HttpException(409, "offer is offered, not approved")
        }
        target.writeBytes(apkBytes)
        return header
    }

    /** What `GET /pending` answers next; null answers 404 (a plugin older than 0.3.0). */
    var pending: PendingBuild? = null
    /** What `POST /pending/build` does: 202 starts [startedBuild], 409 a build already runs. */
    var startCode: Int = 202
    var startedBuild: String = buildJson("building")
    val startedBy = mutableListOf<String>()

    override suspend fun pending(): PendingBuild {
        calls += "pending"
        pendingError?.let { throw it }
        return pending ?: throw HttpException(404, "Not Found")
    }

    override suspend fun startBuild(by: String): BuildRun? {
        calls += "build"
        startedBy += by
        return when (startCode) {
            202 -> {
                val run = pendingOf(pendingJson(build = startedBuild)).build
                pending = pending?.copy(build = run)
                run
            }
            409 -> null
            else -> throw HttpException(startCode, "nothing to build")
        }
    }
}

/** The phone side, without Android: a temp folder, a package read from the file, an installer that records. */
class FakeDevice(override val dir: File, var archivePackage: String? = RELEASE, var installed: Long? = null) : OfferDevice {
    val launched = mutableListOf<File>()
    override fun archivePackage(file: File): String? = archivePackage
    override fun installedVersionCode(packageName: String): Long? = installed
    override fun launchInstaller(file: File) {
        launched += file
    }
}
