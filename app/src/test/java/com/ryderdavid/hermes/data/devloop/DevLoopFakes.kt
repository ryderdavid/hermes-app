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
) : DevLoopSource {
    val calls = mutableListOf<String>()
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
}

/** The phone side, without Android: a temp folder, a package read from the file, an installer that records. */
class FakeDevice(override val dir: File, var archivePackage: String? = RELEASE) : OfferDevice {
    val launched = mutableListOf<File>()
    override fun archivePackage(file: File): String? = archivePackage
    override fun launchInstaller(file: File) {
        launched += file
    }
}
