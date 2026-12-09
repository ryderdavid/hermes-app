package com.ryderdavid.hermes.data.update

import com.ryderdavid.hermes.core.network.Http
import com.ryderdavid.hermes.core.network.await
import com.ryderdavid.hermes.data.prefs.ClientPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

/** A published release of this app, read from the fork's GitHub Releases. */
data class AppRelease(
    /** Normalised: no leading `v`, no `+build` (`v3.0.0-compose.4+12` → `3.0.0-compose.4`). */
    val version: String,
    val tagName: String,
    val releaseUrl: String,
    val name: String = "",
    val notes: String = "",
) {
    val label: String get() = name.ifEmpty { tagName }
}

enum class UpdateOutcome { UpdateAvailable, UpToDate, Throttled, Failed }

data class UpdateResult(val outcome: UpdateOutcome, val release: AppRelease? = null)

/**
 * Version arithmetic, ported from the Flutter client's app_update_service.dart:
 * dotted numeric core compared segment by segment (missing segments are 0),
 * and a pre-release sorts below its release.
 *
 * One deliberate difference: Flutter compares the pre-release text as a plain
 * string, which would put `-you.99` above `-you.111`. Here dot-separated
 * pre-release identifiers compare numerically when both are numbers (semver
 * rule 11), so `-compose.10` is newer than `-compose.9`.
 */
object AppVersions {
    fun normalize(version: String): String {
        var v = version.trim()
        if (v.startsWith('v') || v.startsWith('V')) v = v.substring(1)
        val plus = v.indexOf('+')
        if (plus >= 0) v = v.substring(0, plus)
        return v.trim()
    }

    fun compare(a: String, b: String): Int {
        val (ln, lp) = parts(normalize(a))
        val (rn, rp) = parts(normalize(b))
        for (i in 0 until maxOf(ln.size, rn.size)) {
            val l = ln.getOrElse(i) { 0L }
            val r = rn.getOrElse(i) { 0L }
            if (l != r) return if (l > r) 1 else -1
        }
        if (lp == rp) return 0
        if (lp == null) return 1
        if (rp == null) return -1
        return comparePreRelease(lp, rp)
    }

    fun isNewer(candidate: String, current: String) = compare(candidate, current) > 0

    private fun comparePreRelease(a: String, b: String): Int {
        val l = a.split('.')
        val r = b.split('.')
        for (i in 0 until minOf(l.size, r.size)) {
            val ln = l[i].toLongOrNull()
            val rn = r[i].toLongOrNull()
            val c = when {
                ln != null && rn != null -> ln.compareTo(rn)
                ln != null -> -1
                rn != null -> 1
                else -> l[i].compareTo(r[i])
            }
            if (c != 0) return c.coerceIn(-1, 1)
        }
        return l.size.compareTo(r.size).coerceIn(-1, 1)
    }

    private fun parts(version: String): Pair<List<Long>, String?> {
        val dash = version.indexOf('-')
        val core = if (dash >= 0) version.substring(0, dash) else version
        val pre = if (dash >= 0) version.substring(dash + 1) else null
        val numbers = core.split('.').map { seg -> Regex("^\\d+").find(seg)?.value?.toLongOrNull() ?: 0L }
        return numbers to pre
    }
}

/**
 * Checks the fork's GitHub Releases for a newer Compose build. Advisory and
 * never throws: offline, rate-limited or malformed answers are [UpdateOutcome.Failed],
 * and checks are throttled to one per 12 hours unless forced.
 *
 * The fork publishes the Flutter app (`-you.N`) and this app (`-compose.N`)
 * side by side, so `releases/latest` may name the other app; this reads the
 * recent release list and keeps only `-compose.` tags. Flutter APKs have a
 * different application id and could never upgrade this install.
 */
class AppUpdateService(
    private val prefs: ClientPreferences,
    private val client: OkHttpClient = Http.client,
    private val releasesUrl: String = RELEASES_URL,
    private val now: () -> Long = System::currentTimeMillis,
) {
    suspend fun check(currentVersion: String, force: Boolean = false): UpdateResult = withContext(Dispatchers.IO) {
        val (lastCheck, etag, cachedBody) = prefs.updateCache()
        if (!force && lastCheck != null) {
            val elapsed = now() - lastCheck
            if (elapsed in 0 until CHECK_INTERVAL_MS) return@withContext UpdateResult(UpdateOutcome.Throttled)
        }
        try {
            val cached = cachedBody?.let(::pickRelease)
            val request = Request.Builder().url(releasesUrl)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "hermes-android")
                .apply { if (cached != null && !etag.isNullOrEmpty()) header("If-None-Match", etag) }
                .build()
            val response = withTimeout(TIMEOUT_MS) { client.newCall(request).await() }
            response.use { r ->
                prefs.recordUpdateCheck(now())
                if (r.code == 304) {
                    return@withContext cached?.let { compareTo(it, currentVersion) } ?: UpdateResult(UpdateOutcome.Failed)
                }
                val body = r.body.string()
                if (r.code != 200) {
                    prefs.storeRelease(null, null)
                    return@withContext UpdateResult(UpdateOutcome.Failed)
                }
                // No Compose release yet is a valid answer: nothing newer.
                if (runCatching { Json.parseToJsonElement(body) as JsonArray }.isFailure) {
                    prefs.storeRelease(null, null)
                    return@withContext UpdateResult(UpdateOutcome.Failed)
                }
                prefs.storeRelease(body, r.header("ETag"))
                val release = pickRelease(body) ?: return@withContext UpdateResult(UpdateOutcome.UpToDate)
                compareTo(release, currentVersion)
            }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException && e !is kotlinx.coroutines.TimeoutCancellationException) throw e
            UpdateResult(UpdateOutcome.Failed)
        }
    }

    /** The release to prompt about at launch, or null: switched off, nothing newer, or skipped. */
    suspend fun launchPromptRelease(currentVersion: String): AppRelease? {
        val settings = prefs.current()
        if (!settings.checkUpdatesOnLaunch) return null
        val result = check(currentVersion)
        // Throttling applies to the network, not to the prompt: "Later" asks again next launch.
        val release = if (result.outcome == UpdateOutcome.Throttled) prefs.updateCache().third?.let(::pickRelease) else result.release
        if (release == null || !AppVersions.isNewer(release.version, currentVersion)) return null
        val skipped = settings.skippedUpdateVersion
        if (skipped != null && AppVersions.normalize(skipped) == release.version) return null
        return release
    }

    suspend fun skip(version: String) = prefs.setSkippedUpdateVersion(AppVersions.normalize(version))

    private fun compareTo(release: AppRelease, current: String) =
        if (AppVersions.isNewer(release.version, current)) UpdateResult(UpdateOutcome.UpdateAvailable, release)
        else UpdateResult(UpdateOutcome.UpToDate)

    companion object {
        const val FORK_REPOSITORY = "ryderdavid/hermes-android"
        const val UPSTREAM_REPOSITORY = "rusty4444/hermes-android"
        const val FORK_URL = "https://github.com/$FORK_REPOSITORY"
        const val UPSTREAM_URL = "https://github.com/$UPSTREAM_REPOSITORY"
        const val RELEASES_URL = "https://api.github.com/repos/$FORK_REPOSITORY/releases?per_page=30"
        const val CHANNEL_MARKER = "-compose."
        const val CHECK_INTERVAL_MS = 12L * 60 * 60 * 1000
        const val TIMEOUT_MS = 10_000L

        /** One release object, or null for a draft or one without a tag or page (as in Flutter). */
        fun parseRelease(o: JsonObject): AppRelease? {
            fun s(key: String) = (o[key] as? JsonPrimitive)?.takeIf { it.isString }?.content
            if ((o["draft"] as? JsonPrimitive)?.booleanOrNull == true) return null
            val tag = s("tag_name")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            val url = s("html_url")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            return AppRelease(AppVersions.normalize(tag), tag, url, s("name")?.trim().orEmpty(), s("body").orEmpty())
        }

        /** The newest published, non-pre-release `-compose.` release in a release list body. */
        fun pickRelease(body: String): AppRelease? {
            val list = runCatching { Json.parseToJsonElement(body) as JsonArray }.getOrNull() ?: return null
            return list.mapNotNull { el ->
                val o = el as? JsonObject ?: return@mapNotNull null
                if ((o["prerelease"] as? JsonPrimitive)?.booleanOrNull == true) return@mapNotNull null
                parseRelease(o)?.takeIf { CHANNEL_MARKER in it.tagName }
            }.maxWithOrNull { a, b -> AppVersions.compare(a.version, b.version) }
        }
    }
}
